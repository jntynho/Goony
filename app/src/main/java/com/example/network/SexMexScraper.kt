package com.example.network

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class SexMexSearchResult(
    val models: List<StashPerformer>,
    val scenes: List<StashScene>,
    val nextPageUrl: String? = null
)

data class SexMexScenesPage(
    val scenes: List<StashScene>,
    val nextPageUrl: String? = null,
    val resolvedUrl: String? = null
)

enum class SexMexSortMode(val displayName: String) {
    LEAST("Least"),
    HOTTEST_VIDEOS("Hottest Videos")
}

object SexMexScraper {
    private const val TAG = "SexMexScraper"
    private const val BASE_URL = "https://sexmex.xxx"
    const val SEXMEX_LOGO_URL = "https://stashdb.org/images/f55cf841-b26a-4499-83bb-fd39af87b442"

    // In-memory High-Performance Cache (10 min TTL for searches & scenes, 30 min for avatars)
    private data class CacheEntry<T>(val data: T, val timestamp: Long = System.currentTimeMillis()) {
        fun isValid(ttlMs: Long = 10 * 60 * 1000L): Boolean = System.currentTimeMillis() - timestamp < ttlMs
    }

    private val searchCache = ConcurrentHashMap<String, CacheEntry<SexMexSearchResult>>()
    private val scenesPageCache = ConcurrentHashMap<String, CacheEntry<SexMexScenesPage>>()
    private val performerScenesCache = ConcurrentHashMap<String, CacheEntry<SexMexScenesPage>>()
    private val modelAvatarCache = ConcurrentHashMap<String, String>()
    private val sortedScenesPageCache = ConcurrentHashMap<SexMexSortMode, CacheEntry<SexMexScenesPage>>()

    // Pre-compiled fast Regexes to avoid full DOM overhead on single-value extractions
    private val FAST_AVATAR_REGEX = Regex("""class=[\"'][^\"']*model_bio_thumb[^\"']*[\"'][^>]*src=[\"']([^\"']+)[\"']""", RegexOption.IGNORE_CASE)
    private val FAST_AVATAR_FALLBACK_REGEX = Regex("""src=[\"']([^\"']+)[\"'][^>]*class=[\"'][^\"']*model_bio_thumb""", RegexOption.IGNORE_CASE)
    private val FAST_CONTENTTHUMBS_REGEX = Regex("""src=[\"']([^\"']*contentthumbs[^\"']*)[\"']""", RegexOption.IGNORE_CASE)
    private val FAST_PICTURE_SRCSET_REGEX = Regex("""<picture[^>]*>[\s\S]*?<source[^>]+srcset=[\"']([^\"']+)[\"']""", RegexOption.IGNORE_CASE)
    private val NUMERIC_DATE_REGEX = Regex("""\b(\d{1,4})[/\.-](\d{1,2})[/\.-](\d{2,4})\b""")
    private val TEXT_MONTH_DATE_REGEX = Regex(
        """\b(?:(Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\s+(\d{1,2}),?\s+(\d{4})|(\d{1,2})\s+(Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?),?\s+(\d{4}))\b""",
        RegexOption.IGNORE_CASE
    )

    private fun extractCleanUrlFromSrcset(rawSrcset: String?): String? {
        if (rawSrcset.isNullOrBlank()) return null
        val candidates = rawSrcset.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (candidates.isEmpty()) return null
        val chosen = candidates.first()
            .substringBefore(" ")
            .substringBefore("\t")
            .trim()
        return chosen.ifEmpty { null }
    }

    private fun normalizeUrl(rawUrl: String?): String? {
        val cleaned = rawUrl?.trim()?.replace("&amp;", "&")?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            cleaned.startsWith("http://", ignoreCase = true) || cleaned.startsWith("https://", ignoreCase = true) -> cleaned
            cleaned.startsWith("//") -> "https:$cleaned"
            cleaned.startsWith("/") -> "$BASE_URL$cleaned"
            else -> "$BASE_URL/$cleaned"
        }
    }

    private fun monthNameToNumber(monthName: String): String? {
        return when (monthName.take(3).lowercase()) {
            "jan" -> "01"
            "feb" -> "02"
            "mar" -> "03"
            "apr" -> "04"
            "may" -> "05"
            "jun" -> "06"
            "jul" -> "07"
            "aug" -> "08"
            "sep" -> "09"
            "oct" -> "10"
            "nov" -> "11"
            "dec" -> "12"
            else -> null
        }
    }

    private fun formatToYyyyMmDd(raw: String): String {
        val numericMatch = NUMERIC_DATE_REGEX.find(raw)
        if (numericMatch != null) {
            val p1 = numericMatch.groupValues[1]
            val p2 = numericMatch.groupValues[2]
            val p3 = numericMatch.groupValues[3]

            return if (p1.length == 4) {
                val n2 = p2.toIntOrNull() ?: 1
                val n3 = p3.toIntOrNull() ?: 1
                val (month, day) = if (n2 > 12 && n3 <= 12) Pair(p3, p2) else Pair(p2, p3)
                "$p1-${month.padStart(2, '0')}-${day.padStart(2, '0')}"
            } else if (p3.length == 4 || p3.length == 2) {
                val year = if (p3.length == 2) "20$p3" else p3
                val n1 = p1.toIntOrNull() ?: 1
                val n2 = p2.toIntOrNull() ?: 1
                val (month, day) = if (n1 > 12 && n2 <= 12) Pair(p2, p1) else Pair(p1, p2)
                "$year-${month.padStart(2, '0')}-${day.padStart(2, '0')}"
            } else {
                raw
            }
        }

        val textMatch = TEXT_MONTH_DATE_REGEX.find(raw)
        if (textMatch != null) {
            val m1 = textMatch.groupValues[1]
            if (m1.isNotEmpty()) {
                val month = monthNameToNumber(m1) ?: return raw
                val day = textMatch.groupValues[2].padStart(2, '0')
                val year = textMatch.groupValues[3]
                return "$year-$month-$day"
            } else {
                val day = textMatch.groupValues[4].padStart(2, '0')
                val month = monthNameToNumber(textMatch.groupValues[5]) ?: return raw
                val year = textMatch.groupValues[6]
                return "$year-$month-$day"
            }
        }

        return raw
    }

    private fun containsDatePattern(text: String): Boolean {
        return NUMERIC_DATE_REGEX.containsMatchIn(text) || TEXT_MONTH_DATE_REGEX.containsMatchIn(text)
    }

    private fun extractNextPageUrl(doc: org.jsoup.nodes.Document, currentUrl: String): String? {
        val selectors = listOf(
            "a[rel=next]",
            "ul.pagination li.active + li a",
            ".pagination li.active + li a",
            "a.next",
            "a.page-link[aria-label*=Next]",
            ".pagination a:containsOwn(Next)",
            ".pagination a:containsOwn(»)",
            ".pagination a:containsOwn(>)"
        )
        val normalizedCurrent = currentUrl.substringBefore("#").trimEnd('/')
        for (selector in selectors) {
            val el = doc.selectFirst(selector) ?: continue
            val rawHref = el.attr("abs:href").ifBlank { el.attr("href") }.trim()
            if (rawHref.isBlank() || rawHref == "#" || rawHref.startsWith("javascript:", ignoreCase = true)) continue
            val fullUrl = normalizeUrl(rawHref) ?: continue
            if (fullUrl.substringBefore("#").trimEnd('/') != normalizedCurrent) {
                return fullUrl
            }
        }
        return null
    }

    // Common first/last name tokens to split unspaced single-token model slugs when context text is absent
    private val KNOWN_NAME_TOKENS = setOf(
        "hilary", "hillary", "rhodes", "pamela", "rios", "karely", "ruiz", "mia", "marin",
        "alex", "coal", "luna", "bell", "bella", "violet", "myers", "veronica", "leal",
        "daniela", "andrea", "camila", "valeria", "sofia", "sophia", "natalia", "gabriela",
        "fernanda", "paola", "karla", "carla", "laura", "monica", "jessica", "vanessa",
        "melissa", "stephanie", "victoria", "alejandra", "mariana", "carolina", "adriana",
        "diana", "elena", "lucia", "sara", "sarah", "claudia", "patricia", "veronika",
        "katya", "alison", "allison", "ashley", "amber", "amanda", "nicole", "rachel",
        "rebecca", "samantha", "tiffany", "wendy", "yvonne", "zoe", "angie", "angel",
        "brenda", "carmen", "cecilia", "celeste", "cynthia", "dalila", "deborah", "dulce",
        "erika", "esmeralda", "estefania", "estrelita", "eva", "fabiola", "fatima", "florencia",
        "genesis", "giselle", "gloria", "guadalupe", "helena", "irene", "isabella", "ivanna",
        "jacqueline", "jimena", "ximena", "julieta", "juliana", "karen", "karina", "kimberly",
        "leticia", "liliana", "lorena", "lourdes", "magdalena", "maite", "marcela", "margarita",
        "maria", "marisol", "martha", "mayra", "michelle", "miriam", "nadia", "nancy", "naomi",
        "noemi", "olga", "paloma", "pauline", "paulina", "perla", "pilar", "raquel", "regina",
        "renata", "rocio", "rosa", "rosario", "roxana", "rubi", "ruby", "sabrina", "salma",
        "sandra", "selena", "silvia", "sonia", "susana", "tamara", "tatiana", "teresa",
        "valentina", "viviana", "wanda", "wendolyn", "yazmin", "yasmin", "yesenia", "yolanda",
        "zaira", "zulema", "garcia", "martinez", "lopez", "gonzalez", "hernandez", "perez",
        "sanchez", "ramirez", "torres", "flores", "rivera", "gomez", "diaz", "cruz", "morales",
        "reyes", "gutierrez", "ortiz", "chavez", "ramos", "vargas", "castillo", "jimenez",
        "moreno", "romero", "herrera", "medina", "aguilar", "vega", "castro", "mendoza",
        "ruiz", "alvarez", "silva", "rojas", "contreras", "delgado", "cervantes", "love",
        "star", "rose", "jade", "sky", "skye", "marie", "lynn", "lee", "mae", "rae", "ann",
        "anne", "jane", "jean", "kay", "leigh", "lou", "sue", "joy", "grace", "faith", "hope"
    )

    private fun collapseAlphanumeric(input: String): String {
        return input.lowercase().replace(Regex("[^a-z0-9]"), "")
    }

    private fun toCleanTitleCase(input: String): String {
        return input.trim()
            .replace(Regex("\\s+"), " ")
            .split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.lowercase().replaceFirstChar { c -> c.uppercase() }
            }
    }

    /**
     * Normalizes a raw performer name (whether from URL slug, link text, or DB) and splits
     * concatenated single-word names (e.g. "HILARYRHODES" or "hilaryrhodes" -> "Hilary Rhodes")
     * using context text, lookup dictionaries, camelCase, and known name token boundaries.
     */
    fun normalizePerformerName(
        rawInput: String,
        spacedLookup: Map<String, String> = emptyMap(),
        contextTexts: List<String> = emptyList()
    ): String {
        val decoded = try {
            java.net.URLDecoder.decode(rawInput, "UTF-8")
        } catch (_: Exception) {
            rawInput
        }

        // 1. Replace separators and split camelCase (e.g., "HilaryRhodes" -> "Hilary Rhodes")
        val preCleaned = decoded
            .replace("-", " ")
            .replace("_", " ")
            .replace(".", " ")
            .replace("+", " ")
            .replace(Regex("([a-z])([A-Z])"), "$1 $2")
            .replace(Regex("([A-Z]+)([A-Z][a-z])"), "$1 $2")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (preCleaned.isEmpty()) return ""

        // If it already has a space between words, format cleanly in Title Case
        if (preCleaned.contains(" ")) {
            return toCleanTitleCase(preCleaned)
        }

        val collapsed = collapseAlphanumeric(preCleaned)
        if (collapsed.length < 5) {
            return toCleanTitleCase(preCleaned)
        }

        // 2. Check page/title spaced lookup dictionary
        spacedLookup[collapsed]?.let { matchedSpaced ->
            if (matchedSpaced.contains(" ")) {
                return toCleanTitleCase(matchedSpaced)
            }
        }

        // 3. Search context texts (scene title, description, full page text) for any valid split point
        for (i in 3..(preCleaned.length - 3)) {
            val left = preCleaned.substring(0, i)
            val right = preCleaned.substring(i)
            val spacedPattern = Regex("""\b${Regex.escape(left)}[\s\-_]+${Regex.escape(right)}\b""", RegexOption.IGNORE_CASE)
            if (contextTexts.any { ctx -> ctx.isNotBlank() && spacedPattern.containsMatchIn(ctx) }) {
                return toCleanTitleCase("$left $right")
            }
        }

        // 4. Check known first/last name token boundary (e.g., "hilary" + "rhodes")
        val lower = collapsed
        var bestSplitIndex = -1
        var bestScore = 0
        for (i in 3..(lower.length - 3)) {
            val left = lower.substring(0, i)
            val right = lower.substring(i)
            val leftKnown = left in KNOWN_NAME_TOKENS
            val rightKnown = right in KNOWN_NAME_TOKENS
            val score = when {
                leftKnown && rightKnown -> 3
                leftKnown && left.length >= 4 -> 2
                rightKnown && right.length >= 4 -> 2
                else -> 0
            }
            if (score > bestScore) {
                bestScore = score
                bestSplitIndex = i
            }
        }
        if (bestSplitIndex > 0) {
            val left = lower.substring(0, bestSplitIndex)
            val right = lower.substring(bestSplitIndex)
            return toCleanTitleCase("$left $right")
        }

        return toCleanTitleCase(preCleaned)
    }

    private fun extractCandidateNameFromLink(
        linkEl: org.jsoup.nodes.Element,
        spacedLookup: Map<String, String> = emptyMap(),
        contextTexts: List<String> = emptyList()
    ): String? {
        val href = linkEl.attr("href")
        val linkText = linkEl.wholeText().replace(Regex("\\s+"), " ").trim()
            .ifEmpty { linkEl.text().trim() }
            .takeIf { it.length > 1 && !it.equals("models", ignoreCase = true) && !it.contains("models.html", ignoreCase = true) }

        val titleAttr = linkEl.attr("title").replace(Regex("\\s+"), " ").trim()
            .takeIf { it.length > 1 && !it.equals("models", ignoreCase = true) }

        val imgAlt = linkEl.selectFirst("img")?.attr("alt")?.replace(Regex("\\s+"), " ")?.trim()
            ?.takeIf { it.length > 1 && !it.equals("models", ignoreCase = true) }

        val slugCandidate = if (href.contains("/models/", ignoreCase = true) && !href.contains("models.html", ignoreCase = true)) {
            href.substringAfterLast("/").substringBefore(".html").substringBefore("?")
                .takeIf { it.isNotBlank() && !it.equals("models", ignoreCase = true) }
        } else null

        val rawCandidates = listOfNotNull(linkText, titleAttr, imgAlt, slugCandidate)
        if (rawCandidates.isEmpty()) return null

        // Normalize all candidates and prefer one that resolves with a space between first & last name
        val normalizedCandidates = rawCandidates
            .map { normalizePerformerName(it, spacedLookup, contextTexts) }
            .filter { it.length > 2 }

        return normalizedCandidates.firstOrNull { it.contains(" ") }
            ?: normalizedCandidates.firstOrNull()
    }

    suspend fun searchSexMex(query: String): SexMexSearchResult {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return SexMexSearchResult(emptyList(), emptyList(), null)

        val cacheKey = cleanQuery.lowercase()
        searchCache[cacheKey]?.takeIf { it.isValid() }?.let {
            Log.d(TAG, "Serving SexMex search from in-memory cache: $cleanQuery")
            return it.data
        }

        // Direct SexMex URL handling
        if (cleanQuery.startsWith("http://", ignoreCase = true) || cleanQuery.startsWith("https://", ignoreCase = true)) {
            val pageResult = scrapeSexMexPageWithPagination(cleanQuery)
            val result = SexMexSearchResult(emptyList(), pageResult.scenes, pageResult.nextPageUrl)
            searchCache[cacheKey] = CacheEntry(result)
            return result
        }

        val directScenes = mutableListOf<StashScene>()
        var directNextPageUrl: String? = null

        try {
            val searchUrl = "$BASE_URL/tour/search.php?query=${URLEncoder.encode(cleanQuery, "UTF-8")}"
            Log.d(TAG, "Fetching SexMex search: $searchUrl")
            val html = NetworkClient.getHtml(searchUrl)
            if (html.isNotEmpty()) {
                val doc = Jsoup.parse(html, searchUrl)
                val pageText = doc.text()
                val spacedLookup = mutableMapOf<String, String>()
                if (cleanQuery.contains(" ")) {
                    spacedLookup[collapseAlphanumeric(cleanQuery)] = toCleanTitleCase(cleanQuery)
                }

                // 1. Extract models matching search query
                val modelLinks = doc.select("a[href*='/models/'], a.modelnamesut")
                val modelsMap = linkedMapOf<String, Pair<String, String>>() // collapsedName -> (displayName, url)
                val normQuery = collapseAlphanumeric(cleanQuery)

                for (link in modelLinks) {
                    val href = link.attr("href")
                    if (href.contains("models.html", ignoreCase = true) || href.contains("/updates/", ignoreCase = true)) continue
                    val resolvedName = extractCandidateNameFromLink(link, spacedLookup, listOf(cleanQuery, pageText)) ?: continue
                    val normName = collapseAlphanumeric(resolvedName)
                    if (normName.length > 1 && (normName.contains(normQuery) || normQuery.contains(normName))) {
                        val fullUrl = normalizeUrl(href) ?: continue
                        val existing = modelsMap[normName]
                        if (existing == null || (!existing.first.contains(" ") && resolvedName.contains(" "))) {
                            modelsMap[normName] = Pair(resolvedName, fullUrl)
                        }
                        if (resolvedName.contains(" ")) {
                            spacedLookup[normName] = resolvedName
                        }
                    }
                }

                val topModels = modelsMap.values.take(6).toList()

                if (topModels.isNotEmpty()) {
                    val result = coroutineScope {
                        // Launch parallel avatar fetching for all matched models
                        val modelsDeferred = topModels.map { (displayName, modelUrl) ->
                            async(Dispatchers.IO) {
                                val slugName = modelUrl.substringAfterLast("/").substringBefore(".html").substringBefore("?")
                                val bestModelName = if (displayName.contains(" ")) {
                                    displayName
                                } else {
                                    normalizePerformerName(
                                        rawInput = slugName.ifBlank { displayName },
                                        spacedLookup = spacedLookup,
                                        contextTexts = listOf(displayName, cleanQuery, pageText)
                                    )
                                }

                                val finalModelName = bestModelName.ifBlank { toCleanTitleCase(displayName) }
                                val avatarUrl = StashDbApiService.resolvePerformerAvatarFromStashDb(finalModelName)
                                StashPerformer(
                                    id = modelUrl,
                                    name = finalModelName,
                                    gender = "FEMALE",
                                    imageUrl = avatarUrl
                                )
                            }
                        }

                        // Concurrently fetch the first model's scenes in the SAME parallel batch
                        val firstModelUrl = topModels.first().second
                        val firstModelScenesDeferred = async(Dispatchers.IO) {
                            scrapeSexMexPageWithPagination(firstModelUrl)
                        }

                        val resolvedModels = modelsDeferred.awaitAll()
                        val resolvedPage = firstModelScenesDeferred.await()
                        SexMexSearchResult(resolvedModels, resolvedPage.scenes, resolvedPage.nextPageUrl)
                    }

                    searchCache[cacheKey] = CacheEntry(result)
                    return result
                } else {
                    // When no performer name matched, parse scenes directly from search page
                    directScenes.addAll(parseScenesFromHtml(doc, searchUrl))
                    directNextPageUrl = extractNextPageUrl(doc, searchUrl)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in SexMex search for '$cleanQuery'", e)
        }

        val finalResult = SexMexSearchResult(emptyList(), directScenes.distinctBy { it.id }, directNextPageUrl)
        searchCache[cacheKey] = CacheEntry(finalResult)
        return finalResult
    }

    suspend fun scrapeSexMexPageWithPagination(pageUrl: String): SexMexScenesPage {
        scenesPageCache[pageUrl]?.takeIf { it.isValid() }?.let {
            return it.data
        }

        val scenes = mutableListOf<StashScene>()
        var nextPageUrl: String? = null
        try {
            val html = NetworkClient.getHtml(pageUrl)
            if (html.isNotEmpty()) {
                val doc = Jsoup.parse(html, pageUrl)
                scenes.addAll(parseScenesFromHtml(doc, pageUrl))
                nextPageUrl = extractNextPageUrl(doc, pageUrl)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error scraping SexMex page: $pageUrl", e)
        }

        val distinctScenes = scenes.distinctBy { it.id }
        val pageResult = SexMexScenesPage(distinctScenes, nextPageUrl)
        if (distinctScenes.isNotEmpty()) {
            scenesPageCache[pageUrl] = CacheEntry(pageResult)
        }
        return pageResult
    }

    suspend fun scrapeSexMexPage(pageUrl: String): List<StashScene> {
        return scrapeSexMexPageWithPagination(pageUrl).scenes
    }

    internal fun resolveBestModelUrlFromSearchHtml(
        html: String,
        baseUrl: String,
        performerName: String
    ): String? {
        if (html.isBlank() || performerName.isBlank()) return null
        val cleanName = normalizePerformerName(performerName).ifBlank { performerName.trim() }
        val normQuery = collapseAlphanumeric(cleanName)
        if (normQuery.length < 2) return null

        val doc = Jsoup.parse(html, baseUrl)
        val pageText = doc.text()
        val spacedLookup = mutableMapOf<String, String>()
        if (cleanName.contains(" ")) {
            spacedLookup[normQuery] = toCleanTitleCase(cleanName)
        }

        val candidates = mutableListOf<Pair<Int, String>>()
        for (link in doc.select("a[href*='/models/'], a.modelnamesut")) {
            val href = link.attr("abs:href").ifBlank { link.attr("href") }
            if (href.isBlank() || href.contains("models.html", ignoreCase = true) || href.contains("/updates/", ignoreCase = true)) {
                continue
            }
            val fullUrl = normalizeUrl(href) ?: continue
            val resolvedName = extractCandidateNameFromLink(link, spacedLookup, listOf(cleanName, pageText)).orEmpty()
            val slug = fullUrl.substringAfterLast("/").substringBefore(".html").substringBefore("?")
            val normName = collapseAlphanumeric(resolvedName)
            val normSlug = collapseAlphanumeric(slug)

            val score = when {
                normName == normQuery || normSlug == normQuery -> 100
                (normName.contains(normQuery) || normSlug.contains(normQuery)) && normQuery.length >= 3 -> 70
                (normQuery.contains(normName) && normName.length >= 4) ||
                    (normQuery.contains(normSlug) && normSlug.length >= 4) -> 50
                else -> 0
            }
            if (score > 0) {
                candidates.add(score to fullUrl)
            }
        }

        return candidates.maxByOrNull { it.first }?.second
    }

    private fun ensurePerformerPresentOnScenes(
        scenes: List<StashScene>,
        cleanPerformerName: String
    ): List<StashScene> {
        if (cleanPerformerName.isBlank()) return scenes
        val slug = cleanPerformerName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        val fallbackPerformer = StashPerformer(
            id = "sexmex:${slug.ifBlank { UUID.randomUUID().toString() }}",
            name = cleanPerformerName,
            gender = "FEMALE",
            imageUrl = null
        )
        return scenes.map { scene ->
            if (scene.femalePerformers.isEmpty()) {
                scene.copy(femalePerformers = listOf(fallbackPerformer))
            } else {
                scene
            }
        }
    }

    suspend fun scrapePerformerScenes(
        performerName: String,
        rawPerformerId: String? = null
    ): SexMexScenesPage {
        val cleanName = normalizePerformerName(performerName).ifBlank { performerName.trim() }
        if (cleanName.isBlank()) return SexMexScenesPage(emptyList(), null, null)

        val directUrlCandidate = rawPerformerId?.trim()
            ?.takeIf {
                (it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)) &&
                    it.contains("sexmex", ignoreCase = true)
            }

        val cacheKey = "${cleanName.lowercase()}|${directUrlCandidate.orEmpty().lowercase()}"
        performerScenesCache[cacheKey]?.takeIf { it.isValid() }?.let {
            return it.data
        }

        // 1. Direct SexMex performer profile URL if already known
        if (!directUrlCandidate.isNullOrBlank()) {
            val directPage = scrapeSexMexPageWithPagination(directUrlCandidate)
            if (directPage.scenes.isNotEmpty()) {
                val result = SexMexScenesPage(
                    scenes = ensurePerformerPresentOnScenes(directPage.scenes, cleanName),
                    nextPageUrl = directPage.nextPageUrl,
                    resolvedUrl = directUrlCandidate
                )
                performerScenesCache[cacheKey] = CacheEntry(result)
                return result
            }
        }

        val normQuery = collapseAlphanumeric(cleanName)
        var searchDirectScenes: List<StashScene> = emptyList()
        var searchDirectNextPage: String? = null

        // 2. Search SexMex tour/search.php and resolve best matching /models/ profile URL
        try {
            val searchUrl = "$BASE_URL/tour/search.php?query=${URLEncoder.encode(cleanName, "UTF-8")}"
            Log.d(TAG, "Searching SexMex performer scenes: $searchUrl")
            val html = NetworkClient.getHtml(searchUrl)
            if (html.isNotEmpty()) {
                val matchedModelUrl = resolveBestModelUrlFromSearchHtml(html, searchUrl, cleanName)
                if (!matchedModelUrl.isNullOrBlank()) {
                    val modelPage = scrapeSexMexPageWithPagination(matchedModelUrl)
                    if (modelPage.scenes.isNotEmpty()) {
                        val result = SexMexScenesPage(
                            scenes = ensurePerformerPresentOnScenes(modelPage.scenes, cleanName),
                            nextPageUrl = modelPage.nextPageUrl,
                            resolvedUrl = matchedModelUrl
                        )
                        performerScenesCache[cacheKey] = CacheEntry(result)
                        return result
                    }
                }
                val doc = Jsoup.parse(html, searchUrl)
                searchDirectScenes = parseScenesFromHtml(doc, searchUrl).distinctBy { it.id }
                searchDirectNextPage = extractNextPageUrl(doc, searchUrl)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error searching SexMex performer '$cleanName'", e)
        }

        // 3. Direct slug URL fallbacks (e.g., /tour/models/hilaryrhodes.html)
        val collapsedSlug = normQuery
        val hyphenSlug = cleanName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        val underscoreSlug = cleanName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        val candidateModelUrls = linkedSetOf<String>().apply {
            if (collapsedSlug.isNotBlank()) add("$BASE_URL/tour/models/$collapsedSlug.html")
            if (hyphenSlug.isNotBlank()) add("$BASE_URL/tour/models/$hyphenSlug.html")
            if (underscoreSlug.isNotBlank()) add("$BASE_URL/tour/models/$underscoreSlug.html")
            if (collapsedSlug.isNotBlank()) add("$BASE_URL/tour/models/$collapsedSlug/")
        }

        for (candidateUrl in candidateModelUrls) {
            val page = scrapeSexMexPageWithPagination(candidateUrl)
            if (page.scenes.isNotEmpty()) {
                val result = SexMexScenesPage(
                    scenes = ensurePerformerPresentOnScenes(page.scenes, cleanName),
                    nextPageUrl = page.nextPageUrl,
                    resolvedUrl = candidateUrl
                )
                performerScenesCache[cacheKey] = CacheEntry(result)
                return result
            }
        }

        // 4. Fallback to direct scenes parsed from SexMex search page
        val filteredSearchScenes = if (normQuery.length >= 3) {
            val matched = searchDirectScenes.filter { scene ->
                scene.femalePerformers.any { perf ->
                    val normPerf = collapseAlphanumeric(perf.name)
                    normPerf == normQuery || normPerf.contains(normQuery) || normQuery.contains(normPerf)
                } || collapseAlphanumeric(scene.title).contains(normQuery)
            }
            matched.ifEmpty { searchDirectScenes }
        } else {
            searchDirectScenes
        }

        val finalPage = SexMexScenesPage(
            scenes = ensurePerformerPresentOnScenes(filteredSearchScenes, cleanName),
            nextPageUrl = searchDirectNextPage,
            resolvedUrl = null
        )
        if (finalPage.scenes.isNotEmpty()) {
            performerScenesCache[cacheKey] = CacheEntry(finalPage)
        }
        return finalPage
    }

    suspend fun getLatestSexMexScenesWithPagination(): SexMexScenesPage {
        return getSexMexScenesWithPagination(SexMexSortMode.LEAST)
    }

    suspend fun getSexMexScenesWithPagination(
        sortMode: SexMexSortMode = SexMexSortMode.LEAST
    ): SexMexScenesPage {
        sortedScenesPageCache[sortMode]?.takeIf { it.isValid(5 * 60 * 1000L) }?.let {
            return it.data
        }

        if (sortMode == SexMexSortMode.LEAST) {
            val scenes = mutableListOf<StashScene>()
            var nextPageUrl: String? = null
            val candidateUrls = listOf(
                "$BASE_URL/tour/categories/movies.html",
                "$BASE_URL/tour/"
            )
            for (url in candidateUrls) {
                try {
                    Log.d(TAG, "Fetching Least SexMex scenes from: $url")
                    val html = NetworkClient.getHtml(url)
                    if (html.isNotEmpty()) {
                        val doc = Jsoup.parse(html, url)
                        val parsed = parseScenesFromHtml(doc, url)
                        if (parsed.isNotEmpty()) {
                            scenes.addAll(parsed)
                            nextPageUrl = extractNextPageUrl(doc, url)
                            break
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error fetching Least SexMex scenes from $url", e)
                }
            }

            val distinct = scenes.distinctBy { it.id }
            val pageResult = SexMexScenesPage(distinct, nextPageUrl)
            if (distinct.isNotEmpty()) {
                sortedScenesPageCache[SexMexSortMode.LEAST] = CacheEntry(pageResult)
            }
            return pageResult
        }

        // HOTTEST_VIDEOS: discover Hottest / Most Viewed link from landing/movies HTML first, then fallbacks
        val discoveredLinks = linkedSetOf<String>()
        var fallbackLeastPage: SexMexScenesPage? = null
        val leastIds = sortedScenesPageCache[SexMexSortMode.LEAST]?.data?.scenes?.map { it.id }?.toList().orEmpty()

        for (seedUrl in listOf("$BASE_URL/tour/categories/movies.html", "$BASE_URL/tour/")) {
            try {
                val html = NetworkClient.getHtml(seedUrl)
                if (html.isNotEmpty()) {
                    val doc = Jsoup.parse(html, seedUrl)
                    val anchors = doc.select("a[href]")
                    val prioritized = anchors.mapNotNull { el ->
                        val text = el.text().trim().lowercase()
                        val href = (el.attr("abs:href").ifBlank { el.attr("href") }).trim()
                        val full = normalizeUrl(href) ?: return@mapNotNull null
                        if (!full.contains("sexmex.xxx", ignoreCase = true) || full.contains("/updates/", ignoreCase = true)) {
                            return@mapNotNull null
                        }
                        val score = when {
                            text.contains("hottest video") || full.contains("hottest-video", ignoreCase = true) -> 100
                            text.contains("hottest") || full.contains("hottest", ignoreCase = true) -> 90
                            text.contains("most viewed") || full.contains("most-viewed", ignoreCase = true) || full.contains("most_viewed", ignoreCase = true) -> 80
                            full.contains("_v.html", ignoreCase = true) || full.contains("sort=views", ignoreCase = true) -> 75
                            text.contains("popular") || full.contains("popular", ignoreCase = true) || text.contains("top rated") -> 65
                            else -> 0
                        }
                        if (score > 0) score to full else null
                    }.sortedByDescending { it.first }
                    prioritized.forEach { discoveredLinks.add(it.second) }

                    if (fallbackLeastPage == null) {
                        val parsedLeast = parseScenesFromHtml(doc, seedUrl).distinctBy { it.id }
                        if (parsedLeast.isNotEmpty()) {
                            fallbackLeastPage = SexMexScenesPage(parsedLeast, extractNextPageUrl(doc, seedUrl))
                            if (sortedScenesPageCache[SexMexSortMode.LEAST] == null) {
                                sortedScenesPageCache[SexMexSortMode.LEAST] = CacheEntry(fallbackLeastPage)
                            }
                        }
                    }
                    if (discoveredLinks.isNotEmpty()) break
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error inspecting SexMex links from $seedUrl", e)
            }
        }

        val candidateHottestUrls = linkedSetOf<String>().apply {
            addAll(discoveredLinks)
            add("$BASE_URL/tour/categories/movies_1_v.html")
            add("$BASE_URL/tour/categories/hottest.html")
            add("$BASE_URL/tour/categories/hottest-videos.html")
            add("$BASE_URL/tour/categories/most-viewed.html")
            add("$BASE_URL/tour/categories/popular.html")
            add("$BASE_URL/tour/categories/movies.html?sort=views")
            add("$BASE_URL/tour/categories/movies.html?sort=popular")
            add("$BASE_URL/tour/hottest/")
            add("$BASE_URL/tour/most-viewed/")
        }

        var bestPage: SexMexScenesPage? = null
        var hasDistinctHottest = false
        val baselineIds = leastIds.ifEmpty { fallbackLeastPage?.scenes?.map { it.id }.orEmpty() }

        for (url in candidateHottestUrls) {
            try {
                Log.d(TAG, "Fetching Hottest Videos SexMex scenes from: $url")
                val html = NetworkClient.getHtml(url)
                if (html.isNotEmpty()) {
                    val doc = Jsoup.parse(html, url)
                    val parsed = parseScenesFromHtml(doc, url).distinctBy { it.id }
                    if (parsed.isNotEmpty()) {
                        val candidatePage = SexMexScenesPage(parsed, extractNextPageUrl(doc, url))
                        if (bestPage == null) bestPage = candidatePage
                        val parsedIds = parsed.map { it.id }
                        if (baselineIds.isNotEmpty() && parsedIds != baselineIds) {
                            bestPage = candidatePage
                            hasDistinctHottest = true
                            break
                        } else if (baselineIds.isEmpty() && url !in listOf("$BASE_URL/tour/categories/movies.html", "$BASE_URL/tour/")) {
                            bestPage = candidatePage
                            hasDistinctHottest = true
                            break
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error fetching Hottest Videos SexMex scenes from $url", e)
            }
        }

        val finalPage = bestPage ?: fallbackLeastPage ?: SexMexScenesPage(emptyList(), null)
        if (finalPage.scenes.isNotEmpty() && hasDistinctHottest) {
            sortedScenesPageCache[SexMexSortMode.HOTTEST_VIDEOS] = CacheEntry(finalPage)
        }
        return finalPage
    }

    suspend fun getLatestSexMexScenes(): List<StashScene> {
        return getSexMexScenesWithPagination(SexMexSortMode.LEAST).scenes
    }

    private suspend fun fetchModelAvatarFast(modelUrl: String, modelName: String): String? {
        modelAvatarCache[modelUrl]?.let { return it }

        var avatarUrl: String? = null
        try {
            val html = NetworkClient.getHtml(modelUrl)
            if (html.isNotEmpty()) {
                // 1. Ultra-fast Regex match (0.1ms)
                val m = FAST_AVATAR_REGEX.find(html) ?: FAST_AVATAR_FALLBACK_REGEX.find(html) ?: FAST_CONTENTTHUMBS_REGEX.find(html)
                if (m != null && m.groupValues.size > 1) {
                    avatarUrl = extractCleanUrlFromSrcset(m.groupValues[1]) ?: m.groupValues[1]
                }

                // 2. Fallback to Jsoup only if regex didn't find it
                if (avatarUrl.isNullOrBlank()) {
                    val modelDoc = Jsoup.parse(html, modelUrl)
                    val imgEl = modelDoc.selectFirst("img.model_bio_thumb, .profile-pic img, img[alt*='$modelName'], img[src*='contentthumbs']")
                    avatarUrl = imgEl?.attr("src")?.ifEmpty { null }
                        ?: extractCleanUrlFromSrcset(modelDoc.selectFirst("picture source")?.attr("srcset"))
                }

                avatarUrl = normalizeUrl(avatarUrl)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching model avatar for $modelName", e)
        }

        if (!avatarUrl.isNullOrBlank()) {
            modelAvatarCache[modelUrl] = avatarUrl
        }
        return avatarUrl
    }

    private fun parseScenesFromHtml(doc: org.jsoup.nodes.Document, sourceUrl: String): List<StashScene> {
        val scenes = mutableListOf<StashScene>()
        val updateLinks = doc.select("a[href*='/updates/'], a[href*='/tour/updates/']")
        val seenUrls = mutableSetOf<String>()
        val pageText = doc.text()

        // Build a page-wide lookup of spaced model names -> collapsed alphanumeric key
        val pageSpacedLookup = mutableMapOf<String, String>()
        for (modelEl in doc.select("a[href*='/models/'], a.modelnamesut")) {
            val candidates = listOf(
                modelEl.text().trim(),
                modelEl.attr("title").trim(),
                modelEl.selectFirst("img")?.attr("alt")?.trim().orEmpty()
            )
            for (cand in candidates) {
                if (cand.contains(" ") && cand.length in 4..45 && !cand.contains("Models", ignoreCase = true)) {
                    val splitParts = cand.split(Regex(",|\\s+&\\s+|\\s+and\\s+|\\s+And\\s+|\\s+feat\\.?\\s+|\\s*-\\s*"))
                    for (part in splitParts) {
                        val trimmed = part.trim()
                        if (trimmed.contains(" ") && trimmed.length in 4..35) {
                            val key = collapseAlphanumeric(trimmed)
                            if (key.length >= 4) {
                                pageSpacedLookup[key] = toCleanTitleCase(trimmed)
                            }
                        }
                    }
                }
            }
        }

        for (link in updateLinks) {
            val rawHref = link.attr("abs:href").ifEmpty { link.attr("href") }
            val sceneUrl = normalizeUrl(rawHref) ?: continue
            if (sceneUrl.isBlank() || seenUrls.contains(sceneUrl)) continue

            // Resolve the card container first so split image/title <a href="/updates/..."> links share full card metadata
            val container = link.parents().firstOrNull {
                it.hasClass("update_thumb") ||
                    it.hasClass("thumb") ||
                    it.hasClass("thumbs") ||
                    it.hasClass("col-lg-4") ||
                    it.hasClass("col-md-4") ||
                    it.hasClass("col-sm-6") ||
                    it.hasClass("scene-card") ||
                    it.tagName() == "article" ||
                    it.selectFirst(".scene-date") != null
            } ?: link.parent()

            // Determine title from link or its enclosing card container
            var rawTitle = link.attr("title").trim()
            if (rawTitle.isEmpty()) {
                rawTitle = link.selectFirst("h3, h4, h5, .scene-title, .update-title, img[alt]")?.text()?.trim()
                    ?.ifEmpty { link.selectFirst("img")?.attr("alt")?.trim() }
                    ?: ""
            }
            if (rawTitle.isEmpty() && container != null) {
                rawTitle = container.selectFirst("h3, h4, h5, .scene-title, .update-title, a[href*='/updates/'][title]")?.let { el ->
                    el.attr("title").trim().ifEmpty { el.text().trim() }
                }?.ifEmpty {
                    container.select("a[href*='/updates/'], a[href*='/tour/updates/']")
                        .map { it.text().trim() }
                        .firstOrNull { it.isNotEmpty() }
                        ?: container.selectFirst("img[alt]")?.attr("alt")?.trim()
                } ?: ""
            }

            // Decode basic HTML entities that might appear in title
            rawTitle = rawTitle
                .replace("&rsquo;", "'")
                .replace("&lsquo;", "'")
                .replace("&rdquo;", "\"")
                .replace("&ldquo;", "\"")
                .replace("&amp;", "&")

            var cleanTitle = rawTitle
            val actorsFromTitleList = mutableListOf<String>()
            var extractedDateFromTitle: String? = null

            fun processPart(part: String) {
                val trimmed = part.trim()
                if (containsDatePattern(trimmed)) {
                    extractedDateFromTitle = formatToYyyyMmDd(trimmed)
                } else if (trimmed.isNotEmpty()) {
                    actorsFromTitleList.add(trimmed)
                }
            }

            // Split rawTitle by the dots
            val titleParts = if (rawTitle.contains(" . ")) {
                rawTitle.split(" . ")
            } else if (rawTitle.contains(" .")) {
                rawTitle.split(" .")
            } else if (rawTitle.contains(".")) {
                val parts = rawTitle.split(".")
                // If parts look like date digits, don't split! (e.g. 10.24.2024)
                if (parts.all { it.trim().all { c -> c.isDigit() } }) {
                    listOf(rawTitle)
                } else {
                    parts
                }
            } else {
                listOf(rawTitle)
            }

            if (titleParts.size > 1) {
                for (part in titleParts) {
                    processPart(part)
                }

                // Determine the clean title: first part that is not a date
                val nonDateParts = titleParts.filter { !containsDatePattern(it) && it.isNotBlank() }
                if (nonDateParts.isNotEmpty()) {
                    cleanTitle = nonDateParts[0].trim()
                }
            } else {
                // Single part, check if it contains a date
                val m = NUMERIC_DATE_REGEX.find(rawTitle) ?: TEXT_MONTH_DATE_REGEX.find(rawTitle)
                if (m != null) {
                    extractedDateFromTitle = formatToYyyyMmDd(m.value)
                    cleanTitle = rawTitle.replace(m.value, "").replace(Regex("""\s+-\s+|\s+\.\s+|\s+&\s+"""), " ").trim()
                }
            }

            // Cover thumbnail (supports srcset with multiple descriptors + container fallback)
            val rawCoverCandidate = extractCleanUrlFromSrcset(link.selectFirst("picture source")?.attr("srcset"))
                ?: link.selectFirst("img")?.let { img ->
                    img.attr("data-src").ifBlank { img.attr("src") }
                }?.takeIf { it.isNotBlank() }
                ?: extractCleanUrlFromSrcset(container?.selectFirst("picture source")?.attr("srcset"))
                ?: container?.selectFirst("img")?.let { img ->
                    img.attr("data-src").ifBlank { img.attr("src") }
                }?.takeIf { it.isNotBlank() }

            val cleanCoverUrl = normalizeUrl(rawCoverCandidate)

            // Date and details from sibling / parent container
            var dateStr = container?.selectFirst(".scene-date, time, .date, .update-date")?.text()?.trim()
            val descr = container?.selectFirst(".scene-descr, .description, p")?.text()?.trim()

            // Process and format extracted date
            if (!dateStr.isNullOrBlank()) {
                dateStr = formatToYyyyMmDd(dateStr)
            } else if (!extractedDateFromTitle.isNullOrBlank()) {
                dateStr = extractedDateFromTitle
            }

            // Enrich lookup with spaced actor names found in the scene's title parts
            val cardSpacedLookup = HashMap(pageSpacedLookup)
            for (actorPart in actorsFromTitleList) {
                val splitActors = actorPart.split(Regex(",|\\s+&\\s+|\\s+and\\s+|\\s+And\\s+"))
                for (a in splitActors) {
                    val trimmed = a.trim()
                    if (trimmed.contains(" ") && !trimmed.equals(cleanTitle, ignoreCase = true)) {
                        val key = collapseAlphanumeric(trimmed)
                        if (key.length >= 4) {
                            cardSpacedLookup[key] = toCleanTitleCase(trimmed)
                        }
                    }
                }
            }

            val cardContextTexts = buildList {
                if (rawTitle.isNotBlank()) add(rawTitle)
                if (!descr.isNullOrBlank()) add(descr)
                if (container != null) add(container.text())
                add(pageText)
            }

            // Performers in scene - strict filter to exclude any scene update links (/updates/)
            val performerElements = container?.select("a[href*='/models/'], a.modelnamesut")
                ?.filter { el ->
                    val href = el.attr("href")
                    !href.contains("/updates/", ignoreCase = true) && !href.contains("/tour/updates/", ignoreCase = true)
                } ?: emptyList()

            val performersList = mutableListOf<String>()
            val seenPerformerKeys = mutableSetOf<String>()

            fun addNormalizedPerformer(rawCandidate: String) {
                val splitNames = rawCandidate.split(Regex(",|\\s+&\\s+|\\s+and\\s+|\\s+And\\s+"))
                for (name in splitNames) {
                    val cleanName = normalizePerformerName(
                        rawInput = name.trim(),
                        spacedLookup = cardSpacedLookup,
                        contextTexts = cardContextTexts
                    )
                    val key = collapseAlphanumeric(cleanName)
                    if (
                        cleanName.isNotBlank() &&
                        cleanName.length > 2 &&
                        key.length >= 3 &&
                        !cleanName.equals(cleanTitle, ignoreCase = true) &&
                        !cleanName.equals("Models", ignoreCase = true) &&
                        seenPerformerKeys.add(key)
                    ) {
                        performersList.add(cleanName)
                    }
                }
            }

            for (linkEl in performerElements) {
                val rawName = extractCandidateNameFromLink(
                    linkEl = linkEl,
                    spacedLookup = cardSpacedLookup,
                    contextTexts = cardContextTexts
                )
                if (!rawName.isNullOrBlank()) {
                    addNormalizedPerformer(rawName)
                }
            }

            // Also check performers parsed from the title separator (in case links were missing or incomplete)
            if (performersList.isEmpty()) {
                for (name in actorsFromTitleList) {
                    if (!name.trim().equals(cleanTitle, ignoreCase = true)) {
                        addNormalizedPerformer(name)
                    }
                }
            }

            val performers = performersList.map {
                val slug = it.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
                StashPerformer(
                    id = "sexmex:${slug.ifBlank { UUID.randomUUID().toString() }}",
                    name = it,
                    gender = "FEMALE",
                    imageUrl = null
                )
            }

            if (cleanTitle.isNotBlank() && !cleanCoverUrl.isNullOrBlank()) {
                seenUrls.add(sceneUrl)
                scenes.add(
                    StashScene(
                        id = sceneUrl,
                        title = cleanTitle,
                        details = descr?.trim()?.takeIf { it.isNotEmpty() },
                        date = dateStr?.ifBlank { null },
                        studioId = "sexmex",
                        studioName = "SexMex",
                        studioLogo = SEXMEX_LOGO_URL,
                        coverUrl = cleanCoverUrl,
                        femalePerformers = performers
                    )
                )
            }
        }
        return scenes
    }

    suspend fun fetchFreshCoverUrl(sceneUrl: String): String? {
        try {
            val html = NetworkClient.getHtml(sceneUrl)
            if (html.isEmpty()) return null

            // 1. Fast Regex attempt (0.1 ms)
            var coverUrl = extractCleanUrlFromSrcset(FAST_PICTURE_SRCSET_REGEX.find(html)?.groupValues?.getOrNull(1))
                ?: FAST_CONTENTTHUMBS_REGEX.find(html)?.groupValues?.getOrNull(1)

            // 2. Jsoup Fallback
            if (coverUrl.isNullOrEmpty()) {
                val doc = Jsoup.parse(html, sceneUrl)
                coverUrl = extractCleanUrlFromSrcset(doc.selectFirst("picture source")?.attr("srcset"))
                if (coverUrl.isNullOrEmpty()) {
                    coverUrl = doc.selectFirst("img[src*='contentthumbs'], .update_thumb img, img.scene-cover")?.attr("src")
                }
                if (coverUrl.isNullOrEmpty()) {
                    coverUrl = doc.selectFirst("meta[property='og:image']")?.attr("content")
                }
            }

            return normalizeUrl(coverUrl)
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching fresh cover for $sceneUrl", e)
            return null
        }
    }
}
