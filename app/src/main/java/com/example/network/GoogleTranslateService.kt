package com.example.network

import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class AppLanguageOption(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val badge: String,
    val isSystemLocale: Boolean = false
) {
    val displayTitle: String
        get() = if (nativeName.isNotBlank() && !nativeName.equals(englishName, ignoreCase = true)) {
            "$englishName ($nativeName)"
        } else {
            englishName
        }
}

/**
 * Online Google Translate service (`translate.googleapis.com/translate_a/single?client=gtx`)
 * and Android System Locale language catalog for Captions & Description Translation.
 */
object GoogleTranslateService {
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    private val translationCache = ConcurrentHashMap<String, String>()

    // Popular global language codes prioritized after the user's phone system locales
    private val POPULAR_LANGUAGE_CODES = listOf(
        "ar", "en", "ja", "es", "fr", "de", "pt", "ru", "tr", "ko",
        "zh", "it", "hi", "id", "nl", "pl", "vi", "th", "fa", "ur",
        "uk", "el", "he", "sv", "cs", "ro", "hu", "da", "fi", "no",
        "ms", "bn", "tl"
    )

    @Volatile
    private var cachedLanguageCatalog: List<AppLanguageOption>? = null

    /**
     * Builds a comprehensive list of languages by harvesting Android's available system locales
     * (`Locale.getAvailableLocales()`) and prioritizing the user's active device languages
     * (`LocaleListCompat.getDefault()`) + popular world languages at the top.
     */
    fun getSystemLanguageCatalog(): List<AppLanguageOption> {
        cachedLanguageCatalog?.let { if (it.isNotEmpty()) return it }

        val deviceCodes = LinkedHashSet<String>()
        runCatching {
            val localeList = LocaleListCompat.getDefault()
            for (i in 0 until localeList.size()) {
                val loc = localeList[i]
                val lang = loc?.language?.trim()?.lowercase(Locale.ROOT).orEmpty()
                if (lang.length in 2..3 && lang != "und") {
                    deviceCodes.add(lang)
                }
            }
        }

        val byCode = LinkedHashMap<String, AppLanguageOption>()

        fun registerLocale(locale: Locale) {
            val rawLang = locale.language?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (rawLang.length !in 2..3 || rawLang == "und" || rawLang == "root") return
            val normalizedCode = when (rawLang) {
                "iw" -> "he"
                "in" -> "id"
                "ji" -> "yi"
                else -> rawLang
            }
            if (byCode.containsKey(normalizedCode)) return

            val canonicalLocale = Locale.forLanguageTag(normalizedCode)
            val englishName = canonicalLocale.getDisplayLanguage(Locale.ENGLISH)
                .trim()
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ENGLISH) else it.toString() }
            if (englishName.isBlank() || englishName.equals(normalizedCode, ignoreCase = true)) return

            val nativeName = canonicalLocale.getDisplayLanguage(canonicalLocale)
                .trim()
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(canonicalLocale) else it.toString() }

            val badge = normalizedCode.take(2).uppercase(Locale.ENGLISH)
            byCode[normalizedCode] = AppLanguageOption(
                code = normalizedCode,
                englishName = englishName,
                nativeName = nativeName,
                badge = badge,
                isSystemLocale = normalizedCode in deviceCodes
            )
        }

        // 1. Register user's phone system languages first
        for (code in deviceCodes) {
            registerLocale(Locale.forLanguageTag(code))
        }

        // 2. Register popular languages so they are always guaranteed to exist
        for (code in POPULAR_LANGUAGE_CODES) {
            registerLocale(Locale.forLanguageTag(code))
        }

        // 3. Harvest all available languages from the Android runtime/device
        runCatching {
            for (locale in Locale.getAvailableLocales()) {
                registerLocale(locale)
            }
        }

        val popularIndexMap = POPULAR_LANGUAGE_CODES.withIndex().associate { (idx, code) -> code to idx }
        val sorted = byCode.values.sortedWith(
            compareBy<AppLanguageOption> { !it.isSystemLocale }
                .thenBy { popularIndexMap[it.code] ?: Int.MAX_VALUE }
                .thenBy { it.englishName.lowercase(Locale.ENGLISH) }
        )

        cachedLanguageCatalog = sorted
        return sorted
    }

    fun getLanguageDisplayName(code: String?): String {
        val clean = code?.trim()?.lowercase(Locale.ROOT)?.ifBlank { "en" } ?: "en"
        val option = getSystemLanguageCatalog().firstOrNull { it.code.equals(clean, ignoreCase = true) }
        if (option != null) return option.displayTitle
        val loc = Locale.forLanguageTag(clean)
        val en = loc.getDisplayLanguage(Locale.ENGLISH).replaceFirstChar { it.uppercase() }
        return en.ifBlank { clean.uppercase(Locale.ENGLISH) }
    }

    fun getLanguageShortName(code: String?): String {
        val clean = code?.trim()?.lowercase(Locale.ROOT)?.ifBlank { "en" } ?: "en"
        val option = getSystemLanguageCatalog().firstOrNull { it.code.equals(clean, ignoreCase = true) }
        if (option != null) return option.englishName
        val loc = Locale.forLanguageTag(clean)
        val en = loc.getDisplayLanguage(Locale.ENGLISH).replaceFirstChar { it.uppercase() }
        return en.ifBlank { clean.uppercase(Locale.ENGLISH) }
    }

    /**
     * Translates arbitrary text online using Google Translate (`client=gtx`).
     * Caches results in memory by `(targetLang, text)` for instant toggling.
     */
    suspend fun translateOnline(
        text: String,
        targetLang: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val trimmedText = text.trim()
        if (trimmedText.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty text"))
        }

        val normalizedLang = targetLang.trim().lowercase(Locale.ROOT).ifEmpty { "ar" }
        val cacheKey = "$normalizedLang:${trimmedText.hashCode()}:${trimmedText.length}"
        translationCache[cacheKey]?.let { cached ->
            return@withContext Result.success(cached)
        }

        try {
            val encodedText = URLEncoder.encode(trimmedText, "UTF-8")
            val url =
                "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$normalizedLang&dt=t&q=$encodedText"

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json,text/plain,*/*")
                .build()

            val responseBody = NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}")
                }
                response.body?.string().orEmpty()
            }

            if (responseBody.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Empty translation response"))
            }

            val rootArray = JSONArray(responseBody)
            val sentencesArray = rootArray.optJSONArray(0)
                ?: return@withContext Result.failure(IllegalStateException("Malformed translation JSON"))

            val builder = StringBuilder()
            for (i in 0 until sentencesArray.length()) {
                val segment = sentencesArray.optJSONArray(i) ?: continue
                val translatedPiece = segment.optString(0)
                if (translatedPiece.isNotEmpty() && translatedPiece != "null") {
                    builder.append(translatedPiece)
                }
            }

            val finalTranslated = builder.toString().trim()
            if (finalTranslated.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No translated text produced"))
            }

            if (translationCache.size >= 200) {
                translationCache.clear()
            }
            if (translationCache.size >= 200) {
                translationCache.clear()
            }
            translationCache[cacheKey] = finalTranslated
            Result.success(finalTranslated)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }
}
