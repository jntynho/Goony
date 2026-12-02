package com.example.network

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class OnlyhavenAuthSession(
    val username: String,
    val userId: String = "",
    val cookieHeader: String,
    val userAgent: String = NetworkClient.DEFAULT_BROWSER_UA,
    val updatedAt: Long = System.currentTimeMillis(),
    val authToken: String = "",
    val endpointHintsJson: String = ""
) {
    fun hasCredentials(): Boolean = cookieHeader.isNotBlank() || authToken.isNotBlank()

    fun toJsonString(): String {
        return JSONObject().apply {
            put("u", username)
            if (userId.isNotBlank()) put("id", userId)
            put("c", cookieHeader)
            if (authToken.isNotBlank()) put("t", authToken)
            if (userAgent.isNotBlank() && userAgent != NetworkClient.DEFAULT_BROWSER_UA) {
                put("ua", userAgent)
            }
            if (endpointHintsJson.isNotBlank()) put("ep", endpointHintsJson)
            put("ts", updatedAt)
        }.toString()
    }

    companion object {
        fun fromJsonString(raw: String?): OnlyhavenAuthSession? {
            if (raw.isNullOrBlank()) return null
            return try {
                val obj = JSONObject(raw)
                val username = obj.optString("u", obj.optString("username", "")).trim()
                val cookieHeader = obj.optString("c", obj.optString("cookieHeader", "")).trim()
                val authToken = obj.optString("t", obj.optString("authToken", "")).trim()
                if (username.isEmpty() && cookieHeader.isEmpty() && authToken.isEmpty()) return null
                OnlyhavenAuthSession(
                    username = username.ifEmpty { "Onlyhaven User" },
                    userId = obj.optString("id", obj.optString("userId", "")).trim(),
                    cookieHeader = cookieHeader,
                    userAgent = obj.optString("ua", obj.optString("userAgent", NetworkClient.DEFAULT_BROWSER_UA))
                        .ifBlank { NetworkClient.DEFAULT_BROWSER_UA },
                    updatedAt = obj.optLong("ts", obj.optLong("updatedAt", System.currentTimeMillis())),
                    authToken = authToken,
                    endpointHintsJson = obj.optString("ep", "").trim()
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

data class OnlyhavenBrowserCapture(
    val cookieHeader: String,
    val authToken: String = "",
    val userAgent: String = NetworkClient.DEFAULT_BROWSER_UA,
    val detectedUsername: String = "",
    val detectedUserId: String = "",
    val pageConfirmedSignedIn: Boolean = false,
    val observedEndpoints: Map<String, String> = emptyMap()
)

sealed class OnlyhavenAuthResult {
    data class Success(val session: OnlyhavenAuthSession) : OnlyhavenAuthResult()
    data class NeedsBrowserVerification(val message: String) : OnlyhavenAuthResult()
    data class Error(val message: String) : OnlyhavenAuthResult()
}

object OnlyhavenAccountService {
    private const val TAG = "OnlyhavenAccountService"
    const val BASE_URL = "https://cum.st"
    const val ACCOUNT_WEB_URL = "https://cum.st/account/"
    private const val IMG_BASE = "https://img.cum.st"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private const val DISCOVERY_TTL_MS = 30L * 60L * 1000L
    private const val MAX_SCRIPT_BUNDLES_TO_INSPECT = 4
    private const val MAX_SCRIPT_BYTES = 512 * 1024

    // Endpoint cache keys
    private const val KEY_LOGIN = "l"
    private const val KEY_REGISTER = "r"
    private const val KEY_ME = "m"
    private const val KEY_LOGOUT = "o"
    private const val KEY_FAV_CREATORS = "fc"
    private const val KEY_FAV_POSTS = "fp"
    private const val KEY_FAV_CREATOR_PREFIX = "fcp"
    private const val KEY_FAV_POST_PREFIX = "fpp"

    @Volatile
    private var activeUserAgent: String = NetworkClient.DEFAULT_BROWSER_UA

    @Volatile
    private var activeCookieHeader: String = ""

    @Volatile
    private var activeAuthToken: String = ""

    @Volatile
    private var lastDiscoveryAtMs: Long = 0L

    private val discoveryMutex = Mutex()
    private val resolvedEndpoints = ConcurrentHashMap<String, String>()

    // Compiled regexes for safe same-origin API path discovery from cum.st/account bundles
    private val SCRIPT_SRC_REGEX = Regex(
        """<script[^>]+src=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val API_PATH_REGEX = Regex(
        """(["'`])(/api(?:/v\d+)?/[a-zA-Z0-9_/\-?=&:.{}]+)\1"""
    )
    private val HTML_USERNAME_REGEX = Regex(
        """(?:signed\s+in\s+as|logged\s+in\s+as|welcome,?\s+)<[^>]*>?\s*([a-zA-Z0-9_.\-]{2,40})""",
        RegexOption.IGNORE_CASE
    )

    fun isAllowedCumStUrl(url: String?): Boolean {
        val parsed = url?.trim()?.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps) return false
        val host = parsed.host.lowercase()
        return host == "cum.st" || host.endsWith(".cum.st")
    }

    internal fun sanitizeRelativeApiPath(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > 180) return null
        if (trimmed.contains("..") || trimmed.any { it.isWhitespace() || it.isISOControl() }) return null

        val pathAndQuery = when {
            trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true) -> {
                if (!isAllowedCumStUrl(trimmed)) return null
                val parsed = trimmed.toHttpUrlOrNull() ?: return null
                buildString {
                    append(parsed.encodedPath)
                    if (!parsed.encodedQuery.isNullOrBlank()) {
                        append('?').append(parsed.encodedQuery)
                    }
                }
            }
            trimmed.startsWith("/") -> trimmed
            else -> return null
        }

        val lower = pathAndQuery.lowercase()
        if (!lower.startsWith("/api/")) return null
        if (pathAndQuery.contains('{') || pathAndQuery.contains('}') || pathAndQuery.contains('$')) {
            return null
        }
        return pathAndQuery.trimEnd('/').ifEmpty { null }
    }

    private fun serializeEndpointHints(): String {
        if (resolvedEndpoints.isEmpty()) return ""
        return runCatching {
            val obj = JSONObject()
            for ((k, v) in resolvedEndpoints) {
                val safe = sanitizeRelativeApiPath(v)
                if (safe != null) {
                    obj.put(k, safe)
                }
            }
            if (obj.length() > 0) obj.toString() else ""
        }.getOrDefault("")
    }

    private fun absorbEndpointHintsJson(rawJson: String?) {
        if (rawJson.isNullOrBlank()) return
        runCatching {
            val obj = JSONObject(rawJson)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = sanitizeRelativeApiPath(obj.optString(k))
                if (v != null) {
                    resolvedEndpoints[k] = v
                }
            }
        }
    }

    private fun absorbObservedEndpoints(observed: Map<String, String>) {
        if (observed.isEmpty()) return
        for ((k, rawPath) in observed) {
            val safe = sanitizeRelativeApiPath(rawPath) ?: continue
            val mappedKey = when (k.lowercase()) {
                "login", KEY_LOGIN -> KEY_LOGIN
                "register", KEY_REGISTER -> KEY_REGISTER
                "me", "account", KEY_ME -> KEY_ME
                "logout", KEY_LOGOUT -> KEY_LOGOUT
                "fav_creators", KEY_FAV_CREATORS -> KEY_FAV_CREATORS
                "fav_posts", KEY_FAV_POSTS -> KEY_FAV_POSTS
                "fav_creator_prefix", KEY_FAV_CREATOR_PREFIX -> KEY_FAV_CREATOR_PREFIX
                "fav_post_prefix", KEY_FAV_POST_PREFIX -> KEY_FAV_POST_PREFIX
                else -> classifyApiPathKey(safe)
            }
            if (mappedKey != null) {
                resolvedEndpoints[mappedKey] = safe
            }
        }
    }

    private fun classifyApiPathKey(path: String): String? {
        val lower = path.lowercase()
        return when {
            lower.endsWith("/login") || lower.contains("/login?") -> KEY_LOGIN
            lower.endsWith("/register") || lower.endsWith("/signup") -> KEY_REGISTER
            lower.endsWith("/logout") || lower.endsWith("/signout") -> KEY_LOGOUT
            (lower.contains("favorite") || lower.contains("bookmark")) &&
                (lower.contains("type=artist") || lower.contains("type=creator") ||
                    lower.endsWith("/creators") || lower.endsWith("/artists")) -> KEY_FAV_CREATORS
            (lower.contains("favorite") || lower.contains("bookmark")) &&
                (lower.contains("type=post") || lower.endsWith("/posts")) -> KEY_FAV_POSTS
            lower.endsWith("/account") || lower.endsWith("/me") ||
                lower.endsWith("/session") || lower.endsWith("/profile") -> KEY_ME
            else -> null
        }
    }

    fun restoreSessionCookies(session: OnlyhavenAuthSession?) {
        if (session == null) {
            activeCookieHeader = ""
            activeAuthToken = ""
            activeUserAgent = NetworkClient.DEFAULT_BROWSER_UA
            NetworkClient.clearCookiesForDomain("cum.st")
            return
        }
        activeUserAgent = session.userAgent.ifBlank { NetworkClient.DEFAULT_BROWSER_UA }
        activeCookieHeader = session.cookieHeader.trim()
        activeAuthToken = session.authToken.trim()
        absorbEndpointHintsJson(session.endpointHintsJson)
        if (activeCookieHeader.isNotEmpty()) {
            NetworkClient.seedCookieHeader("$BASE_URL/", activeCookieHeader)
        }
    }

    private fun extractCookiesFromResponseAndJar(
        responseCookies: List<String>,
        existingCookieHeader: String
    ): String {
        val cookieMap = linkedMapOf<String, String>()
        fun absorbCookieString(raw: String) {
            raw.split(";").forEach { segment ->
                val trimmed = segment.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0) {
                    val name = trimmed.substring(0, eq).trim()
                    val value = trimmed.substring(eq + 1).trim()
                    val lower = name.lowercase()
                    if (name.isNotEmpty() &&
                        value.isNotEmpty() &&
                        lower !in setOf(
                            "path", "domain", "expires", "max-age",
                            "samesite", "secure", "httponly", "priority"
                        )
                    ) {
                        cookieMap[name] = value
                    }
                }
            }
        }
        if (existingCookieHeader.isNotBlank()) {
            absorbCookieString(existingCookieHeader)
        }
        for (setCookie in responseCookies) {
            val firstPair = setCookie.substringBefore(";")
            absorbCookieString(firstPair)
        }
        return cookieMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun buildRequestBuilder(
        url: String,
        cookieHeaderOverride: String? = null,
        authTokenOverride: String? = null,
        userAgentOverride: String? = null,
        acceptHeader: String = "application/json, text/plain, */*"
    ): Request.Builder {
        val ua = userAgentOverride?.takeIf { it.isNotBlank() } ?: activeUserAgent
        val cookieHeader = cookieHeaderOverride?.takeIf { it.isNotBlank() } ?: activeCookieHeader
        val token = authTokenOverride?.takeIf { it.isNotBlank() } ?: activeAuthToken
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .header("Accept", acceptHeader)
            .header("Origin", BASE_URL)
            .header("Referer", ACCOUNT_WEB_URL)
        if (cookieHeader.isNotBlank()) {
            builder.header("Cookie", cookieHeader)
        }
        if (token.isNotBlank()) {
            val normalizedToken = if (token.startsWith("Bearer ", ignoreCase = true)) {
                token
            } else {
                "Bearer $token"
            }
            builder.header("Authorization", normalizedToken)
        }
        return builder
    }

    private fun isCloudflareChallenge(code: Int, body: String): Boolean {
        val lower = body.lowercase()
        if (lower.contains("cf-turnstile") ||
            lower.contains("challenges.cloudflare.com") ||
            lower.contains("challenge-platform") ||
            lower.contains("just a moment") ||
            lower.contains("attention required") ||
            (lower.contains("turnstile") && lower.contains("token")) ||
            (lower.contains("captcha") && (code == 400 || code == 403 || code == 422))
        ) {
            return true
        }
        if (code == 403 || code == 503 || code == 429) {
            if (lower.contains("cloudflare") || lower.contains("ddos-guard") || lower.contains("checking your browser")) {
                return true
            }
        }
        return false
    }

    private fun isHtmlResponse(contentType: String?, body: String): Boolean {
        if (contentType?.contains("text/html", ignoreCase = true) == true) return true
        val trimmed = body.trimStart()
        return trimmed.startsWith("<!doctype", ignoreCase = true) ||
            trimmed.startsWith("<html", ignoreCase = true)
    }

    private fun extractErrorMessage(bodyStr: String): String? {
        if (bodyStr.isBlank()) return null
        return runCatching {
            val errJson = JSONObject(bodyStr)
            errJson.optString("error")
                .ifBlank { errJson.optString("message") }
                .ifBlank { errJson.optString("detail") }
                .trim()
                .takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun extractTokenFromJson(json: JSONObject?): String {
        if (json == null) return ""
        val direct = listOf("token", "access_token", "accessToken", "jwt", "sessionToken", "session_token")
            .firstNotNullOfOrNull { key ->
                json.optString(key, "").trim().takeIf { it.length >= 16 }
            }
        if (!direct.isNullOrBlank()) return direct
        val nested = json.optJSONObject("data") ?: json.optJSONObject("session") ?: return ""
        return listOf("token", "access_token", "accessToken", "jwt")
            .firstNotNullOfOrNull { key ->
                nested.optString(key, "").trim().takeIf { it.length >= 16 }
            }.orEmpty()
    }

    private fun extractUserInfoFromJson(json: JSONObject?, fallbackUsername: String = ""): Pair<String, String> {
        if (json == null) return fallbackUsername.trim() to ""
        val propsObj = json.optJSONObject("props")
        val userObj = json.optJSONObject("user")
            ?: json.optJSONObject("account")
            ?: propsObj?.optJSONObject("account")
            ?: propsObj?.optJSONObject("user")
            ?: json.optJSONObject("data")?.optJSONObject("user")
            ?: json.optJSONObject("data")
            ?: json
        val username = listOf("username", "name", "displayName", "display_name", "login")
            .firstNotNullOfOrNull { key ->
                userObj.optString(key, "").trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            } ?: fallbackUsername.trim()
        val userId = listOf("id", "userId", "user_id", "uid")
            .firstNotNullOfOrNull { key ->
                userObj.optString(key, "").trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            }.orEmpty()
        return username to userId
    }

    private fun looksAuthenticatedJson(json: JSONObject): Boolean {
        if (json.has("authenticated")) return json.optBoolean("authenticated", false)
        if (json.has("loggedIn")) return json.optBoolean("loggedIn", false)
        if (json.has("logged_in")) return json.optBoolean("logged_in", false)
        if (json.optString("error").isNotBlank() &&
            !json.has("user") && !json.has("account") && json.optString("username").isBlank()
        ) {
            return false
        }
        val (u, id) = extractUserInfoFromJson(json)
        return u.isNotBlank() || id.isNotBlank()
    }

    /**
     * Dynamically inspects https://cum.st/account/ HTML and same-origin JS bundles
     * to discover the real live /api/... paths used by cum.st (cached for 30 min).
     */
    private suspend fun ensureEndpointsDiscovered(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && lastDiscoveryAtMs > 0L && (now - lastDiscoveryAtMs) < DISCOVERY_TTL_MS) {
            return
        }
        discoveryMutex.withLock {
            val checkNow = System.currentTimeMillis()
            if (!force && lastDiscoveryAtMs > 0L && (checkNow - lastDiscoveryAtMs) < DISCOVERY_TTL_MS) {
                return
            }
            lastDiscoveryAtMs = checkNow
            try {
                val pageReq = buildRequestBuilder(
                    url = ACCOUNT_WEB_URL,
                    acceptHeader = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
                ).get().build()
                val html = NetworkClient.okHttpClient.newCall(pageReq).execute().use { resp ->
                    if (!resp.isSuccessful) return
                    resp.body?.string().orEmpty()
                }
                if (html.isBlank()) return

                scanSourceForApiPaths(html)

                val scriptUrls = SCRIPT_SRC_REGEX.findAll(html)
                    .mapNotNull { match ->
                        val rawSrc = match.groupValues.getOrNull(1)?.trim().orEmpty()
                        if (rawSrc.isEmpty()) return@mapNotNull null
                        val resolved = when {
                            rawSrc.startsWith("https://", ignoreCase = true) -> rawSrc
                            rawSrc.startsWith("//") -> "https:$rawSrc"
                            rawSrc.startsWith("/") -> "$BASE_URL$rawSrc"
                            else -> "$BASE_URL/$rawSrc"
                        }
                        resolved.takeIf { isAllowedCumStUrl(it) }
                    }
                    .distinct()
                    .sortedByDescending { url ->
                        val lower = url.lowercase()
                        var score = 0
                        if (lower.contains("account")) score += 5
                        if (lower.contains("auth") || lower.contains("login")) score += 5
                        if (lower.contains("app") || lower.contains("main") || lower.contains("index")) score += 3
                        if (lower.contains("chunk") || lower.contains("bundle")) score += 2
                        if (lower.contains("vendor") || lower.contains("analytics") || lower.contains("turnstile")) score -= 4
                        score
                    }
                    .take(MAX_SCRIPT_BUNDLES_TO_INSPECT)

                for (scriptUrl in scriptUrls) {
                    runCatching {
                        val sReq = buildRequestBuilder(
                            url = scriptUrl,
                            acceptHeader = "application/javascript, text/javascript, */*;q=0.8"
                        ).get().build()
                        NetworkClient.okHttpClient.newCall(sReq).execute().use { sResp ->
                            if (!sResp.isSuccessful) return@use
                            val len = sResp.body?.contentLength() ?: -1L
                            if (len > MAX_SCRIPT_BYTES) return@use
                            val jsText = sResp.body?.string().orEmpty().take(MAX_SCRIPT_BYTES)
                            if (jsText.isNotEmpty()) {
                                scanSourceForApiPaths(jsText)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "Endpoint discovery skipped: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun scanSourceForApiPaths(source: String) {
        if (source.isBlank()) return
        for (match in API_PATH_REGEX.findAll(source)) {
            val rawPath = match.groupValues.getOrNull(2) ?: continue
            val clean = sanitizeRelativeApiPath(rawPath) ?: continue
            val lower = clean.lowercase()

            when {
                lower.endsWith("/authentication/login") ||
                    lower.endsWith("/auth/login") ||
                    lower.endsWith("/account/login") ||
                    lower == "/api/v1/login" ||
                    lower == "/api/login" -> {
                    resolvedEndpoints.putIfAbsent(KEY_LOGIN, clean)
                }
                lower.endsWith("/authentication/register") ||
                    lower.endsWith("/auth/register") ||
                    lower.endsWith("/account/register") ||
                    lower.endsWith("/register") ||
                    lower.endsWith("/signup") -> {
                    resolvedEndpoints.putIfAbsent(KEY_REGISTER, clean)
                }
                lower.endsWith("/authentication/logout") ||
                    lower.endsWith("/auth/logout") ||
                    lower.endsWith("/account/logout") ||
                    lower.endsWith("/logout") -> {
                    resolvedEndpoints.putIfAbsent(KEY_LOGOUT, clean)
                }
                lower == "/api/v1/account" ||
                    lower.endsWith("/authentication/me") ||
                    lower.endsWith("/auth/me") ||
                    lower.endsWith("/account/me") ||
                    lower.endsWith("/user/me") ||
                    lower == "/api/v1/me" -> {
                    resolvedEndpoints.putIfAbsent(KEY_ME, clean)
                }
                (lower.contains("/favorites") || lower.contains("/bookmarks")) &&
                    (lower.contains("type=artist") || lower.contains("type=creator")) -> {
                    resolvedEndpoints.putIfAbsent(KEY_FAV_CREATORS, clean)
                }
                (lower.contains("/favorites") || lower.contains("/bookmarks")) &&
                    lower.contains("type=post") -> {
                    resolvedEndpoints.putIfAbsent(KEY_FAV_POSTS, clean)
                }
                lower.endsWith("/favorites/creator") ||
                    lower.endsWith("/account/favorites/creator") ||
                    lower.endsWith("/favorites/artist") ||
                    lower.endsWith("/bookmarks/creator") -> {
                    resolvedEndpoints.putIfAbsent(KEY_FAV_CREATOR_PREFIX, clean)
                }
                lower.endsWith("/favorites/post") ||
                    lower.endsWith("/account/favorites/post") ||
                    lower.endsWith("/bookmarks/post") -> {
                    resolvedEndpoints.putIfAbsent(KEY_FAV_POST_PREFIX, clean)
                }
            }
        }
    }

    private fun buildCandidatePaths(cacheKey: String, defaults: List<String>): List<String> {
        val result = linkedSetOf<String>()
        resolvedEndpoints[cacheKey]?.let { sanitizeRelativeApiPath(it)?.let(result::add) }
        defaults.forEach { sanitizeRelativeApiPath(it)?.let(result::add) }
        return result.toList()
    }

    suspend fun login(
        usernameInput: String,
        passwordInput: String
    ): OnlyhavenAuthResult = withContext(Dispatchers.IO) {
        val cleanUser = usernameInput.trim()
        val cleanPass = passwordInput
        if (cleanUser.isEmpty() || cleanPass.isEmpty()) {
            return@withContext OnlyhavenAuthResult.Error("Please enter both username and password.")
        }

        ensureEndpointsDiscovered()

        val candidates = buildCandidatePaths(
            cacheKey = KEY_LOGIN,
            defaults = listOf(
                "/api/v1/authentication/login",
                "/api/v1/auth/login",
                "/api/v1/account/login",
                "/api/v1/login",
                "/api/authentication/login",
                "/api/auth/login"
            )
        )

        try {
            val payload = JSONObject().apply {
                put("username", cleanUser)
                put("password", cleanPass)
            }.toString()

            var lastNonNotFoundCode = 404
            var lastNonNotFoundMsg: String? = null
            var sawNotFoundCount = 0

            for (path in candidates) {
                val url = "$BASE_URL$path"
                val jsonReq = buildRequestBuilder(url)
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                var retryAsForm = false
                NetworkClient.okHttpClient.newCall(jsonReq).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    val contentType = response.header("Content-Type")
                    val setCookies = response.headers("Set-Cookie")
                    val combinedCookies = extractCookiesFromResponseAndJar(setCookies, activeCookieHeader)

                    if (isCloudflareChallenge(response.code, bodyStr)) {
                        return@withContext OnlyhavenAuthResult.NeedsBrowserVerification(
                            "Verification is required by cum.st. Opening Browser Sign In to continue…"
                        )
                    }

                    if (response.code == 404 || response.code == 405 ||
                        (response.isSuccessful && isHtmlResponse(contentType, bodyStr))
                    ) {
                        sawNotFoundCount++
                        return@use
                    }

                    if (response.code == 415) {
                        retryAsForm = true
                        return@use
                    }

                    if (!response.isSuccessful) {
                        val errMsg = extractErrorMessage(bodyStr)
                        if (response.code == 400 || response.code == 401 || response.code == 422) {
                            // Genuine auth error (e.g. invalid credentials) -> stop immediately!
                            resolvedEndpoints[KEY_LOGIN] = path
                            return@withContext OnlyhavenAuthResult.Error(
                                errMsg ?: "Invalid username or password (HTTP ${response.code})"
                            )
                        }
                        lastNonNotFoundCode = response.code
                        lastNonNotFoundMsg = errMsg
                        return@use
                    }

                    // Success!
                    resolvedEndpoints[KEY_LOGIN] = path
                    val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                    val (resolvedUsername, resolvedUserId) = extractUserInfoFromJson(json, cleanUser)
                    val token = extractTokenFromJson(json)
                    val finalCookieHeader = combinedCookies.ifBlank { activeCookieHeader }
                    if (finalCookieHeader.isBlank() && token.isBlank()) {
                        // Endpoint responded 200 without issuing a cookie or token — try browser fallback
                        return@withContext OnlyhavenAuthResult.NeedsBrowserVerification(
                            "Could not capture a session directly. Opening Browser Sign In to finish signing in…"
                        )
                    }

                    val session = OnlyhavenAuthSession(
                        username = resolvedUsername.ifBlank { cleanUser },
                        userId = resolvedUserId,
                        cookieHeader = finalCookieHeader,
                        userAgent = activeUserAgent,
                        updatedAt = System.currentTimeMillis(),
                        authToken = token,
                        endpointHintsJson = serializeEndpointHints()
                    )
                    restoreSessionCookies(session)
                    return@withContext OnlyhavenAuthResult.Success(session)
                }

                if (retryAsForm) {
                    val formBody = FormBody.Builder()
                        .add("username", cleanUser)
                        .add("password", cleanPass)
                        .build()
                    val formReq = buildRequestBuilder(url).post(formBody).build()
                    NetworkClient.okHttpClient.newCall(formReq).execute().use { response ->
                        val bodyStr = response.body?.string().orEmpty()
                        val setCookies = response.headers("Set-Cookie")
                        val combinedCookies = extractCookiesFromResponseAndJar(setCookies, activeCookieHeader)
                        if (isCloudflareChallenge(response.code, bodyStr)) {
                            return@withContext OnlyhavenAuthResult.NeedsBrowserVerification(
                                "Verification is required by cum.st. Opening Browser Sign In to continue…"
                            )
                        }
                        if (response.isSuccessful && !isHtmlResponse(response.header("Content-Type"), bodyStr)) {
                            resolvedEndpoints[KEY_LOGIN] = path
                            val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                            val (resolvedUsername, resolvedUserId) = extractUserInfoFromJson(json, cleanUser)
                            val token = extractTokenFromJson(json)
                            val session = OnlyhavenAuthSession(
                                username = resolvedUsername.ifBlank { cleanUser },
                                userId = resolvedUserId,
                                cookieHeader = combinedCookies.ifBlank { activeCookieHeader },
                                userAgent = activeUserAgent,
                                updatedAt = System.currentTimeMillis(),
                                authToken = token,
                                endpointHintsJson = serializeEndpointHints()
                            )
                            if (session.hasCredentials()) {
                                restoreSessionCookies(session)
                                return@withContext OnlyhavenAuthResult.Success(session)
                            }
                        } else if (response.code == 400 || response.code == 401 || response.code == 422) {
                            return@withContext OnlyhavenAuthResult.Error(
                                extractErrorMessage(bodyStr) ?: "Invalid username or password (HTTP ${response.code})"
                            )
                        }
                    }
                }
            }

            if (sawNotFoundCount == candidates.size) {
                return@withContext OnlyhavenAuthResult.NeedsBrowserVerification(
                    "cum.st requires signing in through its account page. Opening Browser Sign In…"
                )
            }

            OnlyhavenAuthResult.Error(lastNonNotFoundMsg ?: "Sign in failed (HTTP $lastNonNotFoundCode)")
        } catch (e: Exception) {
            Log.e(TAG, "Onlyhaven login error: ${e.javaClass.simpleName}")
            OnlyhavenAuthResult.Error(e.localizedMessage ?: "Network error while signing in to cum.st")
        }
    }

    suspend fun register(
        usernameInput: String,
        passwordInput: String
    ): OnlyhavenAuthResult = withContext(Dispatchers.IO) {
        val cleanUser = usernameInput.trim()
        val cleanPass = passwordInput
        if (cleanUser.isEmpty() || cleanPass.isEmpty()) {
            return@withContext OnlyhavenAuthResult.Error("Please enter both username and password.")
        }

        ensureEndpointsDiscovered()

        val candidates = buildCandidatePaths(
            cacheKey = KEY_REGISTER,
            defaults = listOf(
                "/api/v1/authentication/register",
                "/api/v1/auth/register",
                "/api/v1/account/register",
                "/api/v1/register",
                "/api/authentication/register",
                "/api/auth/register"
            )
        )

        try {
            val payload = JSONObject().apply {
                put("username", cleanUser)
                put("password", cleanPass)
            }.toString()

            var lastNonNotFoundCode = 404
            var lastNonNotFoundMsg: String? = null
            var sawNotFoundCount = 0

            for (path in candidates) {
                val request = buildRequestBuilder("$BASE_URL$path")
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    val contentType = response.header("Content-Type")
                    val setCookies = response.headers("Set-Cookie")
                    val combinedCookies = extractCookiesFromResponseAndJar(setCookies, activeCookieHeader)

                    if (isCloudflareChallenge(response.code, bodyStr)) {
                        return@withContext OnlyhavenAuthResult.NeedsBrowserVerification(
                            "Verification is required by cum.st. Opening Browser Sign In to finish creating your account…"
                        )
                    }

                    if (response.code == 404 || response.code == 405 ||
                        (response.isSuccessful && isHtmlResponse(contentType, bodyStr))
                    ) {
                        sawNotFoundCount++
                        return@use
                    }

                    if (!response.isSuccessful) {
                        val errMsg = extractErrorMessage(bodyStr)
                        if (response.code == 400 || response.code == 409 || response.code == 422) {
                            resolvedEndpoints[KEY_REGISTER] = path
                            return@withContext OnlyhavenAuthResult.Error(
                                errMsg ?: "Registration failed (HTTP ${response.code})"
                            )
                        }
                        lastNonNotFoundCode = response.code
                        lastNonNotFoundMsg = errMsg
                        return@use
                    }

                    resolvedEndpoints[KEY_REGISTER] = path
                    val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                    val (resolvedUsername, resolvedUserId) = extractUserInfoFromJson(json, cleanUser)
                    val token = extractTokenFromJson(json)
                    val finalCookieHeader = combinedCookies.ifBlank { activeCookieHeader }
                    val session = OnlyhavenAuthSession(
                        username = resolvedUsername.ifBlank { cleanUser },
                        userId = resolvedUserId,
                        cookieHeader = finalCookieHeader,
                        userAgent = activeUserAgent,
                        updatedAt = System.currentTimeMillis(),
                        authToken = token,
                        endpointHintsJson = serializeEndpointHints()
                    )
                    if (!session.hasCredentials()) {
                        // Registration succeeded without auto-login cookie; attempt immediate login
                        val loginRes = login(cleanUser, cleanPass)
                        return@withContext loginRes
                    }
                    restoreSessionCookies(session)
                    return@withContext OnlyhavenAuthResult.Success(session)
                }
            }

            if (sawNotFoundCount == candidates.size) {
                return@withContext OnlyhavenAuthResult.NeedsBrowserVerification(
                    "cum.st requires creating an account through its account page. Opening Browser Sign In…"
                )
            }

            OnlyhavenAuthResult.Error(lastNonNotFoundMsg ?: "Registration failed (HTTP $lastNonNotFoundCode)")
        } catch (e: Exception) {
            Log.e(TAG, "Onlyhaven register error: ${e.javaClass.simpleName}")
            OnlyhavenAuthResult.Error(e.localizedMessage ?: "Network error while creating account on cum.st")
        }
    }

    suspend fun verifySessionFromCookies(
        cookieHeader: String,
        userAgent: String = NetworkClient.DEFAULT_BROWSER_UA,
        fallbackUsername: String = ""
    ): OnlyhavenAuthResult = verifySessionFromCapture(
        OnlyhavenBrowserCapture(
            cookieHeader = cookieHeader,
            userAgent = userAgent,
            detectedUsername = fallbackUsername
        )
    )

    suspend fun verifySessionFromCapture(
        capture: OnlyhavenBrowserCapture,
        fallbackUsername: String = ""
    ): OnlyhavenAuthResult = withContext(Dispatchers.IO) {
        val cleanCookie = capture.cookieHeader.trim()
        val cleanToken = capture.authToken.trim()
        val cleanUa = capture.userAgent.ifBlank { NetworkClient.DEFAULT_BROWSER_UA }
        val userHint = capture.detectedUsername.trim().ifBlank { fallbackUsername.trim() }

        if (cleanCookie.isEmpty() && cleanToken.isEmpty()) {
            return@withContext OnlyhavenAuthResult.Error(
                "No session credentials were found yet. Please finish signing in on cum.st/account first."
            )
        }

        try {
            absorbObservedEndpoints(capture.observedEndpoints)
            if (cleanCookie.isNotEmpty()) {
                NetworkClient.seedCookieHeader("$BASE_URL/", cleanCookie)
            }
            ensureEndpointsDiscovered()

            var mergedCookies = cleanCookie

            // Layer 1: Verify against discovered + prioritized /api/v1/ account endpoints
            val meCandidates = buildCandidatePaths(
                cacheKey = KEY_ME,
                defaults = listOf(
                    "/api/v1/account",
                    "/api/v1/authentication/me",
                    "/api/v1/auth/me",
                    "/api/v1/account/me",
                    "/api/v1/user/me",
                    "/api/v1/me",
                    "/api/v1/session",
                    "/api/account",
                    "/api/auth/me"
                )
            )

            var sawCloudflare = false
            var sawExplicitUnauthorized = false

            for (path in meCandidates) {
                val request = buildRequestBuilder(
                    url = "$BASE_URL$path",
                    cookieHeaderOverride = mergedCookies,
                    authTokenOverride = cleanToken,
                    userAgentOverride = cleanUa
                ).get().build()

                NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    val contentType = response.header("Content-Type")
                    val setCookies = response.headers("Set-Cookie")
                    if (setCookies.isNotEmpty()) {
                        mergedCookies = extractCookiesFromResponseAndJar(setCookies, mergedCookies)
                    }

                    if (isCloudflareChallenge(response.code, bodyStr)) {
                        sawCloudflare = true
                        return@use
                    }

                    if (response.code == 404 || response.code == 405 || isHtmlResponse(contentType, bodyStr)) {
                        return@use
                    }

                    if (response.code == 401) {
                        sawExplicitUnauthorized = true
                        return@use
                    }

                    if (!response.isSuccessful) {
                        return@use
                    }

                    val json = runCatching { JSONObject(bodyStr) }.getOrNull() ?: return@use
                    if (looksAuthenticatedJson(json)) {
                        resolvedEndpoints[KEY_ME] = path
                        val (username, userId) = extractUserInfoFromJson(json, userHint)
                        val session = OnlyhavenAuthSession(
                            username = username.ifBlank { "Onlyhaven User" },
                            userId = userId.ifBlank { capture.detectedUserId.trim() },
                            cookieHeader = mergedCookies,
                            userAgent = cleanUa,
                            updatedAt = System.currentTimeMillis(),
                            authToken = cleanToken.ifBlank { extractTokenFromJson(json) },
                            endpointHintsJson = serializeEndpointHints()
                        )
                        restoreSessionCookies(session)
                        return@withContext OnlyhavenAuthResult.Success(session)
                    } else {
                        sawExplicitUnauthorized = true
                    }
                }
            }

            // Layer 2: Probe authenticated favorites endpoints (many Kemono/Coomer forks expose favorites directly)
            val favCreatorsCandidates = buildCandidatePaths(
                cacheKey = KEY_FAV_CREATORS,
                defaults = listOf(
                    "/api/v1/account/favorites?type=artist",
                    "/api/v1/account/favorites?type=creator",
                    "/api/v1/favorites?type=artist",
                    "/api/v1/favorites/creators",
                    "/api/v1/bookmarks?type=creator",
                    "/api/v1/bookmarks/creators",
                    "/api/account/favorites?type=artist"
                )
            )
            for (path in favCreatorsCandidates) {
                val request = buildRequestBuilder(
                    url = "$BASE_URL$path",
                    cookieHeaderOverride = mergedCookies,
                    authTokenOverride = cleanToken,
                    userAgentOverride = cleanUa
                ).get().build()

                NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    val contentType = response.header("Content-Type")
                    if (isCloudflareChallenge(response.code, bodyStr)) {
                        sawCloudflare = true
                        return@use
                    }
                    if (response.code == 401) {
                        sawExplicitUnauthorized = true
                        return@use
                    }
                    if (!response.isSuccessful || isHtmlResponse(contentType, bodyStr)) return@use
                    val trimmed = bodyStr.trim()
                    val looksValidJson = trimmed.startsWith("[") ||
                        (trimmed.startsWith("{") && runCatching { JSONObject(trimmed) }.isSuccess)
                    if (looksValidJson) {
                        resolvedEndpoints[KEY_FAV_CREATORS] = path
                        val session = OnlyhavenAuthSession(
                            username = userHint.ifBlank { "Onlyhaven User" },
                            userId = capture.detectedUserId.trim(),
                            cookieHeader = mergedCookies,
                            userAgent = cleanUa,
                            updatedAt = System.currentTimeMillis(),
                            authToken = cleanToken,
                            endpointHintsJson = serializeEndpointHints()
                        )
                        restoreSessionCookies(session)
                        return@withContext OnlyhavenAuthResult.Success(session)
                    }
                }
            }

            // Layer 3: Verify authenticated /account/ page or WebView-confirmed signed-in DOM state
            var htmlConfirmedSignedIn = false
            var htmlExtractedUsername = ""
            runCatching {
                val accountPageReq = buildRequestBuilder(
                    url = ACCOUNT_WEB_URL,
                    cookieHeaderOverride = mergedCookies,
                    authTokenOverride = cleanToken,
                    userAgentOverride = cleanUa,
                    acceptHeader = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
                ).get().build()
                NetworkClient.okHttpClient.newCall(accountPageReq).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && !isCloudflareChallenge(resp.code, bodyStr)) {
                        val lower = bodyStr.lowercase()
                        val hasSignOutUi = lower.contains("log out") ||
                            lower.contains("logout") ||
                            lower.contains("sign out") ||
                            lower.contains("signout")
                        val hasPasswordInput = lower.contains("type=\"password\"") ||
                            lower.contains("type='password'")
                        if (hasSignOutUi && !hasPasswordInput) {
                            htmlConfirmedSignedIn = true
                            htmlExtractedUsername = HTML_USERNAME_REGEX.find(bodyStr)
                                ?.groupValues?.getOrNull(1)?.trim().orEmpty()
                        }
                    }
                }
            }

            val hasNonCloudflareAuthCookie = hasLikelyAuthCookie(mergedCookies)
            if (htmlConfirmedSignedIn ||
                (capture.pageConfirmedSignedIn && (hasNonCloudflareAuthCookie || cleanToken.isNotBlank()))
            ) {
                val resolvedName = userHint
                    .ifBlank { htmlExtractedUsername }
                    .ifBlank { "Onlyhaven User" }
                val session = OnlyhavenAuthSession(
                    username = resolvedName,
                    userId = capture.detectedUserId.trim(),
                    cookieHeader = mergedCookies,
                    userAgent = cleanUa,
                    updatedAt = System.currentTimeMillis(),
                    authToken = cleanToken,
                    endpointHintsJson = serializeEndpointHints()
                )
                restoreSessionCookies(session)
                return@withContext OnlyhavenAuthResult.Success(session)
            }

            if (sawCloudflare) {
                return@withContext OnlyhavenAuthResult.NeedsBrowserVerification(
                    "Cloudflare verification is still pending. Complete the check in Browser Sign In and try again."
                )
            }
            if (sawExplicitUnauthorized) {
                return@withContext OnlyhavenAuthResult.Error(
                    "You are not signed in on cum.st yet. Log in inside the browser window first."
                )
            }

            OnlyhavenAuthResult.Error(
                "Could not confirm an active cum.st session yet. Make sure you finished logging in on cum.st/account."
            )
        } catch (e: Exception) {
            Log.w(TAG, "verifySessionFromCapture failed: ${e.javaClass.simpleName}")
            OnlyhavenAuthResult.Error(e.localizedMessage ?: "Could not verify cum.st session")
        }
    }

    internal fun hasLikelyAuthCookie(cookieHeader: String): Boolean {
        if (cookieHeader.isBlank()) return false
        val cfOnlyPrefixes = listOf("__cf", "cf_", "_cf", "__ddg", "ddg_")
        val names = cookieHeader.split(";")
            .mapNotNull { segment ->
                val eq = segment.indexOf('=')
                if (eq > 0) segment.substring(0, eq).trim().lowercase() else null
            }
            .filter { it.isNotEmpty() }
        if (names.isEmpty()) return false
        return names.any { name ->
            cfOnlyPrefixes.none { prefix -> name.startsWith(prefix) }
        }
    }

    private fun encodePathSegment(raw: String): String {
        return URLEncoder.encode(raw.trim(), "UTF-8").replace("+", "%20")
    }

    suspend fun logout(): Boolean = withContext(Dispatchers.IO) {
        try {
            val candidates = buildCandidatePaths(
                cacheKey = KEY_LOGOUT,
                defaults = listOf(
                    "/api/v1/authentication/logout",
                    "/api/v1/auth/logout",
                    "/api/v1/account/logout",
                    "/api/auth/logout"
                )
            )
            for (path in candidates) {
                val request = buildRequestBuilder("$BASE_URL$path")
                    .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                val done = runCatching {
                    NetworkClient.okHttpClient.newCall(request).execute().use { resp ->
                        resp.isSuccessful || resp.code == 401
                    }
                }.getOrDefault(false)
                if (done) {
                    resolvedEndpoints[KEY_LOGOUT] = path
                    break
                }
            }
        } catch (_: Exception) {
        } finally {
            restoreSessionCookies(null)
        }
        true
    }

    suspend fun fetchFavoriteCreators(): Result<List<OnlyhavenCreator>> = withContext(Dispatchers.IO) {
        ensureEndpointsDiscovered()
        val candidates = buildCandidatePaths(
            cacheKey = KEY_FAV_CREATORS,
            defaults = listOf(
                "/api/v1/account/favorites?type=artist",
                "/api/v1/account/favorites?type=creator",
                "/api/v1/favorites?type=artist",
                "/api/v1/favorites/creators",
                "/api/v1/bookmarks?type=creator",
                "/api/v1/bookmarks/creators",
                "/api/account/favorites?type=artist"
            )
        )
        try {
            var lastCode = 404
            for (path in candidates) {
                val request = buildRequestBuilder("$BASE_URL$path")
                    .get()
                    .build()

                NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    val contentType = response.header("Content-Type")
                    if (response.code == 404 || response.code == 405 || isHtmlResponse(contentType, bodyStr)) {
                        lastCode = response.code
                        return@use
                    }
                    if (!response.isSuccessful) {
                        lastCode = response.code
                        if (response.code == 401 || response.code == 403) {
                            return@withContext Result.failure(
                                IllegalStateException("Session expired or unauthorized (HTTP ${response.code})")
                            )
                        }
                        return@use
                    }
                    resolvedEndpoints[KEY_FAV_CREATORS] = path
                    val parsed = parseFavoriteCreatorsJson(bodyStr)
                    return@withContext Result.success(parsed)
                }
            }
            Result.failure(IllegalStateException("Failed to fetch favorite creators (HTTP $lastCode)"))
        } catch (e: Exception) {
            Log.w(TAG, "fetchFavoriteCreators error: ${e.javaClass.simpleName}")
            Result.failure(e)
        }
    }

    internal fun parseFavoriteCreatorsJson(jsonStr: String): List<OnlyhavenCreator> {
        if (jsonStr.isBlank()) return emptyList()
        val creators = mutableListOf<OnlyhavenCreator>()
        val trimmed = jsonStr.trim()
        val array: JSONArray? = if (trimmed.startsWith("[")) {
            runCatching { JSONArray(trimmed) }.getOrNull()
        } else {
            val root = runCatching { JSONObject(trimmed) }.getOrNull()
            root?.optJSONArray("favorites")
                ?: root?.optJSONArray("bookmarks")
                ?: root?.optJSONArray("creators")
                ?: root?.optJSONArray("artists")
                ?: root?.optJSONArray("items")
                ?: root?.optJSONArray("data")
        }
        if (array == null) return emptyList()

        val now = System.currentTimeMillis()
        for (i in 0 until array.length()) {
            val rawObj = array.optJSONObject(i) ?: continue
            val item = rawObj.optJSONObject("creator")
                ?: rawObj.optJSONObject("artist")
                ?: rawObj
            val id = item.optString("id").trim()
                .ifBlank { item.optString("creatorId").trim() }
                .ifBlank { item.optString("user_id").trim() }
            if (id.isEmpty()) continue
            val service = item.optString("service").trim()
                .ifBlank { rawObj.optString("service").trim() }
                .ifBlank { "onlyfans" }
                .lowercase()
            val name = item.optString("name").trim()
                .ifBlank { item.optString("username").trim() }
                .ifBlank { id }
            val displayName = item.optString("displayName").trim()
                .ifBlank { item.optString("display_name").trim() }
                .ifBlank { name }
            val updated = item.optLong("updated", 0L)
            val profileUrl = "$BASE_URL/creators/$service/$id?display=collages"
            val avatarUrl = item.optString("avatarUrl").trim()
                .ifBlank { item.optString("avatar").trim() }
                .ifBlank {
                    if (updated > 0L) "$IMG_BASE/creator/$service/$id/avatar.webp?v=$updated"
                    else "$IMG_BASE/creator/$service/$id/avatar.webp"
                }
            val headerUrl = item.optString("headerUrl").trim()
                .ifBlank { item.optString("header").trim() }
                .ifBlank {
                    if (updated > 0L) "$IMG_BASE/creator/$service/$id/header.webp?v=$updated"
                    else "$IMG_BASE/creator/$service/$id/header.webp"
                }
            val savedAt = rawObj.optLong("savedAt", rawObj.optLong("createdAt", rawObj.optLong("faved_seq", 0L))).let { ts ->
                when {
                    ts <= 0L -> now - i * 1000L
                    ts < 100_000_000_000L -> ts * 1000L
                    else -> ts
                }
            }

            creators.add(
                OnlyhavenCreator(
                    id = id,
                    name = name,
                    displayName = displayName,
                    service = service,
                    profileUrl = profileUrl,
                    avatarUrl = avatarUrl,
                    headerUrl = headerUrl,
                    postCount = item.optInt("postCount", item.optInt("post_count", 0)),
                    videoCount = item.optInt("videoCount", item.optInt("video_count", 0)),
                    imageCount = item.optInt("imageCount", item.optInt("image_count", 0)),
                    savedAt = savedAt,
                    gender = item.optString("gender", "")
                )
            )
        }
        return creators.distinctBy { "${it.service.lowercase()}_${it.id.lowercase()}" }
    }

    suspend fun fetchFavoritePosts(): Result<List<OnlyhavenSavedPost>> = withContext(Dispatchers.IO) {
        ensureEndpointsDiscovered()
        val candidates = buildCandidatePaths(
            cacheKey = KEY_FAV_POSTS,
            defaults = listOf(
                "/api/v1/account/favorites?type=post",
                "/api/v1/favorites?type=post",
                "/api/v1/favorites/posts",
                "/api/v1/bookmarks?type=post",
                "/api/v1/bookmarks/posts",
                "/api/account/favorites?type=post"
            )
        )
        try {
            var lastCode = 404
            for (path in candidates) {
                val request = buildRequestBuilder("$BASE_URL$path")
                    .get()
                    .build()

                NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    val contentType = response.header("Content-Type")
                    if (response.code == 404 || response.code == 405 || isHtmlResponse(contentType, bodyStr)) {
                        lastCode = response.code
                        return@use
                    }
                    if (!response.isSuccessful) {
                        lastCode = response.code
                        if (response.code == 401 || response.code == 403) {
                            return@withContext Result.failure(
                                IllegalStateException("Session expired or unauthorized (HTTP ${response.code})")
                            )
                        }
                        return@use
                    }
                    resolvedEndpoints[KEY_FAV_POSTS] = path
                    val parsed = parseFavoritePostsJson(bodyStr)
                    return@withContext Result.success(parsed)
                }
            }
            Result.failure(IllegalStateException("Failed to fetch favorite posts (HTTP $lastCode)"))
        } catch (e: Exception) {
            Log.w(TAG, "fetchFavoritePosts error: ${e.javaClass.simpleName}")
            Result.failure(e)
        }
    }

    internal fun parseFavoritePostsJson(jsonStr: String): List<OnlyhavenSavedPost> {
        if (jsonStr.isBlank()) return emptyList()
        val savedPosts = mutableListOf<OnlyhavenSavedPost>()
        val trimmed = jsonStr.trim()
        val array: JSONArray? = if (trimmed.startsWith("[")) {
            runCatching { JSONArray(trimmed) }.getOrNull()
        } else {
            val root = runCatching { JSONObject(trimmed) }.getOrNull()
            root?.optJSONArray("favorites")
                ?: root?.optJSONArray("bookmarks")
                ?: root?.optJSONArray("posts")
                ?: root?.optJSONArray("items")
                ?: root?.optJSONArray("data")
        }
        if (array == null) return emptyList()

        val now = System.currentTimeMillis()
        for (i in 0 until array.length()) {
            val rawObj = array.optJSONObject(i) ?: continue
            val postObj = rawObj.optJSONObject("post") ?: rawObj
            val mediaItem = OnlyhavenScraper.parsePostObject(postObj) ?: continue

            val creatorObj = rawObj.optJSONObject("creator")
                ?: postObj.optJSONObject("creator")
                ?: postObj.optJSONObject("user")
            val service = (
                rawObj.optString("service").ifBlank {
                    postObj.optString("service").ifBlank {
                        creatorObj?.optString("service").orEmpty()
                    }
                }
                ).trim().ifBlank { "onlyfans" }.lowercase()

            val creatorId = (
                rawObj.optString("creatorId").ifBlank {
                    rawObj.optString("user").ifBlank {
                        postObj.optString("user").ifBlank {
                            postObj.optString("creatorId").ifBlank {
                                creatorObj?.optString("id").orEmpty()
                            }
                        }
                    }
                }
                ).trim()

            val creatorName = (
                rawObj.optString("creatorName").ifBlank {
                    postObj.optString("creatorName").ifBlank {
                        postObj.optString("username").ifBlank {
                            creatorObj?.optString("name").orEmpty()
                        }
                    }
                }
                ).trim().ifBlank { creatorId }

            val creatorDisplayName = (
                rawObj.optString("creatorDisplayName").ifBlank {
                    postObj.optString("creatorDisplayName").ifBlank {
                        creatorObj?.optString("displayName").orEmpty()
                    }
                }
                ).trim().ifBlank { creatorName }

            val creatorAvatarUrl = (
                rawObj.optString("creatorAvatarUrl").ifBlank {
                    creatorObj?.optString("avatarUrl").orEmpty()
                }
                ).trim().ifBlank {
                    if (creatorId.isNotEmpty()) "$IMG_BASE/creator/$service/$creatorId/avatar.webp" else ""
                }

            val postId = mediaItem.postId.ifBlank { mediaItem.id }
            val key = if (service.isNotEmpty()) "${service}_$postId" else postId
            val savedAt = rawObj.optLong("savedAt", rawObj.optLong("createdAt", 0L)).let { ts ->
                when {
                    ts <= 0L -> now - i * 1000L
                    ts < 100_000_000_000L -> ts * 1000L
                    else -> ts
                }
            }

            savedPosts.add(
                OnlyhavenSavedPost(
                    id = key,
                    mediaItem = mediaItem,
                    creatorId = creatorId,
                    creatorName = creatorName,
                    creatorDisplayName = creatorDisplayName,
                    creatorService = service,
                    creatorAvatarUrl = creatorAvatarUrl,
                    savedAt = savedAt
                )
            )
        }
        return savedPosts.distinctBy { "${it.creatorService.lowercase()}_${it.mediaItem.postId.ifBlank { it.mediaItem.id }}" }
    }

    private fun creatorFavoritePrefixes(): List<String> = buildCandidatePaths(
        cacheKey = KEY_FAV_CREATOR_PREFIX,
        defaults = listOf(
            "/api/v1/favorites/creator",
            "/api/v1/account/favorites/creator",
            "/api/v1/favorites/artist",
            "/api/v1/bookmarks/creator",
            "/api/account/favorites/creator"
        )
    )

    private fun postFavoritePrefixes(): List<String> = buildCandidatePaths(
        cacheKey = KEY_FAV_POST_PREFIX,
        defaults = listOf(
            "/api/v1/favorites/post",
            "/api/v1/account/favorites/post",
            "/api/v1/bookmarks/post",
            "/api/account/favorites/post"
        )
    )

    suspend fun addFavoriteCreator(service: String, creatorId: String): Boolean = withContext(Dispatchers.IO) {
        val cleanService = encodePathSegment(service.trim().lowercase().ifEmpty { "onlyfans" })
        val cleanId = encodePathSegment(creatorId)
        if (cleanId.isEmpty()) return@withContext false
        ensureEndpointsDiscovered()
        try {
            for (prefix in creatorFavoritePrefixes()) {
                val request = buildRequestBuilder("$BASE_URL$prefix/$cleanService/$cleanId")
                    .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                val outcome = NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful -> {
                            resolvedEndpoints[KEY_FAV_CREATOR_PREFIX] = prefix
                            true
                        }
                        response.code == 404 || response.code == 405 -> null
                        else -> false
                    }
                }
                if (outcome != null) return@withContext outcome
            }
            false
        } catch (e: Exception) {
            Log.w(TAG, "addFavoriteCreator failed: ${e.javaClass.simpleName}")
            false
        }
    }

    suspend fun removeFavoriteCreator(service: String, creatorId: String): Boolean = withContext(Dispatchers.IO) {
        val cleanService = encodePathSegment(service.trim().lowercase().ifEmpty { "onlyfans" })
        val cleanId = encodePathSegment(creatorId)
        if (cleanId.isEmpty()) return@withContext false
        ensureEndpointsDiscovered()
        try {
            for (prefix in creatorFavoritePrefixes()) {
                val request = buildRequestBuilder("$BASE_URL$prefix/$cleanService/$cleanId")
                    .delete()
                    .build()
                val outcome = NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful -> {
                            resolvedEndpoints[KEY_FAV_CREATOR_PREFIX] = prefix
                            true
                        }
                        response.code == 404 || response.code == 405 -> null
                        else -> false
                    }
                }
                if (outcome != null) return@withContext outcome
            }
            false
        } catch (e: Exception) {
            Log.w(TAG, "removeFavoriteCreator failed: ${e.javaClass.simpleName}")
            false
        }
    }

    suspend fun addFavoritePost(service: String, creatorId: String, postId: String): Boolean = withContext(Dispatchers.IO) {
        val cleanService = encodePathSegment(service.trim().lowercase().ifEmpty { "onlyfans" })
        val cleanCreatorId = encodePathSegment(creatorId)
        val cleanPostId = encodePathSegment(postId)
        if (cleanCreatorId.isEmpty() || cleanPostId.isEmpty()) return@withContext false
        ensureEndpointsDiscovered()
        try {
            for (prefix in postFavoritePrefixes()) {
                val request = buildRequestBuilder("$BASE_URL$prefix/$cleanService/$cleanCreatorId/$cleanPostId")
                    .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                val outcome = NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful -> {
                            resolvedEndpoints[KEY_FAV_POST_PREFIX] = prefix
                            true
                        }
                        response.code == 404 || response.code == 405 -> null
                        else -> false
                    }
                }
                if (outcome != null) return@withContext outcome
            }
            false
        } catch (e: Exception) {
            Log.w(TAG, "addFavoritePost failed: ${e.javaClass.simpleName}")
            false
        }
    }

    suspend fun removeFavoritePost(service: String, creatorId: String, postId: String): Boolean = withContext(Dispatchers.IO) {
        val cleanService = encodePathSegment(service.trim().lowercase().ifEmpty { "onlyfans" })
        val cleanCreatorId = encodePathSegment(creatorId)
        val cleanPostId = encodePathSegment(postId)
        if (cleanCreatorId.isEmpty() || cleanPostId.isEmpty()) return@withContext false
        ensureEndpointsDiscovered()
        try {
            for (prefix in postFavoritePrefixes()) {
                val request = buildRequestBuilder("$BASE_URL$prefix/$cleanService/$cleanCreatorId/$cleanPostId")
                    .delete()
                    .build()
                val outcome = NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful -> {
                            resolvedEndpoints[KEY_FAV_POST_PREFIX] = prefix
                            true
                        }
                        response.code == 404 || response.code == 405 -> null
                        else -> false
                    }
                }
                if (outcome != null) return@withContext outcome
            }
            false
        } catch (e: Exception) {
            Log.w(TAG, "removeFavoritePost failed: ${e.javaClass.simpleName}")
            false
        }
    }
}
