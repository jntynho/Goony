package com.example.network

import android.util.Log
import org.json.JSONObject
import java.net.URLEncoder

data class OnlyhavenCreator(
    val id: String,
    val name: String,
    val displayName: String,
    val service: String,
    val profileUrl: String,
    val avatarUrl: String,
    val headerUrl: String,
    val postCount: Int = 0,
    val videoCount: Int = 0,
    val imageCount: Int = 0,
    val savedAt: Long = System.currentTimeMillis(),
    val gender: String = ""
)

typealias OnlyhavenModel = OnlyhavenCreator

data class OnlyhavenMediaItem(
    val id: String,
    val sha256: String,
    val kind: String, // "image", "gif", or "video"
    val mimeType: String,
    val originalFilename: String,
    val width: Int,
    val height: Int,
    val durationMs: Long?,
    val thumbnailUrl: String,
    val originalUrl: String,
    val postCaption: String? = null,
    val postId: String = "",
    val postAttachments: List<OnlyhavenMediaItem> = emptyList()
) {
    val isMultiMedia: Boolean get() = postAttachments.size > 1
    val totalAttachmentsCount: Int get() = if (postAttachments.isNotEmpty()) postAttachments.size else 1
}

data class OnlyhavenSavedPost(
    val id: String,
    val mediaItem: OnlyhavenMediaItem,
    val creatorId: String = "",
    val creatorName: String = "",
    val creatorDisplayName: String = "",
    val creatorService: String = "",
    val creatorAvatarUrl: String = "",
    val savedAt: Long = System.currentTimeMillis()
)

data class OnlyhavenPopularPost(
    val mediaItem: OnlyhavenMediaItem,
    val creator: OnlyhavenCreator,
    val score: Int = 0,
    val bookmarked: Int = 0,
    val publishedAt: Long = 0L
)

data class OnlyhavenPopularPostsPage(
    val posts: List<OnlyhavenPopularPost>,
    val total: Int = 0,
    val uncapped: Int = 0,
    val period: String = "day",
    val date: String = "",
    val minDate: String? = null,
    val maxDate: String? = null
)

enum class OnlyhavenSortMode(val apiValue: String, val displayName: String) {
    POPULARITY("bookmarked", "Popularity"),
    DATE_INDEXED("indexed", "Date Indexed"),
    DATE_UPDATED("updated", "Date Updated"),
    ALPHABETICAL("name", "Alphabetical"),
    BY_SERVICE("service", "By Service"),
    DM_COUNT("dm_count", "DM Count"),
    POST_COUNT("post_count", "Post Count")
}

enum class OnlyhavenCreatorPostSortMode(val apiValue: String, val displayName: String) {
    BEST_MATCH("relevance", "Best match"),
    MOST_RECENT("recent", "Most recent"),
    OLDEST("oldest", "Oldest"),
    IMPORT_DATE("imported", "Import date"),
    MOST_POPULAR("popular", "Most popular"),
    MOST_ATTACHMENTS("attachments", "Most attachments"),
    VIDEO_LENGTH("videos", "Video length")
}

enum class OnlyhavenDisplayMode(val apiValue: String, val displayName: String) {
    COLLAGES("collages", "Collages"),
    SEPARATE("separate", "Separate")
}

enum class OnlyhavenPopularPeriod(val apiValue: String, val displayName: String) {
    DAY("day", "Day (Today)"),
    WEEK("week", "Week"),
    MONTH("month", "Month")
}

enum class OnlyhavenServiceFilter(val apiValue: String, val displayName: String) {
    ALL("", "All"),
    ONLYFANS("onlyfans", "OnlyFans"),
    FANSLY("fansly", "Fansly"),
    PATREON("patreon", "Patreon")
}

enum class OnlyhavenPostTypeFilter(val apiValue: String, val displayName: String) {
    ALL("all", "All"),
    PHOTOS("photos", "Photos"),
    VIDEOS("videos", "Videos")
}

object OnlyhavenScraper {
    private const val TAG = "OnlyhavenScraper"
    private const val API_BASE = "https://cum.st/api/v1/creators"
    private const val POSTS_API = "https://cum.st/api/v1/posts"
    private const val POPULAR_POSTS_API = "https://cum.st/api/v1/posts/popular"
    private const val WEB_BASE = "https://cum.st"
    private const val IMG_BASE = "https://img.cum.st"
    private const val MEDIA_BASE = "https://cdn.cum.st/media"
    const val DEFAULT_GENDER = "woman"

    internal fun buildCreatorsUrl(
        page: Int = 1,
        limit: Int = 50,
        query: String = "",
        sort: String = "bookmarked",
        gender: String = DEFAULT_GENDER
    ): String {
        val cleanQuery = query.trim()
        val offset = (page - 1).coerceAtLeast(0) * limit
        val urlBuilder = StringBuilder(API_BASE)
        urlBuilder.append("?o=").append(offset)
        urlBuilder.append("&n=").append(limit)
        val cleanGender = gender.trim().lowercase()
        if (cleanGender.isNotEmpty() && cleanGender != "all") {
            urlBuilder.append("&gender=").append(URLEncoder.encode(cleanGender, "UTF-8"))
        }
        if (sort.isNotBlank()) {
            urlBuilder.append("&sort=").append(URLEncoder.encode(sort.trim(), "UTF-8"))
        }
        if (cleanQuery.isNotEmpty()) {
            urlBuilder.append("&q=").append(URLEncoder.encode(cleanQuery, "UTF-8"))
        }
        return urlBuilder.toString()
    }

    internal fun buildCreatorPostsUrl(
        service: String,
        creatorId: String,
        page: Int = 1,
        limit: Int = 40,
        sort: String = OnlyhavenCreatorPostSortMode.MOST_RECENT.apiValue
    ): String {
        val offset = (page - 1).coerceAtLeast(0) * limit
        val cleanService = service.trim().lowercase().ifEmpty { "onlyfans" }
        val cleanId = creatorId.trim()
        val cleanSort = sort.trim().ifEmpty { OnlyhavenCreatorPostSortMode.MOST_RECENT.apiValue }
        return "$WEB_BASE/api/v1/$cleanService/user/$cleanId/posts?o=$offset&n=$limit&compact=1&sort=${URLEncoder.encode(cleanSort, "UTF-8")}"
    }

    internal fun buildPopularPostsUrl(
        page: Int = 1,
        limit: Int = 40,
        period: OnlyhavenPopularPeriod = OnlyhavenPopularPeriod.DAY,
        service: OnlyhavenServiceFilter = OnlyhavenServiceFilter.ALL,
        type: OnlyhavenPostTypeFilter = OnlyhavenPostTypeFilter.ALL,
        date: String = "",
        gender: String = DEFAULT_GENDER
    ): String {
        val offset = (page - 1).coerceAtLeast(0) * limit
        val urlBuilder = StringBuilder(POPULAR_POSTS_API)
        urlBuilder.append("?o=").append(offset)
        urlBuilder.append("&n=").append(limit)
        urlBuilder.append("&compact=1")
        urlBuilder.append("&period=").append(URLEncoder.encode(period.apiValue, "UTF-8"))
        val cleanDate = date.trim()
        if (cleanDate.isNotEmpty()) {
            urlBuilder.append("&date=").append(URLEncoder.encode(cleanDate, "UTF-8"))
        }
        val cleanGender = gender.trim().lowercase()
        if (cleanGender.isNotEmpty() && cleanGender != "all") {
            urlBuilder.append("&gender=").append(URLEncoder.encode(cleanGender, "UTF-8"))
        }
        if (service != OnlyhavenServiceFilter.ALL && service.apiValue.isNotBlank()) {
            urlBuilder.append("&service=").append(URLEncoder.encode(service.apiValue, "UTF-8"))
        }
        if (type != OnlyhavenPostTypeFilter.ALL && type.apiValue.isNotBlank()) {
            urlBuilder.append("&type=").append(URLEncoder.encode(type.apiValue, "UTF-8"))
        }
        return urlBuilder.toString()
    }

    suspend fun getModels(
        page: Int = 1,
        query: String = "",
        sort: String = "bookmarked",
        gender: String = DEFAULT_GENDER
    ): List<OnlyhavenModel> = getCreators(page = page, query = query, sort = sort, gender = gender)

    suspend fun getModelMedia(
        service: String = "onlyfans",
        modelId: String = "",
        modelName: String = "",
        page: Int = 1,
        limit: Int = 40,
        sort: String = OnlyhavenCreatorPostSortMode.MOST_RECENT.apiValue
    ): List<OnlyhavenMediaItem> = getCreatorMedia(
        service = service,
        creatorId = modelId,
        creatorName = modelName,
        page = page,
        limit = limit,
        sort = sort
    )

    suspend fun getCreators(
        page: Int = 1,
        query: String = "",
        sort: String = "bookmarked",
        gender: String = DEFAULT_GENDER
    ): List<OnlyhavenCreator> {
        val creators = mutableListOf<OnlyhavenCreator>()

        try {
            val requestUrl = buildCreatorsUrl(
                page = page,
                limit = 50,
                query = query,
                sort = sort,
                gender = gender
            )
            Log.d(TAG, "Fetching Onlyhaven API: $requestUrl")

            val referer = if (gender.equals(DEFAULT_GENDER, ignoreCase = true)) {
                "$WEB_BASE/creators?cgender=woman"
            } else {
                "$WEB_BASE/creators"
            }
            val headers = mapOf(
                "Accept" to "application/json",
                "Referer" to referer
            )

            val jsonStr = NetworkClient.getHtml(requestUrl, headers)
            if (jsonStr.isEmpty()) return emptyList()

            val jsonObject = JSONObject(jsonStr)
            val creatorsArray = jsonObject.optJSONArray("creators") ?: return emptyList()

            for (i in 0 until creatorsArray.length()) {
                val item = creatorsArray.getJSONObject(i)
                val id = item.optString("id", "")
                val name = item.optString("name", "")
                val displayName = item.optString("displayName", name).ifEmpty { name }
                val service = item.optString("service", "onlyfans")
                val updated = item.optLong("updated", 0L)
                val postCount = item.optInt("postCount", 0)
                val videoCount = item.optInt("videoCount", 0)
                val imageCount = item.optInt("imageCount", 0)
                val itemGender = item.optString("gender", "")

                val profileUrl = "$WEB_BASE/creators/$service/$id?display=collages"
                val avatarUrl = if (updated > 0) {
                    "$IMG_BASE/creator/$service/$id/avatar.webp?v=$updated"
                } else {
                    "$IMG_BASE/creator/$service/$id/avatar.webp"
                }
                val headerUrl = if (updated > 0) {
                    "$IMG_BASE/creator/$service/$id/header.webp?v=$updated"
                } else {
                    "$IMG_BASE/creator/$service/$id/header.webp"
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
                        postCount = postCount,
                        videoCount = videoCount,
                        imageCount = imageCount,
                        gender = itemGender
                    )
                )
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Error fetching Onlyhaven creators", e)
        }

        return creators
    }

    suspend fun getCreatorMedia(
        service: String = "onlyfans",
        creatorId: String = "",
        creatorName: String = "",
        page: Int = 1,
        limit: Int = 40,
        sort: String = OnlyhavenCreatorPostSortMode.MOST_RECENT.apiValue
    ): List<OnlyhavenMediaItem> {
        val items = mutableListOf<OnlyhavenMediaItem>()
        val offset = (page - 1).coerceAtLeast(0) * limit
        val cleanId = creatorId.trim()
        val cleanName = creatorName.trim()
        val cleanSort = sort.trim().ifEmpty { OnlyhavenCreatorPostSortMode.MOST_RECENT.apiValue }

        try {
            // 1. Direct creator posts endpoint /api/v1/{service}/user/{id}/posts
            val directUrl = if (cleanId.isNotEmpty()) {
                buildCreatorPostsUrl(
                    service = service,
                    creatorId = cleanId,
                    page = page,
                    limit = limit,
                    sort = cleanSort
                )
            } else null

            var jsonStr = ""
            val headers = mapOf(
                "Accept" to "application/json",
                "Referer" to "$WEB_BASE/creators"
            )

            if (directUrl != null) {
                Log.d(TAG, "Fetching creator posts by ID: $directUrl")
                jsonStr = try {
                    NetworkClient.getHtml(directUrl, headers)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    Log.w(TAG, "Direct creator posts call failed: ${e.message}, falling back to query search")
                    ""
                }
            }

            // 2. Fallback attempt: search by query
            if (jsonStr.isEmpty() && cleanName.isNotEmpty()) {
                val searchUrl = "$POSTS_API?q=${URLEncoder.encode(cleanName, "UTF-8")}&o=$offset&n=$limit&compact=1&sort=${URLEncoder.encode(cleanSort, "UTF-8")}"
                Log.d(TAG, "Fetching creator posts fallback: $searchUrl")
                jsonStr = try {
                    NetworkClient.getHtml(searchUrl, headers)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    Log.e(TAG, "Fallback search also failed: ${e.message}")
                    ""
                }
            }

            if (jsonStr.isEmpty()) return emptyList()

            val jsonObject = JSONObject(jsonStr)
            val postsArray = jsonObject.optJSONArray("posts") ?: return emptyList()

            for (i in 0 until postsArray.length()) {
                val post = postsArray.getJSONObject(i)
                parsePostObject(post)?.let { items.add(it) }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Error fetching creator media items", e)
        }
        return items
    }

    suspend fun getPopularPosts(
        page: Int = 1,
        limit: Int = 40,
        period: OnlyhavenPopularPeriod = OnlyhavenPopularPeriod.DAY,
        service: OnlyhavenServiceFilter = OnlyhavenServiceFilter.ALL,
        type: OnlyhavenPostTypeFilter = OnlyhavenPostTypeFilter.ALL,
        date: String = "",
        gender: String = DEFAULT_GENDER
    ): OnlyhavenPopularPostsPage {
        try {
            val requestUrl = buildPopularPostsUrl(
                page = page,
                limit = limit,
                period = period,
                service = service,
                type = type,
                date = date,
                gender = gender
            )
            Log.d(TAG, "Fetching Onlyhaven Popular Posts API: $requestUrl")

            val headers = mapOf(
                "Accept" to "application/json",
                "Referer" to "$WEB_BASE/posts/popular"
            )

            val jsonStr = NetworkClient.getHtml(requestUrl, headers)
            if (jsonStr.isEmpty()) {
                return OnlyhavenPopularPostsPage(posts = emptyList(), period = period.apiValue, date = date)
            }

            return parsePopularPostsResponse(jsonStr, period.apiValue, date)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Error fetching Onlyhaven popular posts", e)
            throw e
        }
    }

    internal fun parsePopularPostsResponse(
        jsonStr: String,
        fallbackPeriod: String = "day",
        fallbackDate: String = ""
    ): OnlyhavenPopularPostsPage {
        val jsonObject = JSONObject(jsonStr)
        val postsArray = jsonObject.optJSONArray("posts")
        val parsedPosts = mutableListOf<OnlyhavenPopularPost>()

        if (postsArray != null) {
            for (i in 0 until postsArray.length()) {
                val post = postsArray.getJSONObject(i)
                val mediaItem = parsePostObject(post) ?: continue
                val postService = post.optString("service", "onlyfans").ifBlank { "onlyfans" }
                val postCreatorId = post.optString("creatorId", "")
                val postCreatorName = post.optString("creatorName", "").ifBlank { postCreatorId }
                val score = post.optInt("score", 0)
                val bookmarked = post.optInt("bookmarked", 0)
                val publishedAt = post.optLong("published", 0L)

                val creator = OnlyhavenCreator(
                    id = postCreatorId,
                    name = postCreatorName,
                    displayName = postCreatorName,
                    service = postService,
                    profileUrl = "$WEB_BASE/creators/$postService/$postCreatorId?display=collages",
                    avatarUrl = if (postCreatorId.isNotEmpty()) "$IMG_BASE/creator/$postService/$postCreatorId/avatar.webp" else "",
                    headerUrl = if (postCreatorId.isNotEmpty()) "$IMG_BASE/creator/$postService/$postCreatorId/header.webp" else "",
                    gender = DEFAULT_GENDER
                )

                parsedPosts.add(
                    OnlyhavenPopularPost(
                        mediaItem = mediaItem,
                        creator = creator,
                        score = score,
                        bookmarked = bookmarked,
                        publishedAt = publishedAt
                    )
                )
            }
        }

        val boundsObj = jsonObject.optJSONObject("bounds")
        return OnlyhavenPopularPostsPage(
            posts = parsedPosts,
            total = jsonObject.optInt("total", parsedPosts.size),
            uncapped = jsonObject.optInt("uncapped", parsedPosts.size),
            period = jsonObject.optString("period", fallbackPeriod).ifBlank { fallbackPeriod },
            date = jsonObject.optString("date", fallbackDate).ifBlank { fallbackDate },
            minDate = boundsObj?.optString("min", "")?.takeIf { it.isNotBlank() },
            maxDate = boundsObj?.optString("max", "")?.takeIf { it.isNotBlank() }
        )
    }

    internal fun parsePostObject(post: JSONObject): OnlyhavenMediaItem? {
        val postId = post.optString("id", "")
        val caption = post.optString("captionText", "").takeIf { it.isNotBlank() }
        val attachments = post.optJSONArray("attachments") ?: return null
        val postMediaList = mutableListOf<OnlyhavenMediaItem>()

        for (j in 0 until attachments.length()) {
            val att = attachments.getJSONObject(j)
            val isLocked = att.optBoolean("locked", false)
            if (isLocked) continue

            val sha256 = att.optString("sha256", "")
            if (sha256.isEmpty() || sha256 == "null") continue

            val attId = att.optString("id", "").ifEmpty { "${postId}_$j" }
            val kind = att.optString("kind", "image")
            val mimeType = att.optString("mimeType", if (kind == "video") "video/mp4" else "image/jpeg")
            val originalFilename = att.optString("originalFilename", "")
            val width = att.optInt("width", 0)
            val height = att.optInt("height", 0)
            val durationMs = if (att.has("durationMs") && !att.isNull("durationMs")) att.optLong("durationMs") else null

            val thumbUrl = "$IMG_BASE/thumbnail/$sha256/preview.webp"
            val ext = when {
                mimeType.contains("png", ignoreCase = true) || originalFilename.endsWith(".png", ignoreCase = true) -> "png"
                mimeType.contains("webp", ignoreCase = true) || originalFilename.endsWith(".webp", ignoreCase = true) -> "webp"
                mimeType.contains("gif", ignoreCase = true) || originalFilename.endsWith(".gif", ignoreCase = true) -> "gif"
                else -> "jpg"
            }
            val variantName = if (att.has("variants") && !att.isNull("variants")) {
                val varArr = att.optJSONArray("variants")
                if (varArr != null && varArr.length() > 0) {
                    varArr.getJSONObject(0).optString("name", "")
                } else ""
            } else ""

            val origUrl = if (variantName.isNotBlank()) {
                "$MEDIA_BASE/$sha256/$variantName"
            } else if (kind == "video") {
                "$MEDIA_BASE/$sha256/original.mp4"
            } else {
                "$MEDIA_BASE/$sha256/original.$ext"
            }

            postMediaList.add(
                OnlyhavenMediaItem(
                    id = attId,
                    sha256 = sha256,
                    kind = kind,
                    mimeType = mimeType,
                    originalFilename = originalFilename,
                    width = width,
                    height = height,
                    durationMs = durationMs,
                    thumbnailUrl = thumbUrl,
                    originalUrl = origUrl,
                    postCaption = caption,
                    postId = postId
                )
            )
        }

        if (postMediaList.isEmpty()) return null
        val cover = postMediaList.first()
        return cover.copy(postAttachments = postMediaList)
    }
}
