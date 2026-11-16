package com.example.network

import android.util.Log
import com.example.network.debrid.DebridManager
import com.example.network.debrid.DebridOrder
import com.example.network.debrid.DebridResult
import com.example.network.torrent.MagnetParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.regex.Pattern

import java.util.concurrent.ConcurrentHashMap

data class StreamQuality(
    val quality: String, // "4K", "1080p60", "1080p", "720p", "Auto", "Source"
    val url: String,
    val format: String = "MP4", // "MP4", "HLS", "DASH", "MKV", "WEBM"
    val isDefault: Boolean = false,
    val headers: Map<String, String> = emptyMap()
)

data class SubtitleTrack(
    val language: String,
    val label: String,
    val url: String
)

data class ResolvedVideo(
    val title: String,
    val qualities: List<StreamQuality>,
    val subtitles: List<SubtitleTrack> = emptyList(),
    val coverUrl: String? = null,
    val headers: Map<String, String> = emptyMap()
)

data class PornhubSceneMetadata(
    val title: String?,
    val coverUrl: String?,
    val uploadDateMillis: Long?,
    val firstPerformerName: String?,
    val firstPerformerAvatarUrl: String?,
    val studioName: String = "PornHub",
    val performers: List<Pair<String, String?>> = emptyList(),
    val performerChips: List<PornhubPerformerChip> = emptyList(),
    val previewVideoUrl: String? = null
)

object VideoResolvers {
    private const val TAG = "VideoResolvers"

    private const val DEFAULT_BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

    private val pornhubHtmlCache = ConcurrentHashMap<String, String>()
    private val pornhubResolvedStreamsCache = ConcurrentHashMap<String, ResolvedVideo>()
    private val pornhubMetaCache = ConcurrentHashMap<String, PornhubSceneMetadata>()

    fun isPornhubUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim().lowercase()
        return trimmed.contains("pornhub.com") ||
                trimmed.contains("pornhubpremium.com") ||
                trimmed.matches(Regex(".*[?&]viewkey=[a-zA-Z0-9]+.*"))
    }

    /**
     * Extracts rich scene metadata from a PornHub video URL:
     * - Title
     * - Upload / Release Date (in epoch millis, including relative dates)
     * - All Performers (Name + Profile URL + optional Avatar URL)
     * - Studio ("PornHub")
     * - High-res Cover Image URL
     */
    suspend fun extractPornhubMetadata(rawUrl: String): PornhubSceneMetadata? = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        if (!isPornhubUrl(url)) return@withContext null

        val vkey = PornhubScraper.extractViewKey(url)?.lowercase()
        if (vkey != null) {
            val cached = pornhubMetaCache[vkey]
            if (cached != null) return@withContext cached
        }

        try {
            val cachedHtml = if (vkey != null) pornhubHtmlCache[vkey] else null
            val html = if (!cachedHtml.isNullOrBlank()) {
                cachedHtml
            } else {
                val pageReq = Request.Builder()
                    .url(url)
                    .header("User-Agent", DEFAULT_BROWSER_UA)
                    .header("Referer", "https://www.pornhub.com/")
                    .header("Cookie", "accessAgeDisclaimerPH=1; accessPH=1; platform=pc")
                    .build()

                val pageRes = NetworkClient.apiClient.newCall(pageReq).await()
                val fetched = pageRes.body?.string().orEmpty()
                pageRes.close()
                if (vkey != null && fetched.isNotBlank()) {
                    pornhubHtmlCache[vkey] = fetched
                }
                fetched
            }

            if (html.isBlank()) return@withContext null

            val doc = org.jsoup.Jsoup.parse(html, url)

            var extractedTitle: String? = null
            var extractedCover: String? = null
            var extractedDateStr: String? = null
            var extractedPreviewUrl: String? = null
            val allPerformers = mutableListOf<Pair<String, String?>>()
            val allPerformerChips = mutableListOf<PornhubPerformerChip>()
            val seenPerformerNames = HashSet<String>()

            val blockedPerformerWords = setOf(
                "pornstars", "models", "suggest", "add a pornstar", "verified", "channels", "categories"
            )

            fun addPerformerCandidate(nameRaw: String?, avatarRaw: String?, hrefRaw: String? = null) {
                val cleanName = nameRaw
                    ?.replace(Regex("""\s+\d+(\.\d+)?[KMB]?\s*$""", RegexOption.IGNORE_CASE), "")
                    ?.trim()
                    ?: return
                if (cleanName.length < 2 || cleanName.lowercase() in blockedPerformerWords) return
                val cleanAvatar = avatarRaw?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("data:") && !it.contains("blank.gif") }
                val cleanHref = hrefRaw?.trim()?.takeIf { it.isNotBlank() }?.let {
                    if (it.startsWith("http", ignoreCase = true)) it else "https://www.pornhub.com$it"
                } ?: PornhubScraper.buildSlugProfileUrl(cleanName, "/pornstar/")

                if (seenPerformerNames.add(cleanName.lowercase())) {
                    allPerformers.add(cleanName to cleanAvatar)
                    allPerformerChips.add(
                        PornhubPerformerChip(
                            name = cleanName,
                            profileUrl = cleanHref,
                            avatarUrl = cleanAvatar
                        )
                    )
                }
            }

            // 1. Parse JSON-LD (application/ld+json) if available
            val ldJsonElements = doc.select("script[type=application/ld+json]")
            for (scriptEl in ldJsonElements) {
                val rawJson = scriptEl.data().trim()
                if (rawJson.isEmpty()) continue
                try {
                    val jsonObj = if (rawJson.startsWith("[")) {
                        val arr = JSONArray(rawJson)
                        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                            .firstOrNull { it.optString("@type").contains("VideoObject", ignoreCase = true) }
                            ?: arr.optJSONObject(0)
                    } else {
                        JSONObject(rawJson)
                    }
                    if (jsonObj != null) {
                        if (extractedTitle.isNullOrBlank()) {
                            extractedTitle = jsonObj.optString("name").takeIf { it.isNotBlank() }
                        }
                        if (extractedCover.isNullOrBlank()) {
                            val thumbAny = jsonObj.opt("thumbnailUrl")
                            extractedCover = when (thumbAny) {
                                is String -> thumbAny.takeIf { it.isNotBlank() }
                                is JSONArray -> (0 until thumbAny.length())
                                    .mapNotNull { thumbAny.optString(it).takeIf { s -> s.isNotBlank() } }
                                    .firstOrNull()
                                else -> null
                            }
                        }
                        if (extractedDateStr.isNullOrBlank()) {
                            extractedDateStr = jsonObj.optString("uploadDate").takeIf { it.isNotBlank() }
                                ?: jsonObj.optString("datePublished").takeIf { it.isNotBlank() }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to parse Pornhub JSON-LD: ${e.message}")
                }
            }

            // 2. Parse flashvars_<id> JSON
            val flashvarsMatcher = Pattern.compile("var\\s+flashvars_\\d+\\s*=\\s*(\\{.*?\\});", Pattern.DOTALL).matcher(html)
            if (flashvarsMatcher.find()) {
                val jsonStr = flashvarsMatcher.group(1)
                if (!jsonStr.isNullOrBlank()) {
                    try {
                        val flashvarsJson = JSONObject(jsonStr)
                        if (extractedTitle.isNullOrBlank()) {
                            val vTitle = flashvarsJson.optString("video_title")
                            if (vTitle.isNotBlank()) {
                                extractedTitle = vTitle.replace("+", " ").trim()
                            }
                        }
                        if (extractedCover.isNullOrBlank()) {
                            extractedCover = flashvarsJson.optString("image_url")
                                .replace("\\/", "/")
                                .takeIf { it.isNotBlank() }
                        }
                        if (extractedPreviewUrl.isNullOrBlank()) {
                            val pUrl = flashvarsJson.optString("preview_url")
                                .ifBlank { flashvarsJson.optString("trailer_url") }
                                .ifBlank { flashvarsJson.optString("webm_preview_url") }
                                .replace("\\/", "/")
                                .trim()
                            if (pUrl.startsWith("http", ignoreCase = true)) {
                                extractedPreviewUrl = pUrl
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to parse Pornhub flashvars in metadata extractor: ${e.message}")
                    }
                }
            }

            // 3. DOM & Meta Tag Fallbacks for Title & Cover & Date
            if (extractedTitle.isNullOrBlank()) {
                extractedTitle = doc.selectFirst("h1.title span.inlineFree, h1.title")?.text()?.trim()
                    ?: doc.selectFirst("meta[property=og:title], meta[name=twitter:title]")?.attr("content")?.trim()
                    ?: doc.title()
            }
            extractedTitle = extractedTitle
                ?.let { org.jsoup.parser.Parser.unescapeEntities(it, false) }
                ?.replace(Regex("(?i)\\s*-\\s*Pornhub(\\.com|Premium\\.com)?\\s*$"), "")
                ?.trim()
                ?.takeIf { it.isNotBlank() }

            if (extractedCover.isNullOrBlank()) {
                extractedCover = doc.selectFirst("meta[property=og:image], meta[name=twitter:image]")
                    ?.attr("content")
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
            }

            if (extractedDateStr.isNullOrBlank()) {
                extractedDateStr = doc.selectFirst("meta[property=video:release_date]")?.attr("content")?.trim()
                    ?.ifBlank { null }
                    ?: doc.selectFirst(".video-info-row .added, span.added, var.added")?.text()?.trim()
                        ?.ifBlank { null }
                    ?: Regex("""Added on\s*:?\s*([A-Za-z]+\s+\d{1,2},\s*\d{4}|\d{4}-\d{2}-\d{2}|\d+\s+[A-Za-z]+\s+ago)""", RegexOption.IGNORE_CASE)
                        .find(doc.text())?.groupValues?.getOrNull(1)
            }

            val parsedDateMillis = parsePornhubDateToMillis(extractedDateStr)

            // 4. Extract All Performers (Pornstars / Models) with their official profile URLs
            val performerSelectors = listOf(
                ".pornstarsWrapper a.pstar-list-btn",
                "div.pornstarsWrapper a[href*='/pornstar/']",
                "div.pornstarsWrapper a[href*='/model/']",
                "a.pstar-list-btn[href*='/pornstar/']",
                "a.pstar-list-btn[href*='/model/']",
                ".video-detailed-info a[href*='/pornstar/']",
                ".video-detailed-info a[href*='/model/']"
            )

            for (selector in performerSelectors) {
                val elements = doc.select(selector)
                for (el in elements) {
                    val candidateRaw = el.attr("data-mxptext").trim()
                        .ifEmpty { el.ownText().trim() }
                        .ifEmpty { el.text().trim() }
                    val imgEl = el.selectFirst("img")
                    val avatarCandidate = imgEl?.attr("data-src")?.takeIf { it.isNotBlank() }
                        ?: imgEl?.attr("src")?.takeIf { it.isNotBlank() }
                    val hrefCandidate = el.attr("href").trim().takeIf { it.isNotBlank() }
                    addPerformerCandidate(candidateRaw, avatarCandidate, hrefCandidate)
                }
            }

            // Fallback to uploader/channel model if no tagged pornstar was in .pornstarsWrapper
            if (allPerformers.isEmpty()) {
                val uploaderEl = doc.selectFirst(".userInfo .usernameBadgesWrapper a, .userInfo .usernameWrap a")
                val uploaderName = uploaderEl?.text()?.trim()
                val uploaderHref = uploaderEl?.attr("href")?.trim()
                val uploaderImg = doc.selectFirst(".userInfo .userAvatar img")
                val uploaderAvatar = uploaderImg?.attr("data-src")?.takeIf { it.isNotBlank() }
                    ?: uploaderImg?.attr("src")?.takeIf { it.isNotBlank() && !it.startsWith("data:") }
                addPerformerCandidate(uploaderName, uploaderAvatar, uploaderHref)
            }

            val firstPerf = allPerformers.firstOrNull()
            val result = PornhubSceneMetadata(
                title = extractedTitle,
                coverUrl = extractedCover,
                uploadDateMillis = parsedDateMillis,
                firstPerformerName = firstPerf?.first,
                firstPerformerAvatarUrl = firstPerf?.second,
                studioName = "PornHub",
                performers = allPerformers,
                performerChips = allPerformerChips,
                previewVideoUrl = extractedPreviewUrl
            )
            if (vkey != null) {
                pornhubMetaCache[vkey] = result
            }
            result
        } catch (e: Exception) {
            Log.e(TAG, "Failed to extract Pornhub metadata: ${e.message}", e)
            null
        }
    }

    internal fun parsePornhubDateToMillis(rawDate: String?): Long? {
        if (rawDate.isNullOrBlank()) return null
        val trimmed = rawDate.trim()

        // 1. Try YYYY-MM-DD prefix first (covers ISO-8601 like "2024-05-14T10:20:30+00:00" and "2024-05-14")
        val isoMatch = Regex("""^(\d{4})-(\d{2})-(\d{2})""").find(trimmed)
        if (isoMatch != null) {
            val datePrefix = isoMatch.value
            val millis = StashDbApiService.parseDateToMillis(datePrefix)
            if (millis != null) return millis
        }

        // 2. Try relative date expressions ("yesterday", "today", "2 days ago", "3 weeks ago", "5 months ago", "1 year ago")
        val lower = trimmed.lowercase()
        val now = System.currentTimeMillis()
        val dayMs = 86_400_000L
        if (lower == "today" || lower == "just now" || lower.endsWith("hours ago") || lower.endsWith("hour ago") || lower.endsWith("minutes ago")) {
            return now
        }
        if (lower == "yesterday") {
            return now - dayMs
        }
        val relMatch = Regex("""(\d+)\s+(second|minute|hour|day|week|month|year)s?\s+ago""").find(lower)
        if (relMatch != null) {
            val amount = relMatch.groupValues[1].toLongOrNull() ?: 0L
            val unit = relMatch.groupValues[2]
            if (amount > 0L) {
                val delta = when (unit) {
                    "day" -> amount * dayMs
                    "week" -> amount * 7L * dayMs
                    "month" -> amount * 30L * dayMs
                    "year" -> amount * 365L * dayMs
                    else -> 0L
                }
                return now - delta
            }
        }

        // 3. Try human-readable formats like "May 14, 2024" or "14 May 2024"
        val formats = listOf("MMM dd, yyyy", "MMMM dd, yyyy", "dd MMM yyyy", "yyyy/MM/dd")
        for (pattern in formats) {
            try {
                val sdf = java.text.SimpleDateFormat(pattern, java.util.Locale.US)
                val parsed = sdf.parse(trimmed)
                if (parsed != null) {
                    val cal = java.util.Calendar.getInstance().apply {
                        time = parsed
                        set(java.util.Calendar.HOUR_OF_DAY, 12)
                        set(java.util.Calendar.MINUTE, 0)
                        set(java.util.Calendar.SECOND, 0)
                        set(java.util.Calendar.MILLISECOND, 0)
                    }
                    return cal.timeInMillis
                }
            } catch (_: Exception) {}
        }

        return StashDbApiService.parseDateToMillis(trimmed)
    }

    private suspend fun extractStreamsFromPornhubHtml(
        html: String,
        pageUrl: String,
        streamHeaders: Map<String, String>,
        mergedCookie: String,
        qualities: MutableList<StreamQuality>
    ): Pair<String?, String?> {
        var extractedTitle: String? = null
        var extractedCover: String? = null

        val titleMatcher = Pattern.compile("<title>(.*?)</title>", Pattern.CASE_INSENSITIVE).matcher(html)
        if (titleMatcher.find()) {
            extractedTitle = titleMatcher.group(1)
                ?.replace(Regex("(?i)\\s*-\\s*Pornhub(\\.com|Premium\\.com)?\\s*$"), "")
                ?.trim()
        }

        val flashvarsMatcher = Pattern.compile("var\\s+flashvars_\\d+\\s*=\\s*(\\{.*?\\});", Pattern.DOTALL).matcher(html)
        var flashvarsJson: JSONObject? = null
        if (flashvarsMatcher.find()) {
            val jsonStr = flashvarsMatcher.group(1)
            if (!jsonStr.isNullOrBlank()) {
                try {
                    flashvarsJson = JSONObject(jsonStr)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to parse Pornhub flashvars JSON: ${e.message}")
                }
            }
        }

        fun addResolvedQuality(rawQuality: String, rawVideoUrl: String, isHls: Boolean, isDefault: Boolean = false) {
            val cleanUrl = rawVideoUrl.replace("\\/", "/").trim()
            if (cleanUrl.isEmpty() || !cleanUrl.startsWith("http", ignoreCase = true)) return
            val qLabel = when {
                rawQuality.matches(Regex("^\\d+$")) -> "${rawQuality}p"
                rawQuality.matches(Regex("^\\d+p$", RegexOption.IGNORE_CASE)) -> rawQuality.lowercase()
                isHls -> "1080p"
                else -> rawQuality.ifBlank { "720p" }
            }
            val fmt = if (isHls || cleanUrl.contains(".m3u8", ignoreCase = true)) "HLS" else "MP4"
            if (qualities.none { it.url == cleanUrl && it.quality.equals(qLabel, ignoreCase = true) }) {
                qualities.add(
                    StreamQuality(
                        quality = qLabel,
                        url = cleanUrl,
                        format = fmt,
                        isDefault = isDefault,
                        headers = streamHeaders
                    )
                )
            }
        }

        if (flashvarsJson != null) {
            extractedCover = flashvarsJson.optString("image_url").replace("\\/", "/").takeIf { it.isNotBlank() }
            val videoTitle = flashvarsJson.optString("video_title")
            if (videoTitle.isNotBlank()) {
                extractedTitle = videoTitle.replace("+", " ").trim()
            }

            val mediaDefs = flashvarsJson.optJSONArray("mediaDefinitions")
            if (mediaDefs != null) {
                val remoteEndpoints = mutableListOf<Pair<String, String>>() // url to format

                for (i in 0 until mediaDefs.length()) {
                    val item = mediaDefs.optJSONObject(i) ?: continue
                    val format = item.optString("format").trim()
                    val vUrl = item.optString("videoUrl").replace("\\/", "/").trim()
                    if (vUrl.isBlank()) continue

                    val isRemoteEndpoint = item.optBoolean("remote", false) ||
                        vUrl.contains("/media/mp4?", ignoreCase = true) ||
                        vUrl.contains("/media/hls?", ignoreCase = true) ||
                        vUrl.contains("get_media?", ignoreCase = true)

                    if (isRemoteEndpoint) {
                        if (remoteEndpoints.none { it.first == vUrl }) {
                            remoteEndpoints.add(vUrl to format)
                        }
                    } else {
                        val isHls = format.equals("hls", ignoreCase = true) || vUrl.contains(".m3u8", ignoreCase = true)
                        val isDef = item.optBoolean("defaultQuality", false)
                        val rawQualityObj = item.opt("quality")
                        when (rawQualityObj) {
                            is JSONArray -> {
                                val numericQualities = (0 until rawQualityObj.length())
                                    .mapNotNull { rawQualityObj.optString(it).toIntOrNull() }
                                    .sortedDescending()
                                if (numericQualities.isNotEmpty()) {
                                    numericQualities.forEachIndexed { idx, qNum ->
                                        addResolvedQuality(qNum.toString(), vUrl, isHls, isDef && idx == 0)
                                    }
                                } else {
                                    addResolvedQuality("1080", vUrl, isHls, isDef)
                                }
                            }
                            else -> {
                                val qStr = item.optString("quality").trim()
                                addResolvedQuality(qStr, vUrl, isHls, isDef)
                            }
                        }
                    }
                }

                // Fetch all remote get_media / /media/mp4 / /media/hls endpoints
                for ((endpointUrl, hintFormat) in remoteEndpoints) {
                    try {
                        val mediaReq = Request.Builder()
                            .url(endpointUrl)
                            .header("User-Agent", DEFAULT_BROWSER_UA)
                            .header("Referer", pageUrl)
                            .header("Cookie", mergedCookie)
                            .build()

                        val mediaRes = NetworkClient.apiClient.newCall(mediaReq).await()
                        val mediaBody = mediaRes.body?.string().orEmpty().trim()
                        mediaRes.close()

                        if (mediaBody.startsWith("[")) {
                            val mediaArray = JSONArray(mediaBody)
                            for (j in 0 until mediaArray.length()) {
                                val mObj = mediaArray.optJSONObject(j) ?: continue
                                val vUrl = mObj.optString("videoUrl").replace("\\/", "/").trim()
                                if (vUrl.isBlank()) continue
                                val fmt = mObj.optString("format").ifBlank { hintFormat }
                                val isHls = fmt.equals("hls", ignoreCase = true) || vUrl.contains(".m3u8", ignoreCase = true)
                                val isDef = mObj.optBoolean("defaultQuality", false)
                                val qAny = mObj.opt("quality")
                                when (qAny) {
                                    is JSONArray -> {
                                        val nums = (0 until qAny.length())
                                            .mapNotNull { qAny.optString(it).toIntOrNull() }
                                            .sortedDescending()
                                        if (nums.isNotEmpty()) {
                                            nums.forEachIndexed { idx, num ->
                                                addResolvedQuality(num.toString(), vUrl, isHls, isDef && idx == 0)
                                            }
                                        } else {
                                            addResolvedQuality("1080", vUrl, isHls, isDef)
                                        }
                                    }
                                    else -> {
                                        addResolvedQuality(mObj.optString("quality"), vUrl, isHls, isDef)
                                    }
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Pornhub remote media endpoint failed ($endpointUrl): ${e.message}")
                    }
                }
            }
        }

        // 2. Fallback: Deobfuscate JS string-concatenated variables (var ra... = ...; media_0 = ...)
        if (qualities.isEmpty()) {
            try {
                val varMap = HashMap<String, String>()
                val varDeclMatcher = Pattern.compile("""var\s+([a-zA-Z0-9_]+)\s*=\s*([^;]+);""").matcher(html)
                while (varDeclMatcher.find()) {
                    val varName = varDeclMatcher.group(1) ?: continue
                    val rawExpr = varDeclMatcher.group(2) ?: continue
                    if (varName.startsWith("flashvars_")) continue
                    val cleanedExpr = rawExpr.replace(Regex("""/\*.*?\*/"""), "")
                    if (cleanedExpr.contains("\"") || cleanedExpr.contains("'")) {
                        val sb = StringBuilder()
                        for (part in cleanedExpr.split("+")) {
                            val token = part.trim().trim('"', '\'')
                            sb.append(varMap[token] ?: token)
                        }
                        val evaluated = sb.toString()
                        if (evaluated.isNotEmpty() && evaluated.length < 600) {
                            varMap[varName] = evaluated
                        }
                    }
                }

                val mediaVarMatcher = Pattern.compile("""(media_\d+|quality_\d+p)\s*=\s*([^;]+);""").matcher(html)
                while (mediaVarMatcher.find()) {
                    val mName = mediaVarMatcher.group(1) ?: continue
                    val rawExpr = mediaVarMatcher.group(2)?.replace(Regex("""/\*.*?\*/"""), "") ?: continue
                    val sb = StringBuilder()
                    for (part in rawExpr.split("+")) {
                        val token = part.trim().trim('"', '\'')
                        sb.append(varMap[token] ?: token)
                    }
                    val urlCandidate = sb.toString().replace("\\/", "/").trim()
                    if (urlCandidate.startsWith("http", ignoreCase = true)) {
                        val isHls = urlCandidate.contains(".m3u8", ignoreCase = true)
                        val qHint = Regex("""(\d{3,4})p""").find(mName)?.groupValues?.getOrNull(1)
                            ?: Regex("""(\d{3,4})P""").find(urlCandidate)?.groupValues?.getOrNull(1)
                            ?: "1080"
                        addResolvedQuality(qHint, urlCandidate, isHls)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "JS variable deobfuscation fallback failed: ${e.message}")
            }
        }

        // 3. Fallback: Direct HTML5 <video> / <source> tags
        if (qualities.isEmpty()) {
            val doc = org.jsoup.Jsoup.parse(html, pageUrl)
            val videoSrcs = doc.select("video source[src], video[src]")
            for (el in videoSrcs) {
                val src = el.attr("src").trim()
                if (src.startsWith("http", ignoreCase = true)) {
                    val isHls = src.contains(".m3u8", ignoreCase = true)
                    addResolvedQuality("1080", src, isHls)
                }
            }
        }

        // 4. Fallback: Direct mediaDefinitions JSON array regex (for modern script blocks)
        if (qualities.isEmpty()) {
            try {
                val mediaDefPattern = Pattern.compile(""""mediaDefinitions"\s*:\s*(\[\s*\{.+?\}\s*\])""", Pattern.DOTALL)
                val mediaDefMatcher = mediaDefPattern.matcher(html)
                if (mediaDefMatcher.find()) {
                    val mediaDefsJsonStr = mediaDefMatcher.group(1)
                    if (!mediaDefsJsonStr.isNullOrBlank()) {
                        val mediaArray = JSONArray(mediaDefsJsonStr)
                        for (i in 0 until mediaArray.length()) {
                            val item = mediaArray.optJSONObject(i) ?: continue
                            val format = item.optString("format").trim()
                            val vUrl = item.optString("videoUrl").replace("\\/", "/").trim()
                            if (vUrl.isBlank()) continue
                            val isHls = format.equals("hls", ignoreCase = true) || vUrl.contains(".m3u8", ignoreCase = true)
                            val isDef = item.optBoolean("defaultQuality", false)
                            val qStr = item.optString("quality").trim()
                            addResolvedQuality(qStr, vUrl, isHls, isDef)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Fallback mediaDefinitions regex parse failed: ${e.message}")
            }
        }

        // 5. Fallback: Direct HLS master playlist URL regex in scripts
        if (qualities.isEmpty()) {
            val m3u8Matcher = Pattern.compile("""https?:\\?/\\?/[^"'\s<>]+\.m3u8(?:\?[^"'\s<>]*)?""").matcher(html)
            while (m3u8Matcher.find()) {
                val m3u8Url = m3u8Matcher.group(0)?.replace("\\/", "/")?.trim() ?: continue
                if (m3u8Url.startsWith("http", ignoreCase = true)) {
                    addResolvedQuality("1080", m3u8Url, isHls = true, isDefault = true)
                }
            }
        }

        return extractedTitle to extractedCover
    }

    // 1. Pornhub Resolver capturing available qualities (1080p, 720p, 480p, 360p, 240p) with Embed Fallback
    suspend fun resolvePornhub(url: String): ResolvedVideo = withContext(Dispatchers.IO) {
        val trimmed = url.trim()
        val viewKey = PornhubScraper.extractViewKey(trimmed)?.lowercase()
        val fullPageUrl = if (trimmed.startsWith("http", ignoreCase = true)) trimmed else {
            if (!viewKey.isNullOrBlank()) "https://www.pornhub.com/view_video.php?viewkey=$viewKey" else trimmed
        }

        if (viewKey != null) {
            val cachedResolved = pornhubResolvedStreamsCache[viewKey]
            if (cachedResolved != null && cachedResolved.qualities.any { !it.url.contains("view_video.php", ignoreCase = true) }) {
                return@withContext cachedResolved
            }
        }

        val qualities = mutableListOf<StreamQuality>()
        var title = "Pornhub Video"
        var coverUrl: String? = null

        val reqHeaders = mapOf(
            "User-Agent" to DEFAULT_BROWSER_UA,
            "Referer" to "https://www.pornhub.com/",
            "Cookie" to "accessAgeDisclaimerPH=1; accessPH=1; platform=pc"
        )
        var finalHeaders = reqHeaders

        try {
            val cachedHtml = if (viewKey != null) pornhubHtmlCache[viewKey] else null
            val html: String
            val mergedCookie: String

            if (!cachedHtml.isNullOrBlank()) {
                html = cachedHtml
                mergedCookie = "accessAgeDisclaimerPH=1; accessPH=1; platform=pc"
                finalHeaders = reqHeaders + ("Cookie" to mergedCookie)
            } else {
                val pageReq = Request.Builder()
                    .url(fullPageUrl)
                    .header("User-Agent", DEFAULT_BROWSER_UA)
                    .header("Referer", "https://www.pornhub.com/")
                    .header("Cookie", "accessAgeDisclaimerPH=1; accessPH=1; platform=pc")
                    .build()

                val pageRes = NetworkClient.apiClient.newCall(pageReq).await()
                val fetchedHtml = pageRes.body?.string().orEmpty()
                val setCookie = pageRes.headers("Set-Cookie").joinToString("; ") { it.substringBefore(';') }
                pageRes.close()

                mergedCookie = if (setCookie.isNotBlank()) {
                    "accessAgeDisclaimerPH=1; accessPH=1; platform=pc; $setCookie"
                } else {
                    "accessAgeDisclaimerPH=1; accessPH=1; platform=pc"
                }
                finalHeaders = reqHeaders + ("Cookie" to mergedCookie)
                html = fetchedHtml
                if (viewKey != null && fetchedHtml.isNotBlank()) {
                    pornhubHtmlCache[viewKey] = fetchedHtml
                }
            }

            val (parsedTitle, parsedCover) = extractStreamsFromPornhubHtml(
                html = html,
                pageUrl = fullPageUrl,
                streamHeaders = finalHeaders,
                mergedCookie = mergedCookie,
                qualities = qualities
            )
            if (!parsedTitle.isNullOrBlank()) title = parsedTitle
            if (!parsedCover.isNullOrBlank()) coverUrl = parsedCover

            // Fallback to /embed/<viewkey> if main page yielded no streams
            if (qualities.isEmpty()) {
                val effectiveKey = viewKey ?: PornhubScraper.extractViewKey(fullPageUrl)
                if (!effectiveKey.isNullOrBlank()) {
                    val embedUrl = "https://www.pornhub.com/embed/$effectiveKey"
                    val embedReq = Request.Builder()
                        .url(embedUrl)
                        .header("User-Agent", DEFAULT_BROWSER_UA)
                        .header("Referer", "https://www.pornhub.com/")
                        .header("Cookie", mergedCookie)
                        .build()
                    val embedRes = NetworkClient.apiClient.newCall(embedReq).await()
                    val embedHtml = embedRes.body?.string().orEmpty()
                    embedRes.close()

                    if (embedHtml.isNotBlank()) {
                        val (embedTitle, embedCover) = extractStreamsFromPornhubHtml(
                            html = embedHtml,
                            pageUrl = embedUrl,
                            streamHeaders = finalHeaders,
                            mergedCookie = mergedCookie,
                            qualities = qualities
                        )
                        if (title == "Pornhub Video" && !embedTitle.isNullOrBlank()) title = embedTitle
                        if (coverUrl.isNullOrBlank() && !embedCover.isNullOrBlank()) coverUrl = embedCover
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Pornhub resolver error", e)
        }

        if (qualities.isEmpty()) {
            qualities.add(StreamQuality("Source", fullPageUrl, "MP4", true, headers = finalHeaders))
        }

        // Sort descending by resolution, and prefer adaptive HLS over MP4 at the same resolution
        val sortedQualities = qualities.sortedWith(
            compareByDescending<StreamQuality> { q ->
                when {
                    q.quality.contains("2160") || q.quality.contains("4k", ignoreCase = true) -> 2160
                    q.quality.contains("1440") || q.quality.contains("2k", ignoreCase = true) -> 1440
                    q.quality.contains("1080") -> 1080
                    q.quality.contains("720") -> 720
                    q.quality.contains("480") -> 480
                    q.quality.contains("360") -> 360
                    q.quality.contains("240") -> 240
                    else -> 100
                }
            }.thenByDescending { q ->
                if (q.format.equals("HLS", ignoreCase = true)) 1 else 0
            }
        )

        val defaultIdx = sortedQualities.indexOfFirst { it.quality.contains("1080") }
            .let { if (it != -1) it else 0 }

        val finalQualities = sortedQualities.mapIndexed { index, q ->
            q.copy(isDefault = index == defaultIdx)
        }

        val result = ResolvedVideo(
            title = title,
            qualities = finalQualities,
            coverUrl = coverUrl,
            headers = finalHeaders
        )

        if (viewKey != null && finalQualities.any { !it.url.contains("view_video.php", ignoreCase = true) }) {
            pornhubResolvedStreamsCache[viewKey] = result
        }

        result
    }

    // 2. Debrid Resolver (Torbox & Real-Debrid)
    suspend fun resolveDebrid(
        queryOrMagnet: String,
        torboxApiKey: String,
        realDebridApiKey: String,
        debridOrder: DebridOrder = DebridOrder.AUTO,
        episodeHint: String? = null,
        onProgressUpdate: ((String) -> Unit)? = null
    ): ResolvedVideo {
        val debridManager = DebridManager(
            torboxKeyProvider = { torboxApiKey },
            realDebridKeyProvider = { realDebridApiKey },
            debridOrderProvider = { debridOrder }
        )

        val result = debridManager.resolve(
            queryOrMagnet = queryOrMagnet,
            episodeHint = episodeHint,
            onProgressUpdate = onProgressUpdate
        )
        when (result) {
            is DebridResult.Success -> {
                val filename = result.filename ?: "Debrid Stream"
                val ext = MediaUrlValidator.mediaExtensionOf(filename)
                    ?: MediaUrlValidator.mediaExtensionOf(result.streamUrl)
                val format = when (ext) {
                    "mkv" -> "MKV"
                    "webm" -> "WEBM"
                    "m3u8" -> "HLS"
                    "mpd" -> "DASH"
                    "ts", "m2ts", "mts" -> "TS"
                    "mov" -> "MOV"
                    "avi" -> "AVI"
                    "flv" -> "FLV"
                    "wmv" -> "WMV"
                    "mp4", "m4v" -> "MP4"
                    else -> "AUTO"
                }

                val qualityLabel = when {
                    filename.contains("2160p", ignoreCase = true) || filename.contains("4k", ignoreCase = true) -> "4K Stream"
                    filename.contains("1080p", ignoreCase = true) -> "1080p Stream"
                    filename.contains("720p", ignoreCase = true) -> "720p Stream"
                    else -> "Source Stream"
                }

                return ResolvedVideo(
                    title = filename,
                    qualities = listOf(
                        StreamQuality(
                            quality = qualityLabel,
                            url = result.streamUrl,
                            format = format,
                            isDefault = true,
                            headers = result.headers
                        )
                    ),
                    headers = result.headers
                )
            }
            is DebridResult.Error -> {
                throw Exception("${result.providerName}: ${result.message}")
            }
        }
    }

    fun isHosterUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase()
        val hosterDomains = listOf("1fichier.com", "rapidgator.net", "mega.nz", "turbobit.net", "uploaded.net", "uptobox.com", "katfile.com", "nitroflare.com", "ddownload.com", " hexupload.net".trim())
        return hosterDomains.any { lower.contains(it) }
    }

    // 3. Master Universal Resolver Dispatcher
    suspend fun resolve(
        rawUrl: String,
        torboxApiKey: String = "",
        realDebridApiKey: String = "",
        debridOrder: DebridOrder = DebridOrder.AUTO,
        episodeHint: String? = null,
        onProgressUpdate: ((String) -> Unit)? = null
    ): ResolvedVideo {
        val trimmed = rawUrl.trim()

        return when {
            MagnetParser.parseHash(trimmed) != null || isHosterUrl(trimmed) -> {
                resolveDebrid(
                    queryOrMagnet = trimmed,
                    torboxApiKey = torboxApiKey,
                    realDebridApiKey = realDebridApiKey,
                    debridOrder = debridOrder,
                    episodeHint = episodeHint,
                    onProgressUpdate = onProgressUpdate
                )
            }
            GofileScraper.isGofileUrl(trimmed) -> {
                val streams = GofileScraper.extractStreams(trimmed)
                val primaryHeaders = streams.firstOrNull { it.isDefault }?.headers ?: streams.firstOrNull()?.headers ?: emptyMap()
                ResolvedVideo(
                    title = streams.firstOrNull()?.quality ?: "Gofile Video",
                    qualities = streams,
                    headers = primaryHeaders
                )
            }
            CyberFileScraper.isCyberfileUrl(trimmed) -> {
                val streams = CyberFileScraper.extractStreams(trimmed)
                val primaryHeaders = streams.firstOrNull { it.isDefault }?.headers ?: streams.firstOrNull()?.headers ?: emptyMap()
                ResolvedVideo(
                    title = streams.firstOrNull()?.quality ?: "CyberFile Video",
                    qualities = streams,
                    headers = primaryHeaders
                )
            }
            isPornhubUrl(trimmed) -> {
                resolvePornhub(trimmed)
            }
            Scraping.isSupportedUrl(trimmed) -> {
                val streams = Scraping.extractStreams(trimmed)
                val primaryHeaders = streams.firstOrNull { it.isDefault }?.headers
                    ?: streams.firstOrNull()?.headers
                    ?: emptyMap()
                ResolvedVideo(
                    title = "Media Stream",
                    qualities = streams,
                    headers = primaryHeaders
                )
            }
            trimmed.contains(".mpd", ignoreCase = true) -> {
                ResolvedVideo("DASH Stream", listOf(StreamQuality("DASH 1080p", trimmed, "DASH", true)))
            }
            trimmed.contains(".m3u8", ignoreCase = true) -> {
                ResolvedVideo("HLS Stream", listOf(StreamQuality("HLS Stream", trimmed, "HLS", true)))
            }
            else -> {
                val headers = mapOf("User-Agent" to DEFAULT_BROWSER_UA)
                val ext = MediaUrlValidator.mediaExtensionOf(trimmed)
                val format = when (ext) {
                    "mkv" -> "MKV"
                    "webm" -> "WEBM"
                    "ts", "m2ts", "mts" -> "TS"
                    "mp4", "m4v" -> "MP4"
                    else -> "AUTO"
                }
                ResolvedVideo(
                    "Media Stream",
                    listOf(StreamQuality("Direct Stream", trimmed, format, true, headers = headers)),
                    headers = headers
                )
            }
        }
    }
}
