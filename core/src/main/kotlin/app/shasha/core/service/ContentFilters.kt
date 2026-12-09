package app.shasha.core.service

/** Choices from onboarding step "Interests & cleanup" (01-07). Nothing is ever deleted: matches are hidden. */
data class CleanupChoices(
    val hideAdult: Boolean = true,
    val hideLoops: Boolean = false,
    val hideOtherLanguages: Boolean = false,
    /** ISO 639-1 codes to keep when [hideOtherLanguages] is on. */
    val keepLanguages: Set<String> = emptySet(),
)

/** What a channel group (or channel name) tells us. */
data class ContentFlags(val adult: Boolean, val loop: Boolean, val language: String?)

/**
 * Classifies groups and channel names: adult, 24/7 loop, language prefix ("UK:", "AR |", "|FR|", "DE -").
 * Adult content is also PIN-locked by the app when hidden.
 */
object ContentFilters {
    private val adultWords = Regex("""(?i)(\badult|\bxxx\b|\bporn|\b18\s*\+|\+\s*18\b|for adults|\berotic)""")
    private val loopWords = Regex("""(?i)(\b24\s*/\s*7\b|\b24-7\b|\b24x7\b)""")
    private val prefix = Regex("""^\s*[|\[(]?\s*([A-Za-z]{2,3})\s*[|\]):\-]""")

    /** Prefix → ISO 639-1 language. Country prefixes map to the main language. */
    private val prefixes = mapOf(
        "en" to "en", "uk" to "en", "gb" to "en", "us" to "en", "usa" to "en", "ca" to "en", "au" to "en",
        "ar" to "ar", "arb" to "ar", "ara" to "ar", "sa" to "ar", "eg" to "ar", "ma" to "ar", "dz" to "ar", "tn" to "ar", "ae" to "ar",
        "fr" to "fr", "fra" to "fr", "be" to "fr",
        "es" to "es", "esp" to "es", "mx" to "es", "latino" to "es",
        "de" to "de", "ger" to "de", "at" to "de", "ch" to "de",
        "tr" to "tr", "tur" to "tr",
        "pt" to "pt", "br" to "pt", "por" to "pt",
        "it" to "it", "ita" to "it",
        "nl" to "nl", "pl" to "pl", "ru" to "ru", "in" to "hi", "pk" to "ur", "ir" to "fa", "gr" to "el", "ro" to "ro",
    )

    fun flags(group: String?, name: String? = null): ContentFlags {
        val text = listOfNotNull(group, name).joinToString(" ")
        val lang = sequenceOf(group, name).filterNotNull().firstNotNullOfOrNull { languageOf(it) }
        return ContentFlags(adult = adultWords.containsMatchIn(text), loop = loopWords.containsMatchIn(text), language = lang)
    }

    /** A bare language or country code ("ar", "PT", "uk") as an ISO 639-1 language, or null. */
    fun languageOfCode(code: String): String? = prefixes[code.lowercase()]

    fun languageOf(text: String): String? {
        val m = prefix.find(text) ?: return null
        return prefixes[m.groupValues[1].lowercase()]
    }

    /** True when [choices] hide a channel in [group] called [name]. Unknown language is never hidden. */
    fun hidden(choices: CleanupChoices, group: String?, name: String? = null): Boolean {
        val f = flags(group, name)
        if (choices.hideAdult && f.adult) return true
        if (choices.hideLoops && f.loop) return true
        if (choices.hideOtherLanguages && choices.keepLanguages.isNotEmpty() && f.language != null && f.language !in choices.keepLanguages) return true
        return false
    }
}
