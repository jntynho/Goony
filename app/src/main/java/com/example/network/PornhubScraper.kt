package com.example.network

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.net.URLEncoder

enum class PornhubSortOption(
    val displayName: String,
    val feedOrderParam: String,
    val searchOrderParam: String,
    val supportsTimeFilter: Boolean = false
) {
    HOTTEST("Hottest", "ht", "ht", supportsTimeFilter = false),
    MOST_VIEWED("Most Viewed", "mv", "mv", supportsTimeFilter = true),
    TOP_RATED("Top Rated", "tr", "tr", supportsTimeFilter = true),
    NEWEST("Newest", "cm", "mr", supportsTimeFilter = false),
    LONGEST("Longest", "lg", "lg", supportsTimeFilter = false)
}

enum class PornhubTimeFilter(
    val displayName: String,
    val apiParam: String
) {
    DAILY("Today", "d"),
    WEEKLY("This Week", "w"),
    MONTHLY("This Month", "m"),
    ALL_TIME("All Time", "a")
}

enum class PornhubProfileSort(
    val displayName: String,
    val orderParam: String,
    val fallbackSearchSort: PornhubSortOption
) {
    MOST_RECENT("Newest", "mr", PornhubSortOption.NEWEST),
    MOST_VIEWED("Most Viewed", "mv", PornhubSortOption.MOST_VIEWED),
    TOP_RATED("Top Rated", "tr", PornhubSortOption.TOP_RATED),
    LONGEST("Longest", "lg", PornhubSortOption.LONGEST)
}

data class PornhubPerformerChip(
    val name: String,
    val profileUrl: String? = null,
    val avatarUrl: String? = null
)

data class PornhubProfileDetails(
    val name: String,
    val handleOrType: String = "PORNSTAR",
    val profileUrl: String,
    val avatarUrl: String = "",
    val coverUrl: String = "",
    val rank: String = "",
    val views: String = "",
    val subscribers: String = "",
    val videosCount: String = "",
    val bio: String = ""
)

data class PornhubSearchSuggestions(
    val queries: List<String> = emptyList(),
    val performers: List<Pair<String, String>> = emptyList() // Pair(DisplayName, ProfileUrl)
) {
    val isEmpty: Boolean get() = queries.isEmpty() && performers.isEmpty()
}

data class PornhubPerformerSearchResult(
    val name: String,
    val profileUrl: String,
    val avatarUrl: String = "",
    val badgeType: String = "Pornstar",
    val videosCount: String = "",
    val rank: String = ""
)

data class CustomPornhubCatalogue(
    val id: String,
    val modelName: String,
    val profileUrl: String,
    val avatarUrl: String = "",
    val badgeType: String = "Pornstar",
    val addedAt: Long = System.currentTimeMillis()
)

data class PornhubVideoItem(
    val id: String, // viewkey
    val title: String,
    val videoUrl: String,
    val coverUrl: String,
    val fallbackCoverUrl: String? = null,
    val previewVideoUrl: String? = null,
    val duration: String = "",
    val views: String = "",
    val rating: String = "",
    val uploadDateText: String = "",
    val uploadDateMillis: Long? = null,
    val formattedDate: String = "",
    val studioName: String = "PornHub",
    val uploaderName: String = "PornHub",
    val uploaderUrl: String? = null,
    val performers: List<PornhubPerformerChip> = emptyList(),
    val isMetadataEnriched: Boolean = false
)

data class PornhubFeedPage(
    val items: List<PornhubVideoItem>,
    val hasNextPage: Boolean,
    val pageTitle: String? = null,
    val profileDetails: PornhubProfileDetails? = null
)

object PornhubScraper {
    private const val TAG = "PornhubScraper"
    private const val BASE_URL = "https://www.pornhub.com"
    const val PORNHUB_LANDSCAPE_LOGO_URL = "https://static.cdnlogo.com/logos/p/22/pornhub_thumb.png"
    const val CUSTOM_CATALOGUE_ID_PREFIX = "PORNHUB_MODEL:"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
    private const val AGE_COOKIES = "accessAgeDisclaimerPH=1; accessPH=1; platform=pc"

    private data class HtmlPageResponse(
        val html: String,
        val finalUrl: String
    )

    private val dateFormatter = ThreadLocal.withInitial {
        java.text.SimpleDateFormat("MMM dd, yyyy", java.util.Locale.US)
    }

    fun formatMillisToCardDate(millis: Long?): String {
        if (millis == null || millis <= 0L) return ""
        return try {
            dateFormatter.get()?.format(java.util.Date(millis)).orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    fun formatRawPornhubDate(rawDate: String?): Pair<Long?, String> {
        val clean = rawDate?.trim().orEmpty()
        if (clean.isEmpty()) return null to ""
        val millis = VideoResolvers.parsePornhubDateToMillis(clean)
        val formatted = formatMillisToCardDate(millis).ifBlank { clean }
        return millis to formatted
    }

    fun buildSlugProfileUrl(name: String, prefix: String = "/pornstar/"): String {
        val slug = name.trim()
            .lowercase()
            .replace(Regex("""[^a-z0-9\s-]"""), "")
            .replace(Regex("""\s+"""), "-")
            .trim('-')
        return if (slug.isNotEmpty()) "$BASE_URL$prefix$slug" else BASE_URL
    }

    fun extractViewKey(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        val urlMatch = Regex("""[?&]viewkey=([a-zA-Z0-9]+)""", RegexOption.IGNORE_CASE).find(trimmed)
        if (urlMatch != null) return urlMatch.groupValues[1]
        val embedMatch = Regex("""pornhub\.com/embed/([a-zA-Z0-9]+)""", RegexOption.IGNORE_CASE).find(trimmed)
        if (embedMatch != null) return embedMatch.groupValues[1]
        if (trimmed.matches(Regex("""^ph[0-9a-f]{10,16}$""", RegexOption.IGNORE_CASE)) ||
            trimmed.matches(Regex("""^[0-9a-f]{13}$""", RegexOption.IGNORE_CASE))
        ) {
            return trimmed
        }
        return null
    }

    suspend fun fetchFeed(
        sort: PornhubSortOption = PornhubSortOption.HOTTEST,
        timeFilter: PornhubTimeFilter = PornhubTimeFilter.WEEKLY,
        page: Int = 1
    ): PornhubFeedPage = withContext(Dispatchers.IO) {
        val timeParam = if (sort.supportsTimeFilter) "&t=${timeFilter.apiParam}" else ""
        val pageParam = if (page > 1) "&page=$page" else ""
        val url = "$BASE_URL/video?o=${sort.feedOrderParam}$timeParam$pageParam"
        fetchAndParseVideoListing(url)
    }

    suspend fun searchVideos(
        query: String,
        sort: PornhubSortOption = PornhubSortOption.HOTTEST,
        timeFilter: PornhubTimeFilter = PornhubTimeFilter.ALL_TIME,
        page: Int = 1
    ): PornhubFeedPage = withContext(Dispatchers.IO) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) {
            return@withContext fetchFeed(sort = sort, timeFilter = timeFilter, page = page)
        }

        // Check if query is a direct Pornhub video URL or viewkey
        val directViewKey = extractViewKey(trimmedQuery)
        if (directViewKey != null && page == 1) {
            val directVideoUrl = "$BASE_URL/view_video.php?viewkey=$directViewKey"
            val directPage = fetchDirectVideoAndRelated(directVideoUrl, directViewKey)
            if (directPage.items.isNotEmpty()) {
                return@withContext directPage
            }
        }

        val encoded = URLEncoder.encode(trimmedQuery, "UTF-8")
        val sortParam = if (sort != PornhubSortOption.HOTTEST) "&o=${sort.searchOrderParam}" else ""
        val timeParam = if (sort.supportsTimeFilter && timeFilter != PornhubTimeFilter.ALL_TIME) {
            "&t=${timeFilter.apiParam}"
        } else {
            ""
        }
        val pageParam = if (page > 1) "&page=$page" else ""
        val url = "$BASE_URL/video/search?search=$encoded$sortParam$timeParam$pageParam"
        fetchAndParseVideoListing(url)
    }

    suspend fun fetchSearchSuggestions(query: String): PornhubSearchSuggestions = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2 || extractViewKey(trimmed) != null) {
            return@withContext PornhubSearchSuggestions()
        }

        try {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val url = "$BASE_URL/video/search_autocomplete?q=$encoded&orientation=straight&pornstars=true&alt=0"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json, text/javascript, */*; q=0.01")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", "$BASE_URL/")
                .header("Cookie", AGE_COOKIES)
                .build()

            val res = NetworkClient.apiClient.newCall(req).await()
            val body = res.body?.string().orEmpty().trim()
            res.close()

            if (body.isBlank() || (!body.startsWith("{") && !body.startsWith("["))) {
                return@withContext PornhubSearchSuggestions()
            }

            val queries = mutableListOf<String>()
            val performers = mutableListOf<Pair<String, String>>()

            if (body.startsWith("{")) {
                val root = JSONObject(body)

                // 1. Parse search term queries
                val queriesArr = root.optJSONArray("queries") ?: root.optJSONArray("results")
                if (queriesArr != null) {
                    for (i in 0 until queriesArr.length()) {
                        val qItem = queriesArr.optString(i).trim().ifEmpty {
                            queriesArr.optJSONObject(i)?.optString("query")?.trim().orEmpty()
                        }
                        if (qItem.isNotBlank() && queries.size < 6 && queries.none { it.equals(qItem, ignoreCase = true) }) {
                            queries.add(Parser.unescapeEntities(qItem, false))
                        }
                    }
                }

                // 2. Parse models / pornstars / channels
                val performerArrays = listOfNotNull(
                    root.optJSONArray("models") to "/pornstar/",
                    root.optJSONArray("pornstars") to "/pornstar/",
                    root.optJSONArray("channels") to "/channels/"
                )

                for ((arr, defaultPrefix) in performerArrays) {
                    if (arr == null) continue
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val name = obj.optString("name").trim()
                            .ifEmpty { obj.optString("title").trim() }
                        val slugOrUrl = obj.optString("url").trim()
                            .ifEmpty { obj.optString("slug").trim() }
                        if (name.isNotBlank() && performers.size < 5 && performers.none { it.first.equals(name, ignoreCase = true) }) {
                            val fullProfileUrl = when {
                                slugOrUrl.startsWith("http", ignoreCase = true) -> slugOrUrl
                                slugOrUrl.startsWith("/") -> "$BASE_URL$slugOrUrl"
                                slugOrUrl.isNotBlank() -> "$BASE_URL$defaultPrefix$slugOrUrl"
                                else -> buildSlugProfileUrl(name, defaultPrefix)
                            }
                            performers.add(Parser.unescapeEntities(name, false) to fullProfileUrl)
                        }
                    }
                }
            }

            PornhubSearchSuggestions(
                queries = queries,
                performers = performers
            )
        } catch (e: Exception) {
            Log.w(TAG, "Autocomplete suggestion fetch failed: ${e.message}")
            PornhubSearchSuggestions()
        }
    }

    fun buildCustomCatalogueId(modelName: String, profileUrl: String?): String {
        val urlSegment = profileUrl
            ?.substringBefore('?')
            ?.trimEnd('/')
            ?.substringAfterLast('/')
            ?.lowercase()
            ?.replace(Regex("""[^a-z0-9_-]"""), "")
            ?.takeIf { it.isNotBlank() }
        val nameSlug = modelName.trim()
            .lowercase()
            .replace(Regex("""[^a-z0-9]+"""), "_")
            .trim('_')
            .ifBlank { "model" }
        return "$CUSTOM_CATALOGUE_ID_PREFIX${urlSegment ?: nameSlug}"
    }

    private fun normalizePerformerLookupKey(name: String, profileUrl: String): String {
        val urlSlug = profileUrl.substringBefore('?')
            .trimEnd('/')
            .substringAfterLast('/')
            .lowercase()
            .replace(Regex("""[^a-z0-9]+"""), "")
        if (urlSlug.isNotBlank()) return urlSlug
        return name.lowercase().replace(Regex("""[^a-z0-9]+"""), "")
    }

    private fun inferBadgeLabel(profileUrl: String): String {
        val lower = profileUrl.lowercase()
        return when {
            lower.contains("/channels/") -> "Channel"
            lower.contains("/model/") -> "Model"
            lower.contains("/user") -> "Creator"
            else -> "Pornstar"
        }
    }

    suspend fun searchPerformers(query: String): List<PornhubPerformerSearchResult> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()

        // Direct profile URL support
        if (trimmed.contains("pornhub.com/", ignoreCase = true) &&
            (trimmed.contains("/pornstar/", ignoreCase = true) ||
                trimmed.contains("/model/", ignoreCase = true) ||
                trimmed.contains("/channels/", ignoreCase = true) ||
                trimmed.contains("/user", ignoreCase = true))
        ) {
            val cleanUrl = trimmed.substringBefore('?').trimEnd('/')
            runCatching {
                val pageResp = requestHtmlWithUrl(cleanUrl)
                if (pageResp.html.isNotBlank() && !isRedirectedToGenericDirectory(pageResp.finalUrl)) {
                    val doc = Jsoup.parse(pageResp.html, BASE_URL)
                    val details = parseProfileDetailsFromDoc(
                        doc = doc,
                        fallbackName = cleanUrl.substringAfterLast('/').replace("-", " "),
                        profileUrl = pageResp.finalUrl.substringBefore('?')
                    )
                    return@withContext listOf(
                        PornhubPerformerSearchResult(
                            name = details.name,
                            profileUrl = details.profileUrl,
                            avatarUrl = details.avatarUrl,
                            badgeType = inferBadgeLabel(details.profileUrl),
                            videosCount = details.videosCount,
                            rank = details.rank
                        )
                    )
                }
            }
        }

        coroutineScope {
            val directoryDeferred = async {
                runCatching { fetchPerformerDirectorySearch(trimmed) }.getOrDefault(emptyList())
            }
            val suggestionsDeferred = async {
                runCatching { fetchSearchSuggestions(trimmed) }.getOrDefault(PornhubSearchSuggestions())
            }

            val directoryResults = directoryDeferred.await()
            val suggestionResults = suggestionsDeferred.await()

            val merged = LinkedHashMap<String, PornhubPerformerSearchResult>()
            for (item in directoryResults) {
                val key = normalizePerformerLookupKey(item.name, item.profileUrl)
                if (key.isNotBlank() && !merged.containsKey(key)) {
                    merged[key] = item
                }
            }

            for ((sugName, sugUrl) in suggestionResults.performers) {
                val key = normalizePerformerLookupKey(sugName, sugUrl)
                if (key.isBlank()) continue
                val existing = merged[key]
                if (existing == null) {
                    merged[key] = PornhubPerformerSearchResult(
                        name = sugName,
                        profileUrl = sugUrl,
                        avatarUrl = "",
                        badgeType = inferBadgeLabel(sugUrl)
                    )
                }
            }

            // Enrich top results missing avatars by parsing video search cards' thumbnail/performer fallback only if directory returned nothing
            merged.values.take(24)
        }
    }

    private suspend fun fetchPerformerDirectorySearch(query: String): List<PornhubPerformerSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val searchUrls = listOf(
            "$BASE_URL/pornstars/search?search=$encoded",
            "$BASE_URL/models/search?search=$encoded"
        )
        val collected = mutableListOf<PornhubPerformerSearchResult>()
        val seenKeys = HashSet<String>()

        for (url in searchUrls) {
            try {
                val resp = requestHtmlWithUrl(url)
                if (resp.html.isBlank()) continue
                val doc = Jsoup.parse(resp.html, BASE_URL)
                val cards = doc.select(
                    "ul#pornstarsSearchResult li, ul.pornstarList li, div.performerCard, li.performerCard, li.modelLi, ul.searchResultPornstars li, li[data-id]"
                )
                for (card in cards) {
                    val anchor = card.selectFirst(
                        "a[href*='/pornstar/'], a[href*='/model/'], a[href*='/channels/'], a[href*='/user/']"
                    ) ?: continue
                    val rawHref = anchor.attr("href").trim()
                    if (rawHref.isBlank() || rawHref.contains("search?", ignoreCase = true)) continue
                    val fullUrl = when {
                        rawHref.startsWith("http", ignoreCase = true) -> rawHref
                        rawHref.startsWith("/") -> "$BASE_URL$rawHref"
                        else -> "$BASE_URL/$rawHref"
                    }.substringBefore('?').trimEnd('/')

                    val rawName = card.selectFirst(".performerCardName, .title a, span.title, .modelName, .pornStarName")
                        ?.text()?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: anchor.attr("title").trim().takeIf { it.isNotBlank() }
                        ?: card.selectFirst("img")?.attr("alt")?.trim()?.takeIf { it.isNotBlank() }
                        ?: anchor.text().trim()
                    val cleanName = Parser.unescapeEntities(rawName, false)
                        .replace(Regex("""\s+"""), " ")
                        .trim()
                    if (cleanName.isBlank()) continue

                    val imgEl = card.selectFirst("img")
                    val avatar = listOfNotNull(
                        imgEl?.attr("data-src"),
                        imgEl?.attr("data-thumb_url"),
                        imgEl?.attr("data-mediumthumb"),
                        imgEl?.attr("src")
                    ).map { it.trim() }
                        .firstOrNull { it.isNotBlank() && !it.startsWith("data:") && !it.contains("blank.gif") }
                        .orEmpty()

                    val videosCount = card.selectFirst(".videosNumber, .videoCount, span.videos")
                        ?.text()?.trim()
                        ?.replace(Regex("""\s+"""), " ")
                        .orEmpty()
                    val rank = card.selectFirst(".rank_number, .rankNumber, .rank")
                        ?.text()?.trim()
                        .orEmpty()

                    val key = normalizePerformerLookupKey(cleanName, fullUrl)
                    if (key.isNotBlank() && seenKeys.add(key)) {
                        collected.add(
                            PornhubPerformerSearchResult(
                                name = cleanName,
                                profileUrl = fullUrl,
                                avatarUrl = avatar,
                                badgeType = inferBadgeLabel(fullUrl),
                                videosCount = videosCount,
                                rank = rank
                            )
                        )
                    }
                }
                if (collected.size >= 8) break
            } catch (e: Exception) {
                Log.w(TAG, "Performer directory search failed ($url): ${e.message}")
            }
        }
        return collected
    }

    private suspend fun resolvePerformerOfficialUrl(
        name: String,
        hintUrl: String?
    ): String {
        val cleanHint = hintUrl?.trim().orEmpty()
        if (cleanHint.isNotBlank() &&
            !cleanHint.equals(BASE_URL, ignoreCase = true) &&
            !cleanHint.equals("$BASE_URL/", ignoreCase = true) &&
            !cleanHint.contains("view_video.php", ignoreCase = true)
        ) {
            return when {
                cleanHint.startsWith("http://", ignoreCase = true) ||
                    cleanHint.startsWith("https://", ignoreCase = true) -> cleanHint
                cleanHint.startsWith("/") -> "$BASE_URL$cleanHint"
                else -> "$BASE_URL/$cleanHint"
            }.substringBefore('?').trimEnd('/')
        }

        val cleanName = name.trim()
        if (cleanName.isNotBlank() && !cleanName.equals("PornHub", ignoreCase = true)) {
            val suggestions = fetchSearchSuggestions(cleanName)
            // Require exact case-insensitive match or normalized slug match so we never pick a wrong performer
            val targetSlug = cleanName.lowercase().replace(Regex("""[^a-z0-9]+"""), "")
            val exactMatch = suggestions.performers.firstOrNull { (sugName, _) ->
                sugName.equals(cleanName, ignoreCase = true) ||
                    sugName.lowercase().replace(Regex("""[^a-z0-9]+"""), "") == targetSlug
            }
            if (exactMatch != null && exactMatch.second.isNotBlank()) {
                return exactMatch.second.substringBefore('?').trimEnd('/')
            }
        }

        return buildSlugProfileUrl(cleanName.ifBlank { "pornhub" }, "/pornstar/")
    }

    private fun isRedirectedToGenericDirectory(finalUrl: String): Boolean {
        val path = finalUrl.substringBefore('?').trimEnd('/').lowercase()
        return path == BASE_URL.lowercase() ||
            path.endsWith("/pornstars") ||
            path.endsWith("/video") ||
            path.endsWith("/categories") ||
            path.endsWith("/channels") ||
            path.endsWith("/recommended") ||
            path.endsWith("/Model")
    }

    private fun verifyProfileIdentityOnPage(
        doc: Document,
        finalUrl: String,
        targetName: String
    ): Boolean {
        if (isRedirectedToGenericDirectory(finalUrl)) return false

        val cleanTarget = targetName.trim()
        if (cleanTarget.isBlank() || cleanTarget.equals("PornHub", ignoreCase = true)) return true

        val targetNormalized = cleanTarget.lowercase().replace(Regex("""[^a-z0-9]+"""), "")
        if (targetNormalized.isEmpty()) return true

        // 1. Check URL path slug
        val urlPathLower = finalUrl.substringBefore('?').lowercase()
        val urlNormalized = urlPathLower.substringAfterLast('/').replace(Regex("""[^a-z0-9]+"""), "")
        val parentNormalized = urlPathLower.substringBeforeLast('/').substringAfterLast('/').replace(Regex("""[^a-z0-9]+"""), "")
        if (urlNormalized.contains(targetNormalized) ||
            targetNormalized.contains(urlNormalized.takeIf { it.length >= 3 } ?: "___") ||
            parentNormalized.contains(targetNormalized)
        ) {
            // Also verify it didn't land on a generic "Pornhub Pornstars" directory header
            val h1Text = doc.selectFirst("h1")?.text()?.trim().orEmpty()
            if (h1Text.equals("Pornhub Pornstars", ignoreCase = true) ||
                h1Text.equals("Pornstars", ignoreCase = true) ||
                h1Text.equals("Channels", ignoreCase = true)
            ) {
                return false
            }
            return true
        }

        // 2. Check Profile Header H1 / Title
        val headerName = doc.selectFirst(
            "h1[itemprop=name], .nameSubscribe h1, .headerProfile .title h1, .topProfileHeader h1, .profileUserName a, #channelsProfile .title h1, h1"
        )?.text()?.trim().orEmpty()
        val headerNormalized = headerName.lowercase().replace(Regex("""[^a-z0-9]+"""), "")
        return headerNormalized.contains(targetNormalized) ||
            (headerNormalized.length >= 3 && targetNormalized.contains(headerNormalized))
    }

    private fun parseProfileVideosStrictly(doc: Document): List<PornhubVideoItem> {
        val workingDoc = doc.clone()
        // Strip all global navigation mega-menus, sidebars, ads, and "recommended/related/featured" widgets
        workingDoc.select(
            "header, #header, #headerWrapper, #headerContainer, #headerMenuContainer, nav, footer, aside, " +
                ".hd-rightCol, #hd-rightColVideoPage, #recommendedVideos, .recommendedVideos, " +
                "#relatedVideosCenter, #relatedVideosVPage, .relatedVideos, .adsbytrafficjunky, " +
                ".sniperModeEngaged, .underThumb, #featuredVideos, .moreRecommendedVideos, " +
                ".streamateModels, #PornstarsAlsoLiked, .videosBeingWatched, .pornstarsRecommend"
        ).remove()

        // Test official profile containers in strict sequential order (NOT a union with ul.videos)
        val orderedProfileSelectors = listOf(
            "ul#mostRecentVideosSection li.pcVideoListItem, #mostRecentVideosSection li.pcVideoListItem",
            "ul#pornstarVideoSection li.pcVideoListItem, #pornstarVideoSection li.pcVideoListItem, .pornstarVideosVPage li.pcVideoListItem",
            "ul#claimedMostRecentVideosSection li.pcVideoListItem, #claimedMostRecentVideosSection li.pcVideoListItem",
            "ul#modelMostRecentVideosSection li.pcVideoListItem, #modelMostRecentVideosSection li.pcVideoListItem",
            "ul#showAllChanelVideos li.pcVideoListItem, #showAllChanelVideos li.pcVideoListItem, #channelsBody li.pcVideoListItem",
            "div.videoUList li.pcVideoListItem, section.videosDP li.pcVideoListItem"
        )

        val results = mutableListOf<PornhubVideoItem>()
        val seenKeys = HashSet<String>()

        for (selector in orderedProfileSelectors) {
            val elements = workingDoc.select(selector)
            if (elements.isNotEmpty()) {
                for (el in elements) {
                    val item = parseSingleVideoElement(el) ?: continue
                    if (seenKeys.add(item.id.lowercase())) {
                        results.add(item)
                    }
                }
                if (results.isNotEmpty()) {
                    return results
                }
            }
        }

        return emptyList()
    }

    private fun attachProfileActorToItems(
        items: List<PornhubVideoItem>,
        actorName: String,
        actorUrl: String,
        actorAvatar: String?
    ): List<PornhubVideoItem> {
        val cleanActor = actorName.trim()
        if (cleanActor.isBlank() || cleanActor.equals("PornHub", ignoreCase = true)) return items
        val profileChip = PornhubPerformerChip(
            name = cleanActor,
            profileUrl = actorUrl,
            avatarUrl = actorAvatar?.takeIf { it.isNotBlank() }
        )
        return items.map { item ->
            val updatedPerformers = if (item.performers.any { it.name.equals(cleanActor, ignoreCase = true) }) {
                // Move the selected profile actor to the first position so Top-Left Actor matches the profile
                val matching = item.performers.first { it.name.equals(cleanActor, ignoreCase = true) }
                val others = item.performers.filterNot { it.name.equals(cleanActor, ignoreCase = true) }
                listOf(matching.copy(profileUrl = matching.profileUrl ?: actorUrl, avatarUrl = matching.avatarUrl ?: actorAvatar)) + others
            } else {
                listOf(profileChip) + item.performers
            }
            item.copy(
                uploaderName = cleanActor,
                uploaderUrl = actorUrl,
                performers = updatedPerformers
            )
        }
    }

    private fun filterSearchItemsForActorRelevance(
        items: List<PornhubVideoItem>,
        actorName: String
    ): List<PornhubVideoItem> {
        val cleanName = actorName.trim().lowercase()
        if (cleanName.isBlank()) return items
        val tokens = cleanName.split(Regex("""\s+""")).filter { it.length >= 2 }
        if (tokens.isEmpty()) return items
        val compactSlug = cleanName.replace(Regex("""[^a-z0-9]+"""), "")

        val matched = items.filter { item ->
            val haystack = buildString {
                append(item.title.lowercase()).append(' ')
                append(item.uploaderName.lowercase()).append(' ')
                append(item.uploaderUrl.orEmpty().lowercase()).append(' ')
                item.performers.forEach { p ->
                    append(p.name.lowercase()).append(' ')
                    append(p.profileUrl.orEmpty().lowercase()).append(' ')
                }
            }
            val compactHaystack = haystack.replace(Regex("""[^a-z0-9]+"""), "")
            haystack.contains(cleanName) ||
                (compactSlug.length >= 4 && compactHaystack.contains(compactSlug)) ||
                (tokens.size >= 2 && tokens.all { token -> haystack.contains(token) })
        }

        return if (matched.isNotEmpty()) matched else items
    }

    suspend fun fetchProfileVideos(
        profileName: String,
        profileUrl: String?,
        sort: PornhubProfileSort = PornhubProfileSort.MOST_RECENT,
        page: Int = 1
    ): PornhubFeedPage = withContext(Dispatchers.IO) {
        val resolvedBase = resolvePerformerOfficialUrl(profileName, profileUrl)
        val cleanBase = resolvedBase
            .replace(Regex("""/videos(/upload|/public)?$""", RegexOption.IGNORE_CASE), "")
            .trimEnd('/')

        val lowerBase = cleanBase.lowercase()
        val slug = profileName.trim().lowercase()
            .replace(Regex("""[^a-z0-9\s-]"""), "")
            .replace(Regex("""\s+"""), "-")
            .trim('-')

        // Build candidate base paths in priority order:
        // For Pornstars: root `/pornstar/<slug>` and `/pornstar/<slug>/videos` hold all studio + tagged scenes.
        val baseCandidates = buildList {
            when {
                lowerBase.contains("/pornstar/") -> {
                    if (page == 1 && sort == PornhubProfileSort.MOST_RECENT) {
                        add(cleanBase)
                        add("$cleanBase/videos")
                    } else {
                        add("$cleanBase/videos")
                        add(cleanBase)
                    }
                    add("$cleanBase/videos/upload")
                    if (slug.isNotEmpty()) {
                        add("$BASE_URL/model/$slug")
                        add("$BASE_URL/model/$slug/videos")
                        add("$BASE_URL/channels/$slug")
                        add("$BASE_URL/channels/$slug/videos")
                    }
                }
                lowerBase.contains("/model/") -> {
                    if (page == 1 && sort == PornhubProfileSort.MOST_RECENT) {
                        add(cleanBase)
                        add("$cleanBase/videos")
                    } else {
                        add("$cleanBase/videos")
                        add(cleanBase)
                    }
                    if (slug.isNotEmpty()) {
                        add("$BASE_URL/pornstar/$slug")
                        add("$BASE_URL/pornstar/$slug/videos")
                    }
                }
                lowerBase.contains("/channels/") -> {
                    add("$cleanBase/videos")
                    add(cleanBase)
                }
                lowerBase.contains("/user/") || lowerBase.contains("/users/") -> {
                    add("$cleanBase/videos/public")
                    add("$cleanBase/videos")
                    add(cleanBase)
                }
                else -> {
                    add(cleanBase)
                    add("$cleanBase/videos")
                    if (slug.isNotEmpty()) {
                        add("$BASE_URL/pornstar/$slug")
                        add("$BASE_URL/pornstar/$slug/videos")
                        add("$BASE_URL/model/$slug")
                        add("$BASE_URL/model/$slug/videos")
                        add("$BASE_URL/channels/$slug/videos")
                    }
                }
            }
        }.distinct()

        var extractedProfileDetails: PornhubProfileDetails? = null
        var bestResult: PornhubFeedPage? = null

        for (candidate in baseCandidates) {
            val queryParams = mutableListOf<String>()
            if (sort != PornhubProfileSort.MOST_RECENT) {
                queryParams.add("o=${sort.orderParam}")
            }
            if (page > 1) {
                queryParams.add("page=$page")
            }
            val fullUrl = if (queryParams.isNotEmpty()) {
                "$candidate?${queryParams.joinToString("&")}"
            } else {
                candidate
            }

            try {
                val pageResp = requestHtmlWithUrl(fullUrl)
                if (pageResp.html.isBlank()) continue

                // Reject immediately if Pornhub redirected to generic /pornstars or /video directory
                if (isRedirectedToGenericDirectory(pageResp.finalUrl)) {
                    continue
                }

                val doc = Jsoup.parse(pageResp.html, BASE_URL)

                // Check if Pornhub returned a 404 / error page
                val isErrorPage = doc.selectFirst("#errorPage, .errorPage, div.removed") != null ||
                    doc.title().contains("Page Not Found", ignoreCase = true)
                if (isErrorPage) continue

                // Verify that the page actually belongs to the requested actor/creator
                if (!verifyProfileIdentityOnPage(doc, pageResp.finalUrl, profileName)) {
                    continue
                }

                val parsedDetails = parseProfileDetailsFromDoc(
                    doc = doc,
                    fallbackName = profileName,
                    profileUrl = pageResp.finalUrl.substringBefore('?')
                )
                if (extractedProfileDetails == null ||
                    (extractedProfileDetails.avatarUrl.isBlank() && parsedDetails.avatarUrl.isNotBlank())
                ) {
                    extractedProfileDetails = parsedDetails
                }

                // Strictly parse ONLY dedicated profile video containers (excluding recommended/header widgets)
                val rawItems = parseProfileVideosStrictly(doc)
                if (rawItems.isNotEmpty()) {
                    val effectiveName = extractedProfileDetails?.name ?: profileName
                    val effectiveUrl = extractedProfileDetails?.profileUrl ?: cleanBase
                    val effectiveAvatar = extractedProfileDetails?.avatarUrl
                    val enrichedItems = attachProfileActorToItems(
                        items = rawItems,
                        actorName = effectiveName,
                        actorUrl = effectiveUrl,
                        actorAvatar = effectiveAvatar
                    )
                    val hasNext = doc.selectFirst("li.page_next a, a.orangeButton[rel=next], link[rel=next]") != null ||
                        enrichedItems.size >= 16

                    val pageRes = PornhubFeedPage(
                        items = enrichedItems,
                        hasNextPage = hasNext,
                        pageTitle = effectiveName,
                        profileDetails = extractedProfileDetails
                    )
                    if (enrichedItems.size >= 6) {
                        return@withContext pageRes
                    }
                    if (bestResult == null || enrichedItems.size > bestResult.items.size) {
                        bestResult = pageRes
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Profile candidate failed ($fullUrl): ${e.message}")
            }
        }

        if (bestResult != null && bestResult.items.isNotEmpty()) {
            return@withContext bestResult.copy(
                profileDetails = bestResult.profileDetails ?: extractedProfileDetails
            )
        }

        // Smart Relevance-Filtered Fallback: if actor has no dedicated profile container,
        // search their scenes and strictly filter by actor relevance so unrelated videos are excluded.
        val cleanSearchName = (extractedProfileDetails?.name ?: profileName).trim().takeIf {
            it.isNotBlank() && !it.equals("PornHub", ignoreCase = true)
        }
        if (cleanSearchName != null) {
            val fallbackSearch = searchVideos(
                query = cleanSearchName,
                sort = sort.fallbackSearchSort,
                timeFilter = PornhubTimeFilter.ALL_TIME,
                page = page
            )
            val relevantItems = filterSearchItemsForActorRelevance(
                items = fallbackSearch.items,
                actorName = cleanSearchName
            )
            val fallbackAvatar = extractedProfileDetails?.avatarUrl
                ?.takeIf { it.isNotBlank() }
                ?: relevantItems.firstOrNull()?.coverUrl.orEmpty()

            val fallbackProfile = extractedProfileDetails?.copy(
                avatarUrl = extractedProfileDetails.avatarUrl.ifBlank { fallbackAvatar }
            ) ?: PornhubProfileDetails(
                name = cleanSearchName,
                handleOrType = inferAccountTypeFromUrl(cleanBase),
                profileUrl = cleanBase,
                avatarUrl = fallbackAvatar,
                videosCount = if (relevantItems.isNotEmpty()) "${relevantItems.size}+" else ""
            )

            val attachedItems = attachProfileActorToItems(
                items = relevantItems,
                actorName = fallbackProfile.name,
                actorUrl = fallbackProfile.profileUrl,
                actorAvatar = fallbackProfile.avatarUrl
            )

            return@withContext fallbackSearch.copy(
                items = attachedItems,
                pageTitle = fallbackProfile.name,
                profileDetails = fallbackProfile
            )
        }

        PornhubFeedPage(
            items = emptyList(),
            hasNextPage = false,
            pageTitle = profileName,
            profileDetails = extractedProfileDetails
        )
    }

    private fun inferAccountTypeFromUrl(url: String): String {
        val lower = url.lowercase()
        return when {
            lower.contains("/channels/") -> "CHANNEL"
            lower.contains("/model/") -> "MODEL"
            lower.contains("/pornstar/") -> "PORNSTAR"
            lower.contains("/user") -> "USER"
            else -> "CREATOR"
        }
    }

    private fun parseProfileDetailsFromDoc(
        doc: Document,
        fallbackName: String,
        profileUrl: String
    ): PornhubProfileDetails {
        val rawHeaderName = doc.selectFirst(
            "h1[itemprop=name], .nameSubscribe h1, .headerProfile .title h1, .topProfileHeader h1, .profileUserName a, #channelsProfile .title h1"
        )?.text()?.trim().orEmpty()

        val cleanName = rawHeaderName
            .replace(Regex("""\s*Videos$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^Pornstar\s+""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { fallbackName.trim().ifBlank { "Creator" } }

        val avatarEl = doc.selectFirst(
            "img#getAvatar, .thumbImage img, .avatarWrapper img, .profileHeader img[itemprop=image], .SubHeaderLeft img, #channelsProfile img.avatar, .userAvatar img"
        )
        val rawAvatar = listOfNotNull(
            avatarEl?.attr("data-src"),
            avatarEl?.attr("src"),
            doc.selectFirst("meta[property=og:image]")?.attr("content")
        ).map { it.trim() }
            .firstOrNull { it.isNotBlank() && !it.startsWith("data:") && !it.contains("blank.gif") }
            .orEmpty()

        val coverEl = doc.selectFirst(
            "img#coverPictureDefault, .coverImage img, .bannerImage img, #channelsProfile .cover img"
        )
        val rawCover = listOfNotNull(
            coverEl?.attr("data-src"),
            coverEl?.attr("src")
        ).map { it.trim() }
            .firstOrNull { it.isNotBlank() && !it.startsWith("data:") && !it.contains("blank.gif") }
            .orEmpty()

        var rank = ""
        var views = ""
        var subscribers = ""
        var videosCount = ""

        val infoBoxes = doc.select(".infoBoxes .infoBox, .rankingInfo .infoBox, .statsNode .infoBox, .infoPiece, .pstarInfo .infoBox")
        for (box in infoBoxes) {
            val boxText = box.text().trim()
            val valueText = box.selectFirst(".big, .number, var, span.value")?.text()?.trim()
                ?: boxText.replace(Regex("""[A-Za-z\s:]+"""), "").trim()
            if (valueText.isBlank()) continue
            when {
                boxText.contains("Rank", ignoreCase = true) && rank.isBlank() -> rank = valueText
                boxText.contains("View", ignoreCase = true) && views.isBlank() -> views = valueText
                (boxText.contains("Subscriber", ignoreCase = true) || boxText.contains("Sub", ignoreCase = true)) && subscribers.isBlank() -> subscribers = valueText
                boxText.contains("Video", ignoreCase = true) && videosCount.isBlank() -> videosCount = valueText
            }
        }

        val bio = doc.selectFirst(".bio, .aboutMeSection, .text.bio, [itemprop=description], #channelsProfile .description")
            ?.text()
            ?.replace(Regex("""^Bio:?\s*""", RegexOption.IGNORE_CASE), "")
            ?.trim()
            .orEmpty()

        return PornhubProfileDetails(
            name = Parser.unescapeEntities(cleanName, false),
            handleOrType = inferAccountTypeFromUrl(profileUrl),
            profileUrl = profileUrl,
            avatarUrl = rawAvatar,
            coverUrl = rawCover,
            rank = rank,
            views = views,
            subscribers = subscribers,
            videosCount = videosCount,
            bio = bio
        )
    }

    suspend fun fetchRelatedVideos(
        viewKey: String
    ): PornhubFeedPage = withContext(Dispatchers.IO) {
        val cleanKey = extractViewKey(viewKey) ?: viewKey.trim()
        if (cleanKey.isBlank()) return@withContext PornhubFeedPage(emptyList(), false)
        val videoUrl = "$BASE_URL/view_video.php?viewkey=$cleanKey"
        try {
            val html = requestHtml(videoUrl)
            if (html.isBlank()) return@withContext PornhubFeedPage(emptyList(), false)
            val doc = Jsoup.parse(html, BASE_URL)

            val relatedContainers = doc.select(
                "ul#relatedVideosCenter li.pcVideoListItem, " +
                    "ul#recommendedVideos li.pcVideoListItem, " +
                    "div#relatedVideosVPage li.pcVideoListItem, " +
                    "div.relatedVideos li.pcVideoListItem"
            )
            val items = if (relatedContainers.isNotEmpty()) {
                val list = mutableListOf<PornhubVideoItem>()
                val seen = HashSet<String>()
                for (el in relatedContainers) {
                    val parsed = parseSingleVideoElement(el) ?: continue
                    if (!parsed.id.equals(cleanKey, ignoreCase = true) && seen.add(parsed.id.lowercase())) {
                        list.add(parsed)
                    }
                }
                list
            } else {
                parseVideoCardsFromDocument(doc, allowSidebar = true)
                    .filterNot { it.id.equals(viewKey, ignoreCase = true) }
            }

            PornhubFeedPage(
                items = items,
                hasNextPage = false
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch related videos for $cleanKey: ${e.message}")
            PornhubFeedPage(emptyList(), false)
        }
    }

    private suspend fun fetchDirectVideoAndRelated(
        videoUrl: String,
        viewKey: String
    ): PornhubFeedPage = withContext(Dispatchers.IO) {
        try {
            val html = requestHtml(videoUrl)
            if (html.isBlank()) return@withContext PornhubFeedPage(emptyList(), false)

            val doc = Jsoup.parse(html, BASE_URL)

            // Strict validation: ensure this viewkey page actually has a video player / valid metadata
            val hasFlashvars = html.contains("flashvars_", ignoreCase = true)
            val ogImage = doc.selectFirst("meta[property=og:image], meta[name=twitter:image]")
                ?.attr("content")?.trim().orEmpty()
            val h1Title = doc.selectFirst("h1.title span.inlineFree, h1.title")?.text()?.trim().orEmpty()

            if (!hasFlashvars && ogImage.isBlank() && h1Title.isBlank()) {
                return@withContext PornhubFeedPage(emptyList(), false)
            }

            val meta = VideoResolvers.extractPornhubMetadata(videoUrl)

            val title = meta?.title
                ?.takeIf { it.isNotBlank() }
                ?: h1Title.takeIf { it.isNotBlank() }
                ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()?.takeIf { it.isNotBlank() }
                ?: return@withContext PornhubFeedPage(emptyList(), false)

            val primaryCover = meta?.coverUrl
                ?.takeIf { it.isNotBlank() }
                ?: ogImage.takeIf { it.isNotBlank() }
                ?: return@withContext PornhubFeedPage(emptyList(), false)

            val backupCover = ogImage.takeIf { it.isNotBlank() && it != primaryCover }

            // Extract all performers & channel links from the video page
            val performerChips = mutableListOf<PornhubPerformerChip>()
            if (!meta?.performerChips.isNullOrEmpty()) {
                performerChips.addAll(meta!!.performerChips)
            } else {
                val htmlPerformerLinks = doc.select(
                    ".pornstarsWrapper a.pstar-list-btn, a[data-mxptype=Pornstar], .pornstarsWrapper a[href*='/pornstar/'], .pornstarsWrapper a[href*='/model/'], .userInfo .usernameBadgesWrapper a, .userInfo .usernameWrap a"
                )
                for (link in htmlPerformerLinks) {
                    val pName = link.text().trim()
                        .ifEmpty { link.attr("data-mxptext").trim() }
                        .ifEmpty { link.attr("title").trim() }
                    val pHref = link.attr("href").trim()
                    if (pName.isNotBlank() && performerChips.none { it.name.equals(pName, ignoreCase = true) }) {
                        val fullHref = if (pHref.isNotBlank()) {
                            if (pHref.startsWith("http", ignoreCase = true)) pHref else "$BASE_URL$pHref"
                        } else {
                            buildSlugProfileUrl(pName, "/pornstar/")
                        }
                        val matchingAvatar = meta?.performers?.firstOrNull {
                            it.first.equals(pName, ignoreCase = true)
                        }?.second
                        performerChips.add(
                            PornhubPerformerChip(
                                name = Parser.unescapeEntities(pName, false),
                                profileUrl = fullHref,
                                avatarUrl = matchingAvatar
                            )
                        )
                    }
                }
            }

            val primaryPerformer = performerChips.firstOrNull()
            val uploaderName = primaryPerformer?.name
                ?: meta?.firstPerformerName?.takeIf { it.isNotBlank() }
                ?: "Scene"
            val uploaderHref = primaryPerformer?.profileUrl
                ?: uploaderName.takeIf { !it.equals("Scene", ignoreCase = true) && !it.equals("PornHub", ignoreCase = true) }?.let {
                    buildSlugProfileUrl(it, "/pornstar/")
                }

            val durationSec = doc.selectFirst("meta[property=video:duration]")?.attr("content")?.toIntOrNull()
            val formattedDuration = if (durationSec != null && durationSec > 0) {
                val mins = durationSec / 60
                val secs = durationSec % 60
                "%d:%02d".format(mins, secs)
            } else {
                ""
            }

            val viewsText = doc.selectFirst(".views .count, div.views span.count")?.text()?.trim().orEmpty()
            val ratingText = doc.selectFirst(".ratingPercent .percent, span.percent")?.text()?.trim().orEmpty()

            val dateMillis = meta?.uploadDateMillis
            val formattedDate = formatMillisToCardDate(dateMillis)

            val primaryItem = PornhubVideoItem(
                id = viewKey,
                title = Parser.unescapeEntities(title, false),
                videoUrl = videoUrl,
                coverUrl = primaryCover,
                fallbackCoverUrl = backupCover,
                previewVideoUrl = meta?.previewVideoUrl,
                duration = formattedDuration,
                views = viewsText,
                rating = ratingText,
                uploadDateText = formattedDate,
                uploadDateMillis = dateMillis,
                formattedDate = formattedDate,
                studioName = "PornHub",
                uploaderName = uploaderName,
                uploaderUrl = uploaderHref,
                performers = performerChips,
                isMetadataEnriched = true
            )

            val relatedItems = parseVideoCardsFromDocument(doc, allowSidebar = true)
                .filterNot { it.id.equals(viewKey, ignoreCase = true) }

            PornhubFeedPage(
                items = listOf(primaryItem) + relatedItems,
                hasNextPage = false,
                pageTitle = primaryItem.title
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch direct Pornhub video ($videoUrl): ${e.message}", e)
            PornhubFeedPage(emptyList(), false)
        }
    }

    private suspend fun fetchAndParseVideoListing(
        url: String
    ): PornhubFeedPage {
        val html = requestHtml(url)
        if (html.isBlank()) {
            throw Exception("Empty response from Pornhub")
        }
        val doc = Jsoup.parse(html, BASE_URL)
        val items = parseVideoCardsFromDocument(doc, allowSidebar = false)
        val hasNext = doc.selectFirst("li.page_next a, a.orangeButton[rel=next], link[rel=next]") != null ||
            items.size >= 20
        val headerTitle = doc.selectFirst("h1.searchPageTitle, .sectionTitle h1, .headerTitle h1, .profileUserName a")
            ?.text()
            ?.trim()
            ?.takeIf { it.isNotBlank() }

        return PornhubFeedPage(
            items = items,
            hasNextPage = hasNext,
            pageTitle = headerTitle
        )
    }

    private suspend fun requestHtml(url: String): String {
        return requestHtmlWithUrl(url).html
    }

    private suspend fun requestHtmlWithUrl(url: String): HtmlPageResponse {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Referer", "$BASE_URL/")
            .header("Cookie", AGE_COOKIES)
            .build()

        val res = NetworkClient.apiClient.newCall(req).await()
        val finalUrl = res.request.url.toString()
        val body = res.body?.string().orEmpty()
        res.close()
        return HtmlPageResponse(html = body, finalUrl = finalUrl)
    }

    private fun parseVideoCardsFromDocument(
        doc: Document,
        allowSidebar: Boolean = false
    ): List<PornhubVideoItem> {
        val workingDoc = doc.clone()
        workingDoc.select("header, #header, #headerWrapper, #headerContainer, #headerMenuContainer, nav, footer").remove()
        if (!allowSidebar) {
            workingDoc.select(
                "aside, .hd-rightCol, #hd-rightColVideoPage, .adsbytrafficjunky, .sniperModeEngaged, " +
                    ".videosBeingWatched, #recommendedVideos, .recommendedVideos"
            ).remove()
        }

        val orderedFeedSelectors = listOf(
            "ul#videoSearchResult li.pcVideoListItem",
            "ul.videos.search-video-thumbs li.pcVideoListItem",
            "ul#videoCategory li.pcVideoListItem",
            "ul#mostRecentVideosSection li.pcVideoListItem",
            "li.pcVideoListItem[data-video-vkey], li.videoblock[data-video-vkey], div.videoblock[data-video-vkey]"
        )

        val results = mutableListOf<PornhubVideoItem>()
        val seenKeys = HashSet<String>()

        for (selector in orderedFeedSelectors) {
            val elements = workingDoc.select(selector)
            if (elements.isNotEmpty()) {
                for (el in elements) {
                    val item = parseSingleVideoElement(el) ?: continue
                    val keyLower = item.id.lowercase()
                    if (seenKeys.add(keyLower)) {
                        results.add(item)
                    }
                }
                if (results.size >= 8) {
                    return results
                }
            }
        }

        return results
    }

    private fun parseSingleVideoElement(el: Element): PornhubVideoItem? {
        // Skip spicevids / paid advertisement blocks
        if (el.hasClass("adsbytrafficjunky") ||
            el.hasClass("sniperModeEngaged") ||
            el.selectFirst("a[href*='spicevids']") != null
        ) {
            return null
        }

        val linkEl = el.selectFirst("a[href*='view_video.php?viewkey=']")
            ?: el.selectFirst(".phimage a[href], span.title a[href]")
            ?: return null

        val rawHref = linkEl.attr("href").trim()
        val vkey = el.attr("data-video-vkey").trim()
            .ifEmpty { el.attr("_vkey").trim() }
            .ifEmpty { el.attr("vkey").trim() }
            .ifEmpty { extractViewKey(rawHref).orEmpty() }
        if (vkey.isBlank()) return null

        val fullVideoUrl = if (rawHref.startsWith("http", ignoreCase = true)) {
            rawHref
        } else {
            "$BASE_URL/view_video.php?viewkey=$vkey"
        }

        val imgEl = el.selectFirst("img")
        val rawTitle = el.selectFirst("span.title a")?.attr("title")?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: el.selectFirst("span.title a")?.text()?.trim()?.takeIf { it.isNotBlank() }
            ?: linkEl.attr("title").trim().takeIf { it.isNotBlank() }
            ?: imgEl?.attr("alt")?.trim()?.takeIf { it.isNotBlank() }
            ?: imgEl?.attr("title")?.trim()?.takeIf { it.isNotBlank() }
            ?: return null

        val cleanTitle = Parser.unescapeEntities(rawTitle, false).trim()
        if (cleanTitle.isBlank()) return null

        val highResCandidates = listOfNotNull(
            imgEl?.attr("data-mediumthumb"),
            imgEl?.attr("data-poster"),
            imgEl?.attr("data-image"),
            imgEl?.attr("data-highresthumb"),
            imgEl?.attr("data-bkg")
        ).map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("data:") && !it.contains("blank.gif") }

        val lowResCandidates = listOfNotNull(
            imgEl?.attr("data-thumb_url"),
            imgEl?.attr("data-src"),
            imgEl?.attr("src")
        ).map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("data:") && !it.contains("blank.gif") }

        val primaryCover = (highResCandidates + lowResCandidates).firstOrNull().orEmpty()
        val backupCover = (lowResCandidates + highResCandidates).firstOrNull { it != primaryCover }

        if (primaryCover.isBlank()) return null

        val previewVideoUrl = listOfNotNull(
            el.selectFirst("[data-mediabook]")?.attr("data-mediabook"),
            el.selectFirst(".phimage [data-mediabook]")?.attr("data-mediabook"),
            el.selectFirst("a.linkVideoThumb[data-mediabook]")?.attr("data-mediabook"),
            imgEl?.attr("data-mediabook"),
            linkEl.attr("data-mediabook"),
            el.attr("data-mediabook"),
            el.selectFirst("img[data-mediabook]")?.attr("data-mediabook"),
            el.selectFirst("[data-preview]")?.attr("data-preview"),
            imgEl?.attr("data-preview"),
            imgEl?.attr("data-trailer"),
            imgEl?.attr("data-video-preview")
        ).map { it.trim() }
            .firstOrNull { it.isNotBlank() && (it.startsWith("http://") || it.startsWith("https://")) }

        val duration = el.selectFirst("var.duration, .marker-overlays var.duration, span.duration")
            ?.text()
            ?.trim()
            .orEmpty()

        val views = el.selectFirst("span.views var, .views var, span.views")
            ?.text()
            ?.replace("views", "", ignoreCase = true)
            ?.trim()
            .orEmpty()

        val rating = el.selectFirst(".rating-container .value, div.value")
            ?.text()
            ?.trim()
            ?.let { if (it.isNotEmpty() && !it.endsWith("%")) "$it%" else it }
            .orEmpty()

        val uploadDateText = el.selectFirst("var.added, .added")
            ?.text()
            ?.trim()
            .orEmpty()

        val (parsedMillis, formattedCardDate) = formatRawPornhubDate(uploadDateText)

        // Extract all non-blank performer / uploader links inside the card, prioritizing /pornstar/ and /model/ over /channels/
        val pornstarLinks = el.select("a[href*='/pornstar/'], a[href*='/model/']")
        val uploaderLinks = el.select(".usernameWrap a, .usernameBadgesWrapper a, a.usernameLink, a[href*='/channels/'], a[href*='/user/'], a[href*='/users/']")

        val performerChips = mutableListOf<PornhubPerformerChip>()
        for (aEl in (pornstarLinks + uploaderLinks)) {
            val href = aEl.attr("href").trim()
            if (href.isBlank() || href.contains("view_video.php", ignoreCase = true)) continue
            val text = aEl.text().trim()
                .ifEmpty { aEl.attr("title").trim() }
            if (text.isBlank()) continue
            val fullUrl = if (href.startsWith("http", ignoreCase = true)) href else "$BASE_URL$href"
            if (performerChips.none { it.name.equals(text, ignoreCase = true) }) {
                performerChips.add(
                    PornhubPerformerChip(
                        name = Parser.unescapeEntities(text, false),
                        profileUrl = fullUrl
                    )
                )
            }
        }

        val primaryUploader = performerChips.firstOrNull()
        val uploaderName = primaryUploader?.name ?: "Scene"
        val uploaderHref = primaryUploader?.profileUrl

        return PornhubVideoItem(
            id = vkey,
            title = cleanTitle,
            videoUrl = fullVideoUrl,
            coverUrl = primaryCover,
            fallbackCoverUrl = backupCover,
            previewVideoUrl = previewVideoUrl,
            duration = duration,
            views = views,
            rating = rating,
            uploadDateText = uploadDateText,
            uploadDateMillis = parsedMillis,
            formattedDate = formattedCardDate,
            studioName = "PornHub",
            uploaderName = uploaderName,
            uploaderUrl = uploaderHref,
            performers = performerChips,
            isMetadataEnriched = false
        )
    }
}
