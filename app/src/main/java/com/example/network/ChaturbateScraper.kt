package com.example.network

import android.net.Uri
import android.util.Log
import com.example.ui.components.PlayerFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MultipartBody
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

enum class ChaturbateGenderFilter(val apiCode: String, val displayName: String) {
    FEMALE("f", "Female"),
    COUPLE("c", "Couples"),
    TRANS("t", "Trans"),
    MALE("m", "Male"),
    ALL("", "All Rooms");

    val label: String get() = displayName
}

enum class ChaturbateSortMode(val displayName: String) {
    FEATURED("Featured"),
    MOST_VIEWERS("Most Viewers"),
    NEWLY_ONLINE("Newly Online"),
    NEW_MODELS("New Models First"),
    HD_ONLY("HD Streams Only");

    val label: String get() = displayName
}

data class ChaturbateRoomItem(
    val username: String,
    val displayAge: Int?,
    val gender: String,
    val location: String,
    val country: String,
    val currentShow: String,
    val roomSubject: String,
    val tags: List<String>,
    val isNew: Boolean,
    val isAgeVerified: Boolean,
    val isHd: Boolean = true,
    val numUsers: Int,
    val numFollowers: Int,
    val thumbnailUrl: String,
    val startTimestamp: Long,
    val secondsOnline: Int = 0,
    val isOnline: Boolean = true,
    val savedAt: Long = 0L,
    val avatarUrl: String = "",
    val realName: String = ""
) {
    val age: Int? get() = displayAge
    val subject: String get() = roomSubject
    val imageUrl: String get() = thumbnailUrl
}

data class ChaturbateModelBio(
    val username: String,
    val realName: String,
    val followerCount: Int,
    val location: String,
    val bodyType: String,
    val bodyDecorations: String,
    val smokeDrink: String,
    val aboutMe: String,
    val lastBroadcast: String,
    val avatarUrl: String = "",
    val photoUrls: List<String> = emptyList(),
    val socialLinks: List<String> = emptyList(),
    val rawAboutMe: String = ""
)

data class ChaturbateRoomsPage(
    val rooms: List<ChaturbateRoomItem>,
    val totalCount: Int
)

object ChaturbateScraper {
    private const val TAG = "ChaturbateScraper"
    private const val BASE_URL = "https://chaturbate.com"
    private const val ROOM_LIST_API = "$BASE_URL/api/ts/roomlist/room-list/"
    private const val EDGE_HLS_API = "$BASE_URL/get_edge_hls_url_ajax/"

    private val htmlTagRegex = Regex("<[^>]*>")
    private val whitespaceRegex = Regex("\\s+")
    private val streamInfRegex = Regex(
        """#EXT-X-STREAM-INF:([^\r\n]+)\r?\n([^\r\n#]+)""",
        RegexOption.IGNORE_CASE
    )
    private val resolutionAttrRegex = Regex("""RESOLUTION=(\d+)x(\d+)""", RegexOption.IGNORE_CASE)
    private val bandwidthAttrRegex = Regex("""BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)
    private val frameRateAttrRegex = Regex("""FRAME-RATE=([\d.]+)""", RegexOption.IGNORE_CASE)
    private val relativeUriAttrRegex = Regex("""URI="(/[^"]+)"""")

    suspend fun getRooms(
        offset: Int = 0,
        limit: Int = 60,
        gender: ChaturbateGenderFilter = ChaturbateGenderFilter.FEMALE,
        query: String = ""
    ): ChaturbateRoomsPage = withContext(Dispatchers.IO) {
        val rooms = mutableListOf<ChaturbateRoomItem>()
        var totalCount = 0

        val urlBuilder = StringBuilder(ROOM_LIST_API)
            .append("?limit=").append(limit.coerceIn(1, 90))
            .append("&offset=").append(offset.coerceAtLeast(0))

        if (gender.apiCode.isNotEmpty()) {
            urlBuilder.append("&genders=").append(gender.apiCode)
        }

        val cleanQuery = query.trim()
        if (cleanQuery.isNotEmpty()) {
            if (cleanQuery.startsWith("#") && !cleanQuery.contains(" ")) {
                val tag = cleanQuery.removePrefix("#").trim()
                if (tag.isNotEmpty()) {
                    urlBuilder.append("&hashtags=").append(Uri.encode(tag))
                }
            } else {
                urlBuilder.append("&keywords=").append(Uri.encode(cleanQuery))
            }
        }

        val request = Request.Builder()
            .url(urlBuilder.toString())
            .header("User-Agent", PlayerFactory.DEFAULT_UA)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", "$BASE_URL/")
            .get()
            .build()

        NetworkClient.seedCookie(BASE_URL, "agreeterms", "1", "chaturbate.com")

        val bodyStr = NetworkClient.apiClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw Exception("Chaturbate HTTP ${response.code}")
            }
            response.body?.string().orEmpty()
        }

        if (bodyStr.isBlank()) {
            return@withContext ChaturbateRoomsPage(emptyList(), 0)
        }

        val root = JSONObject(bodyStr)
        totalCount = root.optInt("total_count", 0)
        val roomsArray = root.optJSONArray("rooms") ?: return@withContext ChaturbateRoomsPage(emptyList(), 0)
        val nowEpochSeconds = System.currentTimeMillis() / 1000L

        for (i in 0 until roomsArray.length()) {
            val obj = roomsArray.optJSONObject(i) ?: continue
            val username = obj.optString("username", "").trim()
            if (username.isEmpty()) continue

            val rawAge = obj.optInt("display_age", -1)
            val ageVal: Int? = if (obj.isNull("display_age") || rawAge !in 18..98) null else rawAge
            val genderCode = obj.optString("gender", "f")
            val location = obj.optString("location", "").trim()
            val country = obj.optString("country", "").trim()
            val currentShow = obj.optString("current_show", "public").trim()

            val primarySubject = obj.optString("room_subject", "")
            val rawSubject = if (primarySubject.isNotBlank()) primarySubject else obj.optString("subject", "")
            val cleanSubject = decodeHtmlEntities(rawSubject.replace(htmlTagRegex, " "))
                .replace(whitespaceRegex, " ")
                .trim()

            val tagsList = mutableListOf<String>()
            val tagsArr = obj.optJSONArray("tags")
            if (tagsArr != null) {
                for (t in 0 until tagsArr.length()) {
                    val tag = tagsArr.optString(t, "").trim()
                    if (tag.isNotEmpty()) tagsList.add(tag)
                }
            }

            val isNew = obj.optBoolean("is_new", false)
            val isAgeVerified = obj.optBoolean("is_age_verified", true)
            val isHd = obj.optBoolean("is_hd", true)
            val numUsers = obj.optInt("num_users", 0)
            val numFollowers = obj.optInt("num_followers", 0)
            val startTs = obj.optLong("start_timestamp", 0L)
            val onlineSecs = if (startTs in 1..nowEpochSeconds) {
                (nowEpochSeconds - startTs).toInt()
            } else {
                obj.optInt("seconds_online", 0)
            }

            val rawImg = obj.optString("img", "").trim()
            val thumbUrl = when {
                rawImg.startsWith("http") -> rawImg
                rawImg.startsWith("//") -> "https:$rawImg"
                else -> "https://thumb.live.mmcdn.com/riw/$username.jpg"
            }

            rooms.add(
                ChaturbateRoomItem(
                    username = username,
                    displayAge = ageVal,
                    gender = genderCode,
                    location = location,
                    country = country,
                    currentShow = currentShow,
                    roomSubject = cleanSubject,
                    tags = tagsList,
                    isNew = isNew,
                    isAgeVerified = isAgeVerified,
                    isHd = isHd,
                    numUsers = numUsers,
                    numFollowers = numFollowers,
                    thumbnailUrl = thumbUrl,
                    startTimestamp = startTs,
                    secondsOnline = onlineSecs,
                    isOnline = true
                )
            )
        }

        if (totalCount < rooms.size) {
            totalCount = rooms.size
        }

        ChaturbateRoomsPage(rooms = rooms, totalCount = totalCount)
    }

    suspend fun getModelBio(
        username: String,
        includeMediaAndSocial: Boolean = false
    ): ChaturbateModelBio = withContext(Dispatchers.IO) {
        val cleanUser = username.trim().removePrefix("@").trim('/')
        val url = "$BASE_URL/api/biocontext/$cleanUser/"
        NetworkClient.seedCookie(BASE_URL, "agreeterms", "1", "chaturbate.com")

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", PlayerFactory.DEFAULT_UA)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", "$BASE_URL/$cleanUser/")
            .get()
            .build()

        val bodyStr = NetworkClient.apiClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw Exception("Bio HTTP ${response.code}")
            }
            response.body?.string().orEmpty()
        }

        val obj = JSONObject(bodyStr)
        val rawAbout = obj.optString("about_me", "")
        val cleanAbout = decodeHtmlEntities(
            rawAbout
                .replace(Regex("(?i)<br\\s*/?>"), "\n")
                .replace(Regex("(?i)</p>"), "\n\n")
                .replace(htmlTagRegex, " ")
        )
            .lines()
            .map { it.replace(Regex("[ \\t]+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")

        val allPhotos: List<String>
        val allSocialLinks: List<String>
        val finalAvatar: String
        if (includeMediaAndSocial) {
            // Extract real photos (excluding videos first) from "Photos and Videos" (photo_sets)
            val nonVideoPhotoUrls = mutableListOf<String>()
            val fallbackVideoCoverUrls = mutableListOf<String>()
            val photoSetsArr = obj.optJSONArray("photo_sets")
            if (photoSetsArr != null) {
                for (i in 0 until photoSetsArr.length()) {
                    val psObj = photoSetsArr.optJSONObject(i) ?: continue
                    val rawCover = psObj.optString("cover_url", "").trim()
                    val coverUrl = when {
                        rawCover.startsWith("http") -> rawCover
                        rawCover.startsWith("//") -> "https:$rawCover"
                        else -> ""
                    }
                    if (coverUrl.isEmpty()) continue
                    val isVideo = psObj.optBoolean("is_video", false)
                    if (!isVideo) {
                        nonVideoPhotoUrls.add(coverUrl)
                    } else {
                        fallbackVideoCoverUrls.add(coverUrl)
                    }
                }
            }

            // Also check about_me for non-icon personal images if photo_sets has no non-video photos
            val aboutMePhotos = Regex("""https://camo\.mmcdn\.com/[^\s"'<>)]+""", RegexOption.IGNORE_CASE)
                .findAll(rawAbout)
                .map { it.value }
                .filterNot { url ->
                    val lower = url.lowercase()
                    lower.contains("onlyfans") ||
                        lower.contains("only-fans") ||
                        lower.contains("insta") ||
                        lower.contains("twitter") ||
                        lower.contains("telegram") ||
                        lower.contains("sidebar") ||
                        lower.contains("128px") ||
                        lower.contains("pngwing") ||
                        lower.contains("pngegg")
                }
                .toList()

            allPhotos = (nonVideoPhotoUrls + aboutMePhotos + fallbackVideoCoverUrls).distinct()
            val bestPhotoUrl = nonVideoPhotoUrls.firstOrNull()
                ?: aboutMePhotos.firstOrNull()
                ?: fallbackVideoCoverUrls.firstOrNull()
                ?: ""

            // Extract social media links from social_medias and about_me
            val discoveredSocialLinks = mutableListOf<String>()
            val socialMediasArr = obj.optJSONArray("social_medias")
            if (socialMediasArr != null) {
                for (i in 0 until socialMediasArr.length()) {
                    val smObj = socialMediasArr.optJSONObject(i) ?: continue
                    val rawLink = smObj.optString("link", "").trim()
                    val decoded = if (rawLink.contains("url=")) {
                        try {
                            URLDecoder.decode(rawLink.substringAfter("url=").substringBefore("&"), "UTF-8")
                        } catch (_: Exception) { rawLink }
                    } else rawLink
                    if (decoded.startsWith("http")) {
                        discoveredSocialLinks.add(decoded)
                    }
                }
            }
            val aboutLinks = Regex("""href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .findAll(rawAbout)
                .map { it.groupValues[1] }
                .map { rawLink ->
                    if (rawLink.contains("url=")) {
                        try {
                            URLDecoder.decode(rawLink.substringAfter("url=").substringBefore("&"), "UTF-8")
                        } catch (_: Exception) { rawLink }
                    } else rawLink
                }
                .filter { it.startsWith("http") }
                .toList()

            allSocialLinks = (discoveredSocialLinks + aboutLinks).distinct()

            // High priority: Resolve real avatar from OnlyFans / Instagram / Fansly / Telegram social links
            val socialAvatar = fetchSocialAvatarUrl(allSocialLinks)
            finalAvatar = socialAvatar ?: bestPhotoUrl
        } else {
            allPhotos = emptyList()
            allSocialLinks = emptyList()
            finalAvatar = ""
        }

        ChaturbateModelBio(
            username = cleanUser,
            realName = obj.optString("real_name", "").trim(),
            followerCount = obj.optInt("follower_count", 0),
            location = obj.optString("location", "").trim(),
            bodyType = obj.optString("body_type", "").trim(),
            bodyDecorations = obj.optString("body_decorations", "").trim(),
            smokeDrink = obj.optString("smoke_drink", "").trim(),
            aboutMe = cleanAbout,
            lastBroadcast = obj.optString("last_broadcast", "").substringBefore("T").trim(),
            avatarUrl = finalAvatar,
            photoUrls = allPhotos,
            socialLinks = allSocialLinks,
            rawAboutMe = rawAbout
        )
    }

    private suspend fun fetchSocialAvatarUrl(links: List<String>): String? = withContext(Dispatchers.IO) {
        if (links.isEmpty()) return@withContext null

        // 1. Prioritize OnlyFans:
        // Try unavatar.io/onlyfans/{username}?json -> returns public.onlyfans.com/.../avatar.jpg
        // Fallback: cum.st/api/v1/creators?q={username}
        for (link in links) {
            if (link.contains("onlyfans.com", ignoreCase = true)) {
                val pathAfter = link.substringAfter("onlyfans.com/").trim('/')
                val parts = pathAfter.split('/')
                    .map { it.substringBefore('?') }
                    .filter { it.isNotBlank() && !it.equals("action", ignoreCase = true) && !it.equals("trial", ignoreCase = true) }
                val handle = parts.firstOrNull() ?: ""
                if (handle.isNotBlank()) {
                    // Try unavatar
                    try {
                        val req = Request.Builder()
                            .url("https://unavatar.io/onlyfans/$handle?json")
                            .header("User-Agent", PlayerFactory.DEFAULT_UA)
                            .get()
                            .build()
                        val resStr = NetworkClient.apiClient.newCall(req).execute().use { res ->
                            if (res.isSuccessful) res.body?.string().orEmpty() else ""
                        }
                        if (resStr.isNotBlank()) {
                            val u = JSONObject(resStr).optString("url", "")
                            if (u.isNotBlank() && !u.contains("favicon")) {
                                return@withContext u
                            }
                        }
                    } catch (_: Exception) {}

                    // Fallback to cum.st
                    try {
                        val req = Request.Builder()
                            .url("https://cum.st/api/v1/creators?q=${URLEncoder.encode(handle, "UTF-8")}&n=5")
                            .header("User-Agent", PlayerFactory.DEFAULT_UA)
                            .header("Referer", "https://cum.st/creators")
                            .get()
                            .build()
                        val resStr = NetworkClient.apiClient.newCall(req).execute().use { res ->
                            if (res.isSuccessful) res.body?.string().orEmpty() else ""
                        }
                        if (resStr.isNotBlank()) {
                            val cArr = JSONObject(resStr).optJSONArray("creators")
                            if (cArr != null) {
                                for (i in 0 until cArr.length()) {
                                    val c = cArr.optJSONObject(i) ?: continue
                                    if (c.optString("service") == "onlyfans" &&
                                        c.optString("name").equals(handle, ignoreCase = true)
                                    ) {
                                        val cid = c.optString("id")
                                        val up = c.optLong("updated", 0L)
                                        val vStr = if (up > 0) "?v=$up" else ""
                                        return@withContext "https://img.cum.st/creator/onlyfans/$cid/avatar.webp$vStr"
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }
            }
        }

        // 2. Prioritize Instagram:
        // Query Instagram embed /embed/ endpoint with mobile iOS Web User-Agent to extract profile_pic_url
        for (link in links) {
            if (link.contains("instagram.com", ignoreCase = true)) {
                val pathAfter = link.substringAfter("instagram.com/").trim('/')
                val parts = pathAfter.split('/')
                    .map { it.substringBefore('?') }
                    .filter { it.isNotBlank() && !it.equals("p", ignoreCase = true) && !it.equals("reel", ignoreCase = true) && !it.equals("reels", ignoreCase = true) && !it.equals("stories", ignoreCase = true) }
                val handle = parts.firstOrNull() ?: ""
                if (handle.isNotBlank()) {
                    try {
                        val req = Request.Builder()
                            .url("https://www.instagram.com/$handle/embed/")
                            .header("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1")
                            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                            .get()
                            .build()
                        val html = NetworkClient.apiClient.newCall(req).execute().use { res ->
                            if (res.isSuccessful) res.body?.string().orEmpty() else ""
                        }
                        if (html.isNotBlank()) {
                            val match = Regex("""profile_pic_url[\\]*"[\s:]*[\\]*"(https:[^"]+?)(?:[\\]*")""").find(html)
                            if (match != null) {
                                val rawUrl = match.groupValues[1]
                                    .replace("\\u00253D", "=")
                                    .replace("\\u0026", "&")
                                    .replace("\\/", "/")
                                    .replace("\\\\/", "/")
                                    .replace("\\", "")
                                    .trim()
                                if (rawUrl.startsWith("http")) {
                                    return@withContext rawUrl
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }
            }
        }

        // 3. Check Fansly:
        // Query Fansly public account API: https://apiv3.fansly.com/api/v1/account?usernames={handle}&ngsw-bypass=true
        for (link in links) {
            if (link.contains("fansly.com", ignoreCase = true)) {
                val handle = link.substringAfter("fansly.com/").trim('/').substringBefore('/').substringBefore('?')
                if (handle.isNotBlank()) {
                    try {
                        val req = Request.Builder()
                            .url("https://apiv3.fansly.com/api/v1/account?usernames=${URLEncoder.encode(handle, "UTF-8")}&ngsw-bypass=true")
                            .header("User-Agent", PlayerFactory.DEFAULT_UA)
                            .get()
                            .build()
                        val resStr = NetworkClient.apiClient.newCall(req).execute().use { res ->
                            if (res.isSuccessful) res.body?.string().orEmpty() else ""
                        }
                        if (resStr.isNotBlank()) {
                            val respArr = JSONObject(resStr).optJSONArray("response")
                            val acc = respArr?.optJSONObject(0)
                            val avObj = acc?.optJSONObject("avatar")
                            val locs = avObj?.optJSONArray("locations")
                            val locUrl = locs?.optJSONObject(0)?.optString("location", "")
                            if (!locUrl.isNullOrBlank()) {
                                return@withContext locUrl
                            }
                            val variants = avObj?.optJSONArray("variants")
                            val varLocUrl = variants?.optJSONObject(0)?.optJSONArray("locations")?.optJSONObject(0)?.optString("location", "")
                            if (!varLocUrl.isNullOrBlank()) {
                                return@withContext varLocUrl
                            }
                        }
                    } catch (_: Exception) {}
                }
            }
        }

        // 4. Check Telegram:
        // Query https://t.me/{channel} and extract og:image
        for (link in links) {
            if (link.contains("t.me/", ignoreCase = true) || link.contains("telegram.me/", ignoreCase = true)) {
                val handle = link.substringAfter("t.me/").substringAfter("telegram.me/").trim('/').substringBefore('/').substringBefore('?')
                if (handle.isNotBlank() && !handle.startsWith("+")) {
                    try {
                        val req = Request.Builder()
                            .url("https://t.me/$handle")
                            .header("User-Agent", PlayerFactory.DEFAULT_UA)
                            .get()
                            .build()
                        val html = NetworkClient.apiClient.newCall(req).execute().use { res ->
                            if (res.isSuccessful) res.body?.string().orEmpty() else ""
                        }
                        if (html.isNotBlank()) {
                            val match = Regex("""property=["']og:image["']\s+content=["'](https://[^"']+)["']""").find(html)
                            if (match != null) {
                                val url = match.groupValues[1]
                                if (!url.contains("telegram-logo") && !url.contains("favicon")) {
                                    return@withContext url
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }
            }
        }

        null
    }

    suspend fun resolveAndCacheModelAvatar(
        username: String,
        liveSnapshotUrl: String,
        avatarsDir: File
    ): Pair<String, ChaturbateModelBio?> = withContext(Dispatchers.IO) {
        val cleanUser = username.trim().removePrefix("@").trim('/').lowercase()
        if (!avatarsDir.exists()) {
            avatarsDir.mkdirs()
        }
        val safeName = cleanUser.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val localFile = File(avatarsDir, "cb_avatar_$safeName.jpg")

        val bio = try {
            getModelBio(cleanUser, includeMediaAndSocial = true)
        } catch (_: Exception) {
            null
        }

        // Priority 1: High quality real profile picture from OnlyFans / Instagram / Fansly / Telegram in bio
        val socialAvatarUrl = bio?.socialLinks?.let { fetchSocialAvatarUrl(it) }

        // Candidate URLs in strict order of quality:
        val candidateUrls = buildList {
            if (!socialAvatarUrl.isNullOrBlank()) {
                add(socialAvatarUrl)
            }
            if (bio != null && bio.avatarUrl.isNotBlank()) {
                add(bio.avatarUrl)
            }
            if (liveSnapshotUrl.isNotBlank()) {
                add(liveSnapshotUrl)
            }
            add("https://thumb.live.mmcdn.com/riw/$cleanUser.jpg")
        }.distinct()

        for (candidate in candidateUrls) {
            try {
                val reqBuilder = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", PlayerFactory.DEFAULT_UA)

                if (candidate.contains("chaturbate.com") || candidate.contains("mmcdn.com")) {
                    reqBuilder.header("Referer", "$BASE_URL/$cleanUser/")
                } else if (candidate.contains("cum.st")) {
                    reqBuilder.header("Referer", "https://cum.st/")
                } else if (candidate.contains("cdninstagram.com") || candidate.contains("fbcdn.net")) {
                    reqBuilder.header("Referer", "https://www.instagram.com/")
                }

                val bytes = NetworkClient.apiClient.newCall(reqBuilder.get().build()).execute().use { res ->
                    if (!res.isSuccessful) null else res.body?.bytes()
                }
                if (bytes != null) {
                    val isRiwPlaceholder = candidate.contains("thumb.live.mmcdn.com") && bytes.size in 4300..4500
                    if (!isRiwPlaceholder && bytes.size > 1200) {
                        localFile.writeBytes(bytes)
                        val finalBio = if (socialAvatarUrl != null && bio != null) {
                            bio.copy(avatarUrl = Uri.fromFile(localFile).toString())
                        } else bio
                        return@withContext Uri.fromFile(localFile).toString() to finalBio
                    }
                }
            } catch (_: Exception) {}
        }

        if (localFile.exists() && localFile.length() > 1200L) {
            return@withContext Uri.fromFile(localFile).toString() to bio
        }

        val fallbackUrl = socialAvatarUrl ?: bio?.avatarUrl?.takeIf { it.isNotBlank() } ?: liveSnapshotUrl
        return@withContext fallbackUrl to bio
    }

    enum class RoomLiveStatus {
        ONLINE_PUBLIC,
        OFFLINE_OR_PRIVATE,
        INDETERMINATE
    }

    suspend fun checkRoomLiveStatus(username: String): RoomLiveStatus = withContext(Dispatchers.IO) {
        try {
            val cleanUser = username.trim().removePrefix("@").trim('/')
            if (cleanUser.isEmpty()) return@withContext RoomLiveStatus.OFFLINE_OR_PRIVATE

            val formBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("room_slug", cleanUser)
                .addFormDataPart("bandwidth", "high")
                .build()

            NetworkClient.seedCookie(BASE_URL, "agreeterms", "1", "chaturbate.com")

            val request = Request.Builder()
                .url(EDGE_HLS_API)
                .header("User-Agent", PlayerFactory.DEFAULT_UA)
                .header("Accept", "application/json")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", "$BASE_URL/$cleanUser/")
                .header("Origin", BASE_URL)
                .post(formBody)
                .build()

            val (code, jsonStr) = NetworkClient.apiClient.newCall(request).execute().use { res ->
                val body = res.body?.string().orEmpty()
                res.code to body
            }
            if (code !in 200..299) {
                return@withContext if (code == 404) RoomLiveStatus.OFFLINE_OR_PRIVATE else RoomLiveStatus.INDETERMINATE
            }
            if (jsonStr.isBlank()) return@withContext RoomLiveStatus.INDETERMINATE
            val root = JSONObject(jsonStr)
            val success = root.optBoolean("success", false)
            val roomStatus = root.optString("room_status", "").trim().lowercase(Locale.US)
            when {
                success && roomStatus == "public" -> RoomLiveStatus.ONLINE_PUBLIC
                roomStatus.isNotEmpty() -> RoomLiveStatus.OFFLINE_OR_PRIVATE
                root.has("success") && !success -> RoomLiveStatus.OFFLINE_OR_PRIVATE
                else -> RoomLiveStatus.INDETERMINATE
            }
        } catch (_: Exception) {
            RoomLiveStatus.INDETERMINATE
        }
    }

    suspend fun checkRoomOnlineStatus(username: String): Boolean {
        return checkRoomLiveStatus(username) == RoomLiveStatus.ONLINE_PUBLIC
    }

    suspend fun resolveRoomStream(
        username: String,
        cacheDir: File,
        onProgressUpdate: ((String) -> Unit)? = null
    ): ResolvedVideo = withContext(Dispatchers.IO) {
        val cleanUser = username.trim().removePrefix("@").trim('/')
        if (cleanUser.isEmpty()) {
            throw Exception("Invalid Chaturbate room username")
        }

        onProgressUpdate?.invoke("Connecting to @$cleanUser live room...")

        val formBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("room_slug", cleanUser)
            .addFormDataPart("bandwidth", "high")
            .build()

        val refererUrl = "$BASE_URL/$cleanUser/"
        val streamHeaders = mapOf(
            "User-Agent" to PlayerFactory.DEFAULT_UA,
            "Referer" to refererUrl,
            "Origin" to BASE_URL
        )

        NetworkClient.seedCookie(BASE_URL, "agreeterms", "1", "chaturbate.com")

        val request = Request.Builder()
            .url(EDGE_HLS_API)
            .header("User-Agent", PlayerFactory.DEFAULT_UA)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", refererUrl)
            .header("Origin", BASE_URL)
            .post(formBody)
            .build()

        val jsonStr = NetworkClient.apiClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw Exception("Failed to fetch live stream token (HTTP ${response.code})")
            }
            response.body?.string().orEmpty()
        }

        if (jsonStr.isBlank()) {
            throw Exception("Empty response from Chaturbate live server")
        }

        val root = JSONObject(jsonStr)
        val success = root.optBoolean("success", false)
        val roomStatus = root.optString("room_status", "offline")
        val masterUrl = root.optString("url", "").trim()

        if (!success || masterUrl.isEmpty()) {
            val statusMessage = when (roomStatus.lowercase()) {
                "private" -> "@$cleanUser is currently in a Private Show."
                "away" -> "@$cleanUser is currently away."
                "hidden" -> "@$cleanUser's stream is currently hidden."
                "password" -> "@$cleanUser's room is password-protected."
                else -> "@$cleanUser is currently $roomStatus."
            }
            throw Exception(statusMessage)
        }

        onProgressUpdate?.invoke("Preparing live HLS quality tiers...")

        val parsedQualities = fetchAndBuildSessionManifests(
            cleanUser = cleanUser,
            masterUrl = masterUrl,
            headers = streamHeaders,
            cacheDir = cacheDir
        )

        ResolvedVideo(
            title = "@$cleanUser (LIVE)",
            qualities = parsedQualities,
            subtitles = emptyList(),
            headers = streamHeaders
        )
    }

    private fun fetchAndBuildSessionManifests(
        cleanUser: String,
        masterUrl: String,
        headers: Map<String, String>,
        cacheDir: File
    ): List<StreamQuality> {
        val parsedUri = Uri.parse(masterUrl)
        val origin = "${parsedUri.scheme ?: "https"}://${parsedUri.authority}"

        val reqBuilder = Request.Builder().url(masterUrl).get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }

        val playlistText = NetworkClient.apiClient.newCall(reqBuilder.build()).execute().use { res ->
            if (!res.isSuccessful) {
                throw Exception("Live edge server returned HTTP ${res.code}")
            }
            res.body?.string().orEmpty()
        }

        if (!playlistText.contains("#EXTM3U")) {
            throw Exception("Invalid live HLS manifest received")
        }

        data class HlsVariant(
            val width: Int,
            val height: Int,
            val bandwidth: Long,
            val frameRate: Double,
            val label: String
        )

        val variants = mutableListOf<HlsVariant>()
        for (match in streamInfRegex.findAll(playlistText)) {
            val attrs = match.groupValues[1].trim()

            val resMatch = resolutionAttrRegex.find(attrs) ?: continue
            val w = resMatch.groupValues[1].toIntOrNull() ?: continue
            val h = resMatch.groupValues[2].toIntOrNull() ?: continue
            val bw = bandwidthAttrRegex.find(attrs)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val fps = frameRateAttrRegex.find(attrs)?.groupValues?.get(1)?.toDoubleOrNull() ?: 30.0

            val normalizedHeight = when {
                h >= 2160 || w >= 3840 -> 2160
                h >= 1440 || w >= 2560 -> 1440
                h >= 1080 || w >= 1920 -> 1080
                h >= 720 || w >= 1280 -> 720
                h >= 540 || w >= 960 -> 540
                h >= 480 || w >= 854 -> 480
                h >= 360 || w >= 640 -> 360
                else -> h
            }

            val label = if (normalizedHeight == 1080 && fps >= 47.5) {
                "1080p 48fps"
            } else {
                "${normalizedHeight}p"
            }

            variants.add(
                HlsVariant(
                    width = w,
                    height = h,
                    bandwidth = bw,
                    frameRate = fps,
                    label = label
                )
            )
        }

        val sortedUnique = variants
            .sortedWith(compareByDescending<HlsVariant> { it.height }.thenByDescending { it.bandwidth })
            .distinctBy { it.label }

        val safeUser = cleanUser.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val ts = System.currentTimeMillis()

        try {
            cacheDir.listFiles()?.forEach { f ->
                if (f.isFile && f.name.startsWith("cb_live_")) {
                    f.delete()
                }
            }
        } catch (_: Exception) {}

        val fullAbsoluteManifest = playlistText.lineSequence()
            .map { line ->
                val trimmed = line.trim()
                when {
                    trimmed.startsWith("/") -> "$origin$trimmed"
                    else -> trimmed.replace(relativeUriAttrRegex) { match ->
                        "URI=\"$origin${match.groupValues[1]}\""
                    }
                }
            }
            .joinToString("\n")

        val masterFile = File(cacheDir, "cb_live_${safeUser}_master_$ts.m3u8")
        masterFile.writeText(fullAbsoluteManifest, Charsets.UTF_8)
        val masterFileUri = Uri.fromFile(masterFile).toString()

        if (sortedUnique.isNotEmpty()) {
            val preferredDefaultIdx = sortedUnique.indexOfFirst { it.label == "1080p" }
                .takeIf { it >= 0 }
                ?: sortedUnique.indexOfFirst { it.height == 1080 || it.label.startsWith("1080p") }
                    .takeIf { it >= 0 }
                ?: 0

            return sortedUnique.mapIndexed { idx, variant ->
                StreamQuality(
                    quality = variant.label,
                    url = "$masterFileUri#res=${variant.width}x${variant.height}",
                    format = "HLS",
                    headers = headers,
                    isDefault = idx == preferredDefaultIdx
                )
            }
        }

        return listOf(
            StreamQuality(
                quality = "1080p",
                url = masterFileUri,
                format = "HLS",
                headers = headers,
                isDefault = true
            )
        )
    }

    private fun decodeHtmlEntities(input: String): String {
        if (!input.contains("&")) return input
        return input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
    }
}
