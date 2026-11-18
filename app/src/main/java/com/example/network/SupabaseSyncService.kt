package com.example.network

import com.example.util.BackupEncodingResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class SupabaseUserProfile(
    val username: String = "",
    val avatarUrl: String = "",
    val avatarPosX: Float = 50f,
    val avatarPosY: Float = 50f,
    val avatarZoom: Float = 1.0f
)

data class SupabaseSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String,
    val username: String = "",
    val emailConfirmed: Boolean = true,
    val expiresAtEpochSec: Long = 0L,
    val avatarUrl: String = "",
    val avatarPosX: Float = 50f,
    val avatarPosY: Float = 50f,
    val avatarZoom: Float = 1.0f
)

sealed class SupabaseAuthResult {
    data class Authenticated(val session: SupabaseSession) : SupabaseAuthResult()
    data class ConfirmationRequired(
        val email: String,
        val userId: String,
        val message: String
    ) : SupabaseAuthResult()
}

data class SupabaseCloudVaultMeta(
    val payloadHash: String,
    val compressedBytes: Int,
    val rawBytes: Int,
    val itemsCount: Int,
    val updatedAtEpochMs: Long,
    val storageBackend: String // "table" or "user_metadata"
)

data class SupabaseRemoteSnapshot(
    val id: String,
    val createdAtMs: Long,
    val payloadHash: String,
    val compressedBytes: Int,
    val itemsCount: Int,
    val linksCount: Int = 0,
    val actorsCount: Int = 0,
    val studiosCount: Int = 0,
    val savedScenesCount: Int = 0,
    val historyCount: Int = 0,
    val payload: String
)

data class SupabaseUploadOutcome(
    val payloadHash: String,
    val compressedBytes: Int,
    val rawBytes: Int,
    val itemsCount: Int,
    val savingsPercent: Int,
    val updatedAtEpochMs: Long,
    val skippedUnchanged: Boolean,
    val storageBackend: String,
    val previousRemotePayload: String? = null,
    val previousRemoteHash: String = "",
    val previousRemoteItemsCount: Int = 0,
    val previousRemoteUpdatedAtMs: Long = 0L,
    val cloudSnapshotsCount: Int = 0
)

data class SupabaseDownloadOutcome(
    val payload: String,
    val payloadHash: String,
    val compressedBytes: Int,
    val rawBytes: Int,
    val itemsCount: Int,
    val storageBackend: String = "table",
    val updatedAtEpochMs: Long = 0L,
    val remoteSnapshots: List<SupabaseRemoteSnapshot> = emptyList()
)

/**
 * Supabase Auth (Email & Password + Email Confirmation) and Ultra-Compact Vault Sync Service.
 * Uses the user's Supabase project (`https://iduroxvkdefsjcnfmttu.supabase.co`) and Publishable Key.
 */
object SupabaseSyncService {

    const val DEFAULT_PROJECT_URL = "https://iduroxvkdefsjcnfmttu.supabase.co"
    const val DEFAULT_PUBLISHABLE_KEY = "sb_publishable_km-pSAZrnRRCMHgRDEBaLA_P3vpxMVF"

    const val SQL_SETUP_SCRIPT = """create table if not exists public.user_vault_sync (
  user_id uuid primary key references auth.users(id) on delete cascade,
  payload text not null,
  payload_hash text not null,
  compressed_bytes integer not null default 0,
  raw_bytes integer not null default 0,
  items_count integer not null default 0,
  updated_at timestamptz not null default now()
);

alter table public.user_vault_sync enable row level security;

create policy "Users manage own vault sync"
  on public.user_vault_sync
  for all
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);"""

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().removeSuffix("/")
        return if (trimmed.isNotEmpty()) trimmed else DEFAULT_PROJECT_URL
    }

    private fun normalizeApiKey(rawKey: String): String {
        val trimmed = rawKey.trim()
        return if (trimmed.isNotEmpty()) trimmed else DEFAULT_PUBLISHABLE_KEY
    }

    private fun Request.Builder.applySupabaseHeaders(
        apiKey: String,
        accessToken: String? = null
    ): Request.Builder {
        header("apikey", apiKey)
        header("Accept", "application/json")
        if (!accessToken.isNullOrBlank()) {
            header("Authorization", "Bearer ${accessToken.trim()}")
        } else if (apiKey.startsWith("eyJ")) {
            header("Authorization", "Bearer $apiKey")
        }
        return this
    }

    private fun parseErrorMessage(rawBody: String, code: Int): String {
        if (rawBody.isBlank()) return "HTTP $code"
        return runCatching {
            val obj = JSONObject(rawBody)
            obj.optString("msg")
                .ifBlank { obj.optString("error_description") }
                .ifBlank { obj.optString("message") }
                .ifBlank { obj.optString("error") }
                .ifBlank { "HTTP $code" }
        }.getOrDefault("HTTP $code")
    }

    private fun parseErrorCode(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        return runCatching {
            val obj = JSONObject(rawBody)
            obj.optString("error_code").ifBlank { obj.optString("code") }
        }.getOrDefault("")
    }

    /**
     * Strictly accepts external HTTP/HTTPS image URLs only (never data URIs, base64 blobs, or local file/content URIs).
     */
    fun sanitizeAvatarUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > 2048) return null
        val lower = trimmed.lowercase(Locale.US)
        if (lower.startsWith("data:") ||
            lower.startsWith("content:") ||
            lower.startsWith("file:") ||
            lower.contains(";base64,")
        ) {
            return null
        }
        val parsed = trimmed.toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "http" && parsed.scheme != "https") return null
        if (parsed.host.isBlank()) return null
        return trimmed
    }

    private val USERNAME_REGEX = Regex("^[a-zA-Z0-9._-]{3,24}$")

    fun sanitizeUsername(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (!USERNAME_REGEX.matches(trimmed)) return null
        return trimmed
    }

    private fun extractUserProfile(userObj: JSONObject?): SupabaseUserProfile {
        val meta = userObj?.optJSONObject("user_metadata")
        val rawUsername = meta?.optString("username").orEmpty().trim()
        val cleanUsername = sanitizeUsername(rawUsername) ?: rawUsername.takeIf { it.isNotEmpty() && !it.contains("@") }.orEmpty()
        val url = sanitizeAvatarUrl(meta?.optString("avatar_url")).orEmpty()
        val posX = (meta?.optDouble("avatar_pos_x", 50.0) ?: 50.0).toFloat().let { if (it.isNaN()) 50f else it.coerceIn(0f, 100f) }
        val posY = (meta?.optDouble("avatar_pos_y", 50.0) ?: 50.0).toFloat().let { if (it.isNaN()) 50f else it.coerceIn(0f, 100f) }
        val zoom = (meta?.optDouble("avatar_zoom", 1.0) ?: 1.0).toFloat().let { if (it.isNaN()) 1.0f else it.coerceIn(1.0f, 3.0f) }
        return SupabaseUserProfile(
            username = cleanUsername,
            avatarUrl = url,
            avatarPosX = posX,
            avatarPosY = posY,
            avatarZoom = zoom
        )
    }

    suspend fun isUsernameAvailable(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        username: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val cleanUsername = sanitizeUsername(username)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Username must be 3-24 characters (letters, numbers, '.', '_', '-')")
                )
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val bodyJson = JSONObject().apply {
                put("p_username", cleanUsername)
            }.toString()

            val req = Request.Builder()
                .url("$baseUrl/rest/v1/rpc/is_username_available")
                .applySupabaseHeaders(apiKey = key)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            NetworkClient.okHttpClient.newCall(req).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty().trim()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException(parseErrorMessage(respBody, resp.code)))
                }
                val available = respBody.equals("true", ignoreCase = true)
                Result.success(available)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun resolveEmailByUsername(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        username: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanUsername = username.trim()
            if (cleanUsername.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Please enter your username"))
            }
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val bodyJson = JSONObject().apply {
                put("p_username", cleanUsername)
            }.toString()

            val req = Request.Builder()
                .url("$baseUrl/rest/v1/rpc/get_email_by_username")
                .applySupabaseHeaders(apiKey = key)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            NetworkClient.okHttpClient.newCall(req).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty().trim()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException(parseErrorMessage(respBody, resp.code)))
                }
                val resolvedEmail = runCatching {
                    val wrapper = JSONObject("{\"v\":${respBody.ifBlank { "null" }}}")
                    if (wrapper.isNull("v")) "" else wrapper.optString("v", "").trim()
                }.getOrDefault("")
                if (resolvedEmail.isBlank() || !resolvedEmail.contains("@")) {
                    return@withContext Result.failure(
                        IllegalArgumentException("No account found with username '$cleanUsername'")
                    )
                }
                Result.success(resolvedEmail)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Sign up a new user with Unique Username, Email & Password.
     * Supports Supabase's "Confirm email" requirement cleanly.
     */
    suspend fun signUpWithEmail(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        email: String,
        password: String,
        username: String = ""
    ): Result<SupabaseAuthResult> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val cleanUsername = sanitizeUsername(username)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Username must be 3-24 characters (letters, numbers, '.', '_', '-')")
                )
            val cleanEmail = email.trim()
            if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
                return@withContext Result.failure(IllegalArgumentException("Please enter a valid email address"))
            }
            if (password.length < 6) {
                return@withContext Result.failure(IllegalArgumentException("Password must be at least 6 characters"))
            }

            // Check uniqueness before triggering auth email so duplicate usernames fail cleanly & quickly
            val availabilityRes = isUsernameAvailable(
                projectUrl = baseUrl,
                apiKey = key,
                username = cleanUsername
            )
            if (availabilityRes.isSuccess && availabilityRes.getOrNull() == false) {
                return@withContext Result.failure(
                    IllegalStateException("Username '$cleanUsername' is already taken. Please choose another.")
                )
            }

            val bodyJson = JSONObject().apply {
                put("email", cleanEmail)
                put("password", password)
                put(
                    "data",
                    JSONObject().apply {
                        put("username", cleanUsername)
                    }
                )
            }.toString()

            val request = Request.Builder()
                .url("$baseUrl/auth/v1/signup")
                .applySupabaseHeaders(apiKey = key)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = parseErrorMessage(respBody, response.code)
                    val friendlyErr = if (
                        errMsg.contains("Database error saving new user", ignoreCase = true) ||
                        errMsg.contains("duplicate key", ignoreCase = true) ||
                        errMsg.contains("profiles_username", ignoreCase = true)
                    ) {
                        "Username '$cleanUsername' is already taken or invalid. Please choose another."
                    } else {
                        errMsg
                    }
                    return@withContext Result.failure(IllegalStateException(friendlyErr))
                }

                val json = JSONObject(respBody)
                val accessToken = json.optString("access_token").trim()
                val refreshToken = json.optString("refresh_token").trim()
                val userObj = json.optJSONObject("user") ?: json
                val userId = userObj.optString("id").trim()
                val userEmail = userObj.optString("email", cleanEmail).trim()

                // Check if identities array is empty (Supabase returns empty identities if user already exists when Confirm Email is on)
                val identities = userObj.optJSONArray("identities")
                if (identities != null && identities.length() == 0 && accessToken.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalStateException("This email is already registered. Please sign in or confirm your email.")
                    )
                }

                if (accessToken.isNotEmpty() && userId.isNotEmpty()) {
                    val expiresAt = json.optLong(
                        "expires_at",
                        (System.currentTimeMillis() / 1000L) + json.optLong("expires_in", 3600L)
                    )
                    val profile = extractUserProfile(userObj)
                    Result.success(
                        SupabaseAuthResult.Authenticated(
                            SupabaseSession(
                                accessToken = accessToken,
                                refreshToken = refreshToken,
                                userId = userId,
                                email = userEmail,
                                username = profile.username.ifBlank { cleanUsername },
                                emailConfirmed = true,
                                expiresAtEpochSec = expiresAt,
                                avatarUrl = profile.avatarUrl,
                                avatarPosX = profile.avatarPosX,
                                avatarPosY = profile.avatarPosY,
                                avatarZoom = profile.avatarZoom
                            )
                        )
                    )
                } else {
                    Result.success(
                        SupabaseAuthResult.ConfirmationRequired(
                            email = userEmail,
                            userId = userId,
                            message = "Confirmation email sent to $userEmail! Please open your email to confirm your account (or enter the verification code below), then Sign In."
                        )
                    )
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Sign in with either a Username or an Email address.
     */
    suspend fun signInWithIdentifier(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        identifier: String,
        password: String
    ): Result<SupabaseAuthResult> = withContext(Dispatchers.IO) {
        val cleanInput = identifier.trim()
        if (cleanInput.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Please enter your username or email address"))
        }
        if (password.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Please enter your password"))
        }
        if (cleanInput.contains("@")) {
            return@withContext signInWithEmail(
                projectUrl = projectUrl,
                apiKey = apiKey,
                email = cleanInput,
                password = password
            )
        }

        val emailRes = resolveEmailByUsername(
            projectUrl = projectUrl,
            apiKey = apiKey,
            username = cleanInput
        )
        if (emailRes.isFailure) {
            return@withContext Result.failure(
                emailRes.exceptionOrNull() ?: IllegalArgumentException("No account found with username '$cleanInput'")
            )
        }

        val resolvedEmail = emailRes.getOrThrow()
        val authRes = signInWithEmail(
            projectUrl = projectUrl,
            apiKey = apiKey,
            email = resolvedEmail,
            password = password
        )
        if (authRes.isFailure) {
            val rawMsg = authRes.exceptionOrNull()?.message.orEmpty()
            val cleanMsg = if (rawMsg.contains("Invalid login credentials", ignoreCase = true)) {
                "Invalid username or password."
            } else {
                rawMsg
            }
            return@withContext Result.failure(IllegalStateException(cleanMsg))
        }
        return@withContext when (val outcome = authRes.getOrThrow()) {
            is SupabaseAuthResult.Authenticated -> {
                val s = outcome.session
                Result.success(
                    SupabaseAuthResult.Authenticated(
                        s.copy(username = s.username.ifBlank { cleanInput })
                    )
                )
            }
            is SupabaseAuthResult.ConfirmationRequired -> Result.success(outcome)
        }
    }

    /**
     * Sign in an existing user with Email & Password.
     * Detects unconfirmed emails (`email_not_confirmed`) so the UI can guide the user or resend confirmation.
     */
    suspend fun signInWithEmail(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        email: String,
        password: String
    ): Result<SupabaseAuthResult> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val cleanEmail = email.trim()
            if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
                return@withContext Result.failure(IllegalArgumentException("Please enter a valid email address"))
            }
            if (password.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Please enter your password"))
            }

            val bodyJson = JSONObject().apply {
                put("email", cleanEmail)
                put("password", password)
            }.toString()

            val request = Request.Builder()
                .url("$baseUrl/auth/v1/token?grant_type=password")
                .applySupabaseHeaders(apiKey = key)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errCode = parseErrorCode(respBody)
                    val errMsg = parseErrorMessage(respBody, response.code)
                    if (errCode.equals("email_not_confirmed", ignoreCase = true) ||
                        errMsg.contains("Email not confirmed", ignoreCase = true)
                    ) {
                        return@withContext Result.success(
                            SupabaseAuthResult.ConfirmationRequired(
                                email = cleanEmail,
                                userId = "",
                                message = "Email ($cleanEmail) is awaiting confirmation. Click the confirmation link in your email inbox (or enter the verification code) and try again."
                            )
                        )
                    }
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }

                val json = JSONObject(respBody)
                val accessToken = json.optString("access_token").trim()
                val refreshToken = json.optString("refresh_token").trim()
                val userObj = json.optJSONObject("user")
                val userId = userObj?.optString("id").orEmpty().trim()
                val userEmail = userObj?.optString("email", cleanEmail).orEmpty().trim().ifEmpty { cleanEmail }
                val expiresAt = json.optLong(
                    "expires_at",
                    (System.currentTimeMillis() / 1000L) + json.optLong("expires_in", 3600L)
                )

                if (accessToken.isEmpty() || userId.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("Invalid session response from Supabase"))
                }

                val profile = extractUserProfile(userObj)
                Result.success(
                    SupabaseAuthResult.Authenticated(
                        SupabaseSession(
                            accessToken = accessToken,
                            refreshToken = refreshToken,
                            userId = userId,
                            email = userEmail,
                            username = profile.username,
                            emailConfirmed = true,
                            expiresAtEpochSec = expiresAt,
                            avatarUrl = profile.avatarUrl,
                            avatarPosX = profile.avatarPosX,
                            avatarPosY = profile.avatarPosY,
                            avatarZoom = profile.avatarZoom
                        )
                    )
                )
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Verify a 6-digit signup confirmation OTP code if the user received a code in their email.
     */
    suspend fun verifyEmailOtp(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        email: String,
        otpToken: String
    ): Result<SupabaseSession> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val cleanEmail = email.trim()
            val cleanToken = otpToken.trim()
            if (cleanToken.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Enter the verification code from your email"))
            }

            val bodyJson = JSONObject().apply {
                put("type", "signup")
                put("email", cleanEmail)
                put("token", cleanToken)
            }.toString()

            val request = Request.Builder()
                .url("$baseUrl/auth/v1/verify")
                .applySupabaseHeaders(apiKey = key)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException(parseErrorMessage(respBody, response.code))
                    )
                }

                val json = JSONObject(respBody)
                val accessToken = json.optString("access_token").trim()
                val refreshToken = json.optString("refresh_token").trim()
                val userObj = json.optJSONObject("user")
                val userId = userObj?.optString("id").orEmpty().trim()
                val userEmail = userObj?.optString("email", cleanEmail).orEmpty().trim().ifEmpty { cleanEmail }
                val expiresAt = json.optLong(
                    "expires_at",
                    (System.currentTimeMillis() / 1000L) + json.optLong("expires_in", 3600L)
                )

                if (accessToken.isEmpty() || userId.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("Verification succeeded. Please Sign In now."))
                }

                val profile = extractUserProfile(userObj)
                Result.success(
                    SupabaseSession(
                        accessToken = accessToken,
                        refreshToken = refreshToken,
                        userId = userId,
                        email = userEmail,
                        username = profile.username,
                        emailConfirmed = true,
                        expiresAtEpochSec = expiresAt,
                        avatarUrl = profile.avatarUrl,
                        avatarPosX = profile.avatarPosX,
                        avatarPosY = profile.avatarPosY,
                        avatarZoom = profile.avatarZoom
                    )
                )
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Resend the signup confirmation email.
     */
    suspend fun resendConfirmationEmail(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        email: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val cleanEmail = email.trim()
            if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid email address first"))
            }

            val bodyJson = JSONObject().apply {
                put("type", "signup")
                put("email", cleanEmail)
            }.toString()

            val request = Request.Builder()
                .url("$baseUrl/auth/v1/resend")
                .applySupabaseHeaders(apiKey = key)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException(parseErrorMessage(respBody, response.code))
                    )
                }
                Result.success("Confirmation email resent to $cleanEmail. Please check your Inbox and Spam folder.")
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Refresh an expired or expiring Supabase session using the stored refresh_token.
     */
    suspend fun refreshSession(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        refreshToken: String
    ): Result<SupabaseSession> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            if (refreshToken.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Missing refresh token"))
            }

            val bodyJson = JSONObject().apply {
                put("refresh_token", refreshToken.trim())
            }.toString()

            val request = Request.Builder()
                .url("$baseUrl/auth/v1/token?grant_type=refresh_token")
                .applySupabaseHeaders(apiKey = key)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException(parseErrorMessage(respBody, response.code))
                    )
                }
                val json = JSONObject(respBody)
                val newAccess = json.optString("access_token").trim()
                val newRefresh = json.optString("refresh_token", refreshToken).trim()
                val userObj = json.optJSONObject("user")
                val userId = userObj?.optString("id").orEmpty().trim()
                val userEmail = userObj?.optString("email").orEmpty().trim()
                val expiresAt = json.optLong(
                    "expires_at",
                    (System.currentTimeMillis() / 1000L) + json.optLong("expires_in", 3600L)
                )
                if (newAccess.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("Empty access token on refresh"))
                }
                val profile = extractUserProfile(userObj)
                Result.success(
                    SupabaseSession(
                        accessToken = newAccess,
                        refreshToken = newRefresh,
                        userId = userId,
                        email = userEmail,
                        username = profile.username,
                        emailConfirmed = true,
                        expiresAtEpochSec = expiresAt,
                        avatarUrl = profile.avatarUrl,
                        avatarPosX = profile.avatarPosX,
                        avatarPosY = profile.avatarPosY,
                        avatarZoom = profile.avatarZoom
                    )
                )
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun signOut(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        accessToken: String
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val request = Request.Builder()
                .url("$baseUrl/auth/v1/logout")
                .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
            NetworkClient.okHttpClient.newCall(request).execute().close()
        }
    }

    /**
     * Fetches the authenticated user's profile avatar URL & framing from `user_metadata`.
     */
    suspend fun fetchUserProfile(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        accessToken: String
    ): Result<SupabaseUserProfile> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val req = Request.Builder()
                .url("$baseUrl/auth/v1/user")
                .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                .get()
                .build()
            var profile = NetworkClient.okHttpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException(parseErrorMessage(body, resp.code)))
                }
                val json = if (body.isNotBlank()) JSONObject(body) else JSONObject()
                val userId = json.optString("id").trim()
                extractUserProfile(json) to userId
            }

            if (profile.first.username.isBlank() && profile.second.isNotBlank()) {
                val encodedUid = URLEncoder.encode(profile.second, "UTF-8")
                val tableReq = Request.Builder()
                    .url("$baseUrl/rest/v1/profiles?id=eq.$encodedUid&select=username&limit=1")
                    .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                    .get()
                    .build()
                runCatching {
                    NetworkClient.okHttpClient.newCall(tableReq).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (resp.isSuccessful && body.trim().startsWith("[")) {
                            val arr = JSONArray(body)
                            if (arr.length() > 0) {
                                val dbUsername = arr.getJSONObject(0).optString("username").trim()
                                if (dbUsername.isNotEmpty()) {
                                    profile = profile.first.copy(username = dbUsername) to profile.second
                                }
                            }
                        }
                    }
                }
            }

            Result.success(profile.first)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Saves or clears `user_metadata.avatar_url` and crop framing (`avatar_pos_x`, `avatar_pos_y`, `avatar_zoom`)
     * using an external HTTP/HTTPS URL only. Full image file uploads and base64/data URIs are rejected.
     */
    suspend fun updateUserProfileAvatar(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        accessToken: String,
        avatarUrl: String,
        posX: Float = 50f,
        posY: Float = 50f,
        zoom: Float = 1.0f
    ): Result<SupabaseUserProfile> = withContext(Dispatchers.IO) {
        try {
            val trimmed = avatarUrl.trim()
            val validatedUrl = if (trimmed.isEmpty()) {
                ""
            } else {
                sanitizeAvatarUrl(trimmed)
                    ?: return@withContext Result.failure(
                        IllegalArgumentException("Enter a valid HTTP/HTTPS image URL (file uploads are not supported)")
                    )
            }
            val safeX = if (validatedUrl.isEmpty()) 50f else posX.coerceIn(0f, 100f)
            val safeY = if (validatedUrl.isEmpty()) 50f else posY.coerceIn(0f, 100f)
            val safeZoom = if (validatedUrl.isEmpty()) 1.0f else zoom.coerceIn(1.0f, 3.0f)

            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val bodyJson = JSONObject().apply {
                put(
                    "data",
                    JSONObject().apply {
                        put("avatar_url", validatedUrl)
                        put("avatar_pos_x", safeX.toDouble())
                        put("avatar_pos_y", safeY.toDouble())
                        put("avatar_zoom", safeZoom.toDouble())
                    }
                )
            }.toString()

            val req = Request.Builder()
                .url("$baseUrl/auth/v1/user")
                .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                .put(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            NetworkClient.okHttpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException(parseErrorMessage(body, resp.code)))
                }
                val parsed = runCatching { extractUserProfile(JSONObject(body)) }.getOrNull()
                Result.success(
                    parsed ?: SupabaseUserProfile(
                        avatarUrl = validatedUrl,
                        avatarPosX = safeX,
                        avatarPosY = safeY,
                        avatarZoom = safeZoom
                    )
                )
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Re-authenticates the account password with Supabase first, then deletes all uploaded vault
     * backup data from both `public.user_vault_sync` and `user_metadata`.
     */
    suspend fun verifyPasswordForSession(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        email: String,
        password: String
    ): Result<SupabaseSession> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Account email is missing"))
        }
        if (password.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Please enter your account password"))
        }
        val signInRes = signInWithEmail(
            projectUrl = projectUrl,
            apiKey = apiKey,
            email = cleanEmail,
            password = password
        )
        if (signInRes.isFailure) {
            val rawMsg = signInRes.exceptionOrNull()?.message.orEmpty()
            val friendlyMsg = if (rawMsg.contains("Invalid login credentials", ignoreCase = true)) {
                "Incorrect account password. Please try again."
            } else {
                rawMsg.ifBlank { "Password verification failed" }
            }
            return@withContext Result.failure(IllegalArgumentException(friendlyMsg))
        }
        when (val authRes = signInRes.getOrThrow()) {
            is SupabaseAuthResult.Authenticated -> Result.success(authRes.session)
            is SupabaseAuthResult.ConfirmationRequired ->
                Result.failure(IllegalStateException(authRes.message))
        }
    }

    suspend fun deleteAllCloudVaultData(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        accessToken: String,
        userId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val encodedUid = URLEncoder.encode(userId.trim(), "UTF-8")

            // 1. Delete row from `public.user_vault_sync` if the table exists
            val deleteReq = Request.Builder()
                .url("$baseUrl/rest/v1/user_vault_sync?user_id=eq.$encodedUid")
                .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                .delete()
                .build()

            NetworkClient.okHttpClient.newCall(deleteReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful && resp.code != 404) {
                    // 42P01 / PGRST205 means table wasn't created; only user_metadata fallback is in use
                    val isMissingTable = body.contains("42P01") || body.contains("PGRST205") ||
                        body.contains("Could not find the table", ignoreCase = true)
                    if (!isMissingTable) {
                        return@withContext Result.failure(
                            IllegalStateException(parseErrorMessage(body, resp.code))
                        )
                    }
                }
            }

            // 2. Clear vault_v3_* fields inside `/auth/v1/user` user_metadata
            val clearMetaBody = JSONObject().apply {
                put(
                    "data",
                    JSONObject().apply {
                        put("vault_v3_payload", "")
                        put("vault_v3_hash", "")
                        put("vault_v3_compressed_bytes", 0)
                        put("vault_v3_raw_bytes", 0)
                        put("vault_v3_items_count", 0)
                        put("vault_v3_updated_at", 0)
                        put("vault_v3_snapshots", "")
                    }
                )
            }.toString()

            val clearMetaReq = Request.Builder()
                .url("$baseUrl/auth/v1/user")
                .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                .put(clearMetaBody.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            NetworkClient.okHttpClient.newCall(clearMetaReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException(parseErrorMessage(body, resp.code))
                    )
                }
            }

            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Permanently deletes the authenticated user's own account via `public.delete_own_account()`.
     */
    suspend fun deleteOwnAccount(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        accessToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/rpc/delete_own_account")
                .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()

            NetworkClient.okHttpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val isMissingRpc = body.contains("PGRST202") ||
                        body.contains("42883") ||
                        body.contains("Could not find the function", ignoreCase = true)
                    val msg = if (isMissingRpc) {
                        "Account deletion function (delete_own_account) was not found in Supabase SQL."
                    } else {
                        parseErrorMessage(body, resp.code)
                    }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Fetches lightweight metadata (~120 bytes of Egress) about the user's uploaded cloud backup:
     * `payload_hash`, `compressed_bytes`, `raw_bytes`, `items_count`, `updated_at`.
     */
    suspend fun fetchCloudVaultMeta(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        accessToken: String,
        userId: String
    ): Result<SupabaseCloudVaultMeta?> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val encodedUid = URLEncoder.encode(userId.trim(), "UTF-8")

            // 1. Check dedicated table `public.user_vault_sync` first
            val tableUrl =
                "$baseUrl/rest/v1/user_vault_sync?user_id=eq.$encodedUid&select=payload_hash,compressed_bytes,raw_bytes,items_count,updated_at&limit=1"
            val tableReq = Request.Builder()
                .url(tableUrl)
                .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                .get()
                .build()

            NetworkClient.okHttpClient.newCall(tableReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401) {
                    return@withContext Result.failure(IllegalStateException(parseErrorMessage(body, resp.code)))
                }
                if (resp.isSuccessful && body.trim().startsWith("[")) {
                    val arr = JSONArray(body)
                    if (arr.length() > 0) {
                        val row = arr.getJSONObject(0)
                        return@withContext Result.success(
                            SupabaseCloudVaultMeta(
                                payloadHash = row.optString("payload_hash"),
                                compressedBytes = row.optInt("compressed_bytes", 0),
                                rawBytes = row.optInt("raw_bytes", 0),
                                itemsCount = row.optInt("items_count", 0),
                                updatedAtEpochMs = parseIsoTimestamp(row.optString("updated_at")),
                                storageBackend = "table"
                            )
                        )
                    }
                }
            }

            // 2. Check fallback in `/auth/v1/user` user_metadata
            val userReq = Request.Builder()
                .url("$baseUrl/auth/v1/user")
                .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                .get()
                .build()

            NetworkClient.okHttpClient.newCall(userReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException(parseErrorMessage(body, resp.code)))
                }
                if (body.isNotBlank()) {
                    val json = JSONObject(body)
                    val meta = json.optJSONObject("user_metadata")
                    val compBytes = meta?.optInt("vault_v3_compressed_bytes", 0) ?: 0
                    val payloadStr = meta?.optString("vault_v3_payload").orEmpty().trim()
                    if (meta != null && compBytes > 0 && payloadStr.isNotEmpty()) {
                        return@withContext Result.success(
                            SupabaseCloudVaultMeta(
                                payloadHash = meta.optString("vault_v3_hash"),
                                compressedBytes = compBytes,
                                rawBytes = meta.optInt("vault_v3_raw_bytes", 0),
                                itemsCount = meta.optInt("vault_v3_items_count", 0),
                                updatedAtEpochMs = meta.optLong("vault_v3_updated_at", 0L),
                                storageBackend = "user_metadata"
                            )
                        )
                    }
                }
            }

            Result.success(null)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    private const val MAX_CLOUD_SNAPSHOTS = 3
    private const val MAX_CLOUD_SNAPSHOTS_JSON_BYTES = 75_000

    private fun parseRemoteSnapshotsFromUserMeta(meta: JSONObject?): List<SupabaseRemoteSnapshot> {
        val rawStr = meta?.optString("vault_v3_snapshots").orEmpty().trim()
        if (rawStr.isEmpty() || !rawStr.startsWith("[")) return emptyList()
        return runCatching {
            val arr = JSONArray(rawStr)
            val result = ArrayList<SupabaseRemoteSnapshot>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val payload = obj.optString("p").trim()
                if (payload.isEmpty()) continue
                result.add(
                    SupabaseRemoteSnapshot(
                        id = obj.optString("id").ifBlank { "cloud_${obj.optLong("ts", 0L)}_$i" },
                        createdAtMs = obj.optLong("ts", 0L),
                        payloadHash = obj.optString("h"),
                        compressedBytes = obj.optInt("cb", payload.toByteArray(Charsets.UTF_8).size),
                        itemsCount = obj.optInt("ic", 0),
                        linksCount = obj.optInt("lc", 0),
                        actorsCount = obj.optInt("ac", 0),
                        studiosCount = obj.optInt("sc", 0),
                        savedScenesCount = obj.optInt("ssc", 0),
                        historyCount = obj.optInt("hc", 0),
                        payload = payload
                    )
                )
            }
            result.sortedByDescending { it.createdAtMs }
        }.getOrDefault(emptyList())
    }

    private fun serializeRemoteSnapshotsForMeta(snapshots: List<SupabaseRemoteSnapshot>): String {
        val sorted = snapshots
            .filter { it.payload.isNotBlank() }
            .distinctBy { it.payloadHash.ifBlank { it.id } }
            .sortedByDescending { it.createdAtMs }
            .take(MAX_CLOUD_SNAPSHOTS)

        val kept = mutableListOf<SupabaseRemoteSnapshot>()
        for (snap in sorted) {
            val candidate = kept + snap
            val arr = JSONArray()
            for (item in candidate) {
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("ts", item.createdAtMs)
                        put("h", item.payloadHash)
                        put("cb", item.compressedBytes)
                        put("ic", item.itemsCount)
                        if (item.linksCount > 0) put("lc", item.linksCount)
                        if (item.actorsCount > 0) put("ac", item.actorsCount)
                        if (item.studiosCount > 0) put("sc", item.studiosCount)
                        if (item.savedScenesCount > 0) put("ssc", item.savedScenesCount)
                        if (item.historyCount > 0) put("hc", item.historyCount)
                        put("p", item.payload)
                    }
                )
            }
            val serialized = arr.toString()
            if (serialized.toByteArray(Charsets.UTF_8).size <= MAX_CLOUD_SNAPSHOTS_JSON_BYTES) {
                kept.add(snap)
            } else {
                break
            }
        }
        val finalArr = JSONArray()
        for (item in kept) {
            finalArr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("ts", item.createdAtMs)
                    put("h", item.payloadHash)
                    put("cb", item.compressedBytes)
                    put("ic", item.itemsCount)
                    if (item.linksCount > 0) put("lc", item.linksCount)
                    if (item.actorsCount > 0) put("ac", item.actorsCount)
                    if (item.studiosCount > 0) put("sc", item.studiosCount)
                    if (item.savedScenesCount > 0) put("ssc", item.savedScenesCount)
                    if (item.historyCount > 0) put("hc", item.historyCount)
                    put("p", item.payload)
                }
            )
        }
        return finalArr.toString()
    }

    suspend fun fetchCloudSnapshots(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        accessToken: String
    ): Result<List<SupabaseRemoteSnapshot>> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val userReq = Request.Builder()
                .url("$baseUrl/auth/v1/user")
                .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                .get()
                .build()
            NetworkClient.okHttpClient.newCall(userReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException(parseErrorMessage(body, resp.code)))
                }
                val json = JSONObject(body)
                val meta = json.optJSONObject("user_metadata")
                Result.success(parseRemoteSnapshotsFromUserMeta(meta))
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Uploads the ultra-compact GZIP backup to Supabase.
     * - Checks `payload_hash` first so identical data is not re-uploaded unless `forceUpload = true`.
     * - Automatically captures the previous cloud backup into a rolling snapshot ring buffer (`vault_v3_snapshots`)
     *   before overwriting when `savePreviousSnapshot = true`.
     * - Stores in `public.user_vault_sync` table if created, and automatically falls back to `/auth/v1/user`
     *   `user_metadata` if the SQL table hasn't been created yet!
     */
    suspend fun uploadVaultBackup(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        accessToken: String,
        userId: String,
        encoded: BackupEncodingResult,
        forceUpload: Boolean = false,
        savePreviousSnapshot: Boolean = true
    ): Result<SupabaseUploadOutcome> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val nowMs = System.currentTimeMillis()

            val existingMeta = fetchCloudVaultMeta(baseUrl, key, accessToken, userId).getOrNull()

            // Delta Hash Check: Avoid redundant upload if remote hash already matches
            if (!forceUpload &&
                existingMeta != null &&
                existingMeta.payloadHash.isNotBlank() &&
                existingMeta.payloadHash == encoded.payloadHash &&
                existingMeta.compressedBytes > 0
            ) {
                return@withContext Result.success(
                    SupabaseUploadOutcome(
                        payloadHash = existingMeta.payloadHash,
                        compressedBytes = existingMeta.compressedBytes,
                        rawBytes = existingMeta.rawBytes.takeIf { it > 0 } ?: encoded.legacyEstimatedBytes,
                        itemsCount = existingMeta.itemsCount.takeIf { it > 0 } ?: encoded.totalItemsCount,
                        savingsPercent = encoded.savingsPercent,
                        updatedAtEpochMs = existingMeta.updatedAtEpochMs.takeIf { it > 0L } ?: nowMs,
                        skippedUnchanged = true,
                        storageBackend = existingMeta.storageBackend
                    )
                )
            }

            // Capture previous cloud payload into rolling snapshot history before overwriting
            var previousRemotePayload: String? = null
            var previousRemoteHash = ""
            var previousRemoteItemsCount = 0
            var previousRemoteUpdatedAtMs = 0L
            var updatedCloudSnapshotsJson: String? = null
            var cloudSnapshotsCount = 0

            if (savePreviousSnapshot &&
                existingMeta != null &&
                existingMeta.compressedBytes > 0 &&
                existingMeta.payloadHash != encoded.payloadHash
            ) {
                val prevDownload = downloadVaultBackup(
                    projectUrl = baseUrl,
                    apiKey = key,
                    accessToken = accessToken,
                    userId = userId
                ).getOrNull()
                if (prevDownload != null && prevDownload.payload.isNotBlank()) {
                    previousRemotePayload = prevDownload.payload
                    previousRemoteHash = prevDownload.payloadHash.ifBlank { existingMeta.payloadHash }
                    previousRemoteItemsCount = prevDownload.itemsCount.takeIf { it > 0 } ?: existingMeta.itemsCount
                    previousRemoteUpdatedAtMs = prevDownload.updatedAtEpochMs.takeIf { it > 0L }
                        ?: existingMeta.updatedAtEpochMs.takeIf { it > 0L }
                        ?: (nowMs - 1000L)

                    val decodedPrev = com.example.util.CloudBackupCodec.decode(prevDownload.payload).getOrNull()
                    val newSnapshotEntry = SupabaseRemoteSnapshot(
                        id = "snap_${previousRemoteUpdatedAtMs}_${previousRemoteHash.take(8)}",
                        createdAtMs = previousRemoteUpdatedAtMs,
                        payloadHash = previousRemoteHash,
                        compressedBytes = prevDownload.compressedBytes,
                        itemsCount = previousRemoteItemsCount.takeIf { it > 0 } ?: (decodedPrev?.totalItemCount ?: 0),
                        linksCount = decodedPrev?.links?.size ?: 0,
                        actorsCount = decodedPrev?.actors?.size ?: 0,
                        studiosCount = decodedPrev?.studios?.size ?: 0,
                        savedScenesCount = decodedPrev?.savedCatalogScenes?.size ?: 0,
                        historyCount = decodedPrev?.historyScenes?.size ?: 0,
                        payload = prevDownload.payload
                    )
                    val mergedCloudSnaps = (listOf(newSnapshotEntry) + prevDownload.remoteSnapshots)
                        .distinctBy { it.payloadHash.ifBlank { it.id } }
                    updatedCloudSnapshotsJson = serializeRemoteSnapshotsForMeta(mergedCloudSnaps)
                    cloudSnapshotsCount = runCatching { JSONArray(updatedCloudSnapshotsJson).length() }.getOrDefault(0)
                }
            }

            val isoNow = formatIsoTimestamp(nowMs)
            val rowJson = JSONObject().apply {
                put("user_id", userId.trim())
                put("payload", encoded.payload)
                put("payload_hash", encoded.payloadHash)
                put("compressed_bytes", encoded.compressedBytes)
                put("raw_bytes", encoded.legacyEstimatedBytes)
                put("items_count", encoded.totalItemsCount)
                put("updated_at", isoNow)
            }.toString()

            val upsertReq = Request.Builder()
                .url("$baseUrl/rest/v1/user_vault_sync?on_conflict=user_id")
                .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                .header("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(rowJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            var storedInTable = false
            var tableErrMessage = ""

            NetworkClient.okHttpClient.newCall(upsertReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    storedInTable = true
                } else {
                    tableErrMessage = parseErrorMessage(resp.body?.string().orEmpty(), resp.code)
                }
            }

            if (storedInTable) {
                // Best-effort save rolling snapshot history in user_metadata without blocking main upload
                if (!updatedCloudSnapshotsJson.isNullOrBlank()) {
                    runCatching {
                        val snapBody = JSONObject().apply {
                            put(
                                "data",
                                JSONObject().apply {
                                    put("vault_v3_snapshots", updatedCloudSnapshotsJson)
                                }
                            )
                        }.toString()
                        val snapReq = Request.Builder()
                            .url("$baseUrl/auth/v1/user")
                            .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                            .put(snapBody.toRequestBody(JSON_MEDIA_TYPE))
                            .build()
                        NetworkClient.okHttpClient.newCall(snapReq).execute().close()
                    }
                }
                return@withContext Result.success(
                    SupabaseUploadOutcome(
                        payloadHash = encoded.payloadHash,
                        compressedBytes = encoded.compressedBytes,
                        rawBytes = encoded.legacyEstimatedBytes,
                        itemsCount = encoded.totalItemsCount,
                        savingsPercent = encoded.savingsPercent,
                        updatedAtEpochMs = nowMs,
                        skippedUnchanged = false,
                        storageBackend = "table",
                        previousRemotePayload = previousRemotePayload,
                        previousRemoteHash = previousRemoteHash,
                        previousRemoteItemsCount = previousRemoteItemsCount,
                        previousRemoteUpdatedAtMs = previousRemoteUpdatedAtMs,
                        cloudSnapshotsCount = cloudSnapshotsCount
                    )
                )
            }

            // Fallback: Save inside authenticated user's `user_metadata` so sync works even before running SQL setup
            val metadataBody = JSONObject().apply {
                put(
                    "data",
                    JSONObject().apply {
                        put("vault_v3_payload", encoded.payload)
                        put("vault_v3_hash", encoded.payloadHash)
                        put("vault_v3_compressed_bytes", encoded.compressedBytes)
                        put("vault_v3_raw_bytes", encoded.legacyEstimatedBytes)
                        put("vault_v3_items_count", encoded.totalItemsCount)
                        put("vault_v3_updated_at", nowMs)
                        if (!updatedCloudSnapshotsJson.isNullOrBlank()) {
                            put("vault_v3_snapshots", updatedCloudSnapshotsJson)
                        }
                    }
                )
            }.toString()

            val metaReq = Request.Builder()
                .url("$baseUrl/auth/v1/user")
                .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                .put(metadataBody.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            NetworkClient.okHttpClient.newCall(metaReq).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val combinedErr = if (tableErrMessage.isNotBlank()) {
                        "$tableErrMessage / ${parseErrorMessage(respBody, resp.code)}"
                    } else {
                        parseErrorMessage(respBody, resp.code)
                    }
                    return@withContext Result.failure(IllegalStateException(combinedErr))
                }
            }

            Result.success(
                SupabaseUploadOutcome(
                    payloadHash = encoded.payloadHash,
                    compressedBytes = encoded.compressedBytes,
                    rawBytes = encoded.legacyEstimatedBytes,
                    itemsCount = encoded.totalItemsCount,
                    savingsPercent = encoded.savingsPercent,
                    updatedAtEpochMs = nowMs,
                    skippedUnchanged = false,
                    storageBackend = "user_metadata",
                    previousRemotePayload = previousRemotePayload,
                    previousRemoteHash = previousRemoteHash,
                    previousRemoteItemsCount = previousRemoteItemsCount,
                    previousRemoteUpdatedAtMs = previousRemoteUpdatedAtMs,
                    cloudSnapshotsCount = cloudSnapshotsCount
                )
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Downloads the compressed vault backup from `public.user_vault_sync` (or `user_metadata` fallback),
     * together with any rolling cloud snapshots stored in `vault_v3_snapshots`.
     */
    suspend fun downloadVaultBackup(
        projectUrl: String = DEFAULT_PROJECT_URL,
        apiKey: String = DEFAULT_PUBLISHABLE_KEY,
        accessToken: String,
        userId: String
    ): Result<SupabaseDownloadOutcome> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(projectUrl)
            val key = normalizeApiKey(apiKey)
            val encodedUid = URLEncoder.encode(userId.trim(), "UTF-8")

            // 1. Fetch user_metadata (provides rolling cloud snapshots + user_metadata backup fallback)
            var metaPayload = ""
            var metaHash = ""
            var metaCompBytes = 0
            var metaRawBytes = 0
            var metaItemsCount = 0
            var metaUpdatedAt = 0L
            var remoteSnapshots: List<SupabaseRemoteSnapshot> = emptyList()

            val userReq = Request.Builder()
                .url("$baseUrl/auth/v1/user")
                .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                .get()
                .build()

            NetworkClient.okHttpClient.newCall(userReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401) {
                    return@withContext Result.failure(IllegalStateException(parseErrorMessage(body, resp.code)))
                }
                if (resp.isSuccessful && body.isNotBlank()) {
                    val json = JSONObject(body)
                    val meta = json.optJSONObject("user_metadata")
                    remoteSnapshots = parseRemoteSnapshotsFromUserMeta(meta)
                    metaPayload = meta?.optString("vault_v3_payload").orEmpty().trim()
                    metaHash = meta?.optString("vault_v3_hash").orEmpty()
                    metaCompBytes = meta?.optInt("vault_v3_compressed_bytes", metaPayload.toByteArray(Charsets.UTF_8).size) ?: 0
                    metaRawBytes = meta?.optInt("vault_v3_raw_bytes", metaCompBytes) ?: metaCompBytes
                    metaItemsCount = meta?.optInt("vault_v3_items_count", 0) ?: 0
                    metaUpdatedAt = meta?.optLong("vault_v3_updated_at", 0L) ?: 0L
                }
            }

            // 2. Try `public.user_vault_sync` table first
            val tableUrl =
                "$baseUrl/rest/v1/user_vault_sync?user_id=eq.$encodedUid&select=payload,payload_hash,compressed_bytes,raw_bytes,items_count,updated_at&limit=1"
            val tableReq = Request.Builder()
                .url(tableUrl)
                .applySupabaseHeaders(apiKey = key, accessToken = accessToken)
                .get()
                .build()

            NetworkClient.okHttpClient.newCall(tableReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401) {
                    return@withContext Result.failure(IllegalStateException(parseErrorMessage(body, resp.code)))
                }
                if (resp.isSuccessful && body.trim().startsWith("[")) {
                    val arr = JSONArray(body)
                    if (arr.length() > 0) {
                        val row = arr.getJSONObject(0)
                        val payload = row.optString("payload").trim()
                        if (payload.isNotEmpty()) {
                            val compBytes = row.optInt("compressed_bytes", payload.toByteArray(Charsets.UTF_8).size)
                            return@withContext Result.success(
                                SupabaseDownloadOutcome(
                                    payload = payload,
                                    payloadHash = row.optString("payload_hash"),
                                    compressedBytes = compBytes,
                                    rawBytes = row.optInt("raw_bytes", compBytes),
                                    itemsCount = row.optInt("items_count", 0),
                                    storageBackend = "table",
                                    updatedAtEpochMs = parseIsoTimestamp(row.optString("updated_at")),
                                    remoteSnapshots = remoteSnapshots
                                )
                            )
                        }
                    }
                }
            }

            // 3. Fallback to `user_metadata` payload
            if (metaPayload.isNotEmpty()) {
                return@withContext Result.success(
                    SupabaseDownloadOutcome(
                        payload = metaPayload,
                        payloadHash = metaHash,
                        compressedBytes = metaCompBytes,
                        rawBytes = metaRawBytes,
                        itemsCount = metaItemsCount,
                        storageBackend = "user_metadata",
                        updatedAtEpochMs = metaUpdatedAt,
                        remoteSnapshots = remoteSnapshots
                    )
                )
            }

            Result.failure(IllegalStateException("No cloud backup found for this account yet. Tap 'Upload' first."))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    private fun formatIsoTimestamp(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date(epochMs))
    }

    private fun parseIsoTimestamp(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        return runCatching {
            val withoutFraction = iso.trim().replace(Regex("""\.\d+"""), "")
            val normalized = when {
                withoutFraction.endsWith("Z", ignoreCase = true) ->
                    withoutFraction.dropLast(1) + "+0000"
                Regex("""[+-]\d{2}:\d{2}$""").containsMatchIn(withoutFraction) ->
                    withoutFraction.dropLast(3) + withoutFraction.takeLast(2)
                else -> withoutFraction
            }
            val pattern = if (Regex("""[+-]\d{4}$""").containsMatchIn(normalized)) {
                "yyyy-MM-dd'T'HH:mm:ssZ"
            } else {
                "yyyy-MM-dd'T'HH:mm:ss"
            }
            val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            sdf.parse(normalized)?.time ?: 0L
        }.getOrDefault(0L)
    }
}
