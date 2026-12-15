package app.shasha.core.service

import java.text.Normalizer

/** Text normalization shared by channel matching, duplicate merging and search. */
object NameNormalizer {

    private val combiningMarks = Regex("""\p{Mn}+""")
    private val bracketed = Regex("""[\[({][^\])}]*[\])}]""")
    /** "UK: News", "AR | MBC", "FR - TF1" is NOT stripped ('-' is too common inside names). */
    private val countryPrefix = Regex("""^\s*[\p{L}]{2,3}\s*[:|]\s*""")
    private val qualityTags = Regex(
        """(?i)(?<![\p{L}\p{N}])(uhd|fhd|hd|sd|4k|8k|hevc|h\.?26[45]|x26[45]|2160p|1080[pi]?|720p?|576p|480p|50\s?fps|60\s?fps|hq|lq|backup|raw|vip|multi(?:audio)?)(?![\p{L}\p{N}])""",
    )
    private val nonAlnum = Regex("""[^\p{L}\p{N}]+""")
    private val spaces = Regex("""\s+""")

    /**
     * Key for matching channel names across sources and guides:
     * lowercase, no diacritics, Arabic letter variants unified, country prefixes, bracketed notes and
     * quality tags removed, punctuation dropped. "UK: News 24 FHD (backup)" → "news 24".
     */
    fun channelKey(name: String): String {
        var s = name
        s = countryPrefix.replace(s, "")
        s = bracketed.replace(s, " ")
        s = fold(s)
        s = qualityTags.replace(s, " ")
        s = nonAlnum.replace(s, " ")
        return spaces.replace(s, " ").trim()
    }

    /** Key for search: [fold] plus punctuation removed, words kept. */
    fun searchKey(text: String): String = spaces.replace(nonAlnum.replace(fold(text), " "), " ").trim()

    /** Lowercase, strip diacritics and Arabic harakat/tatweel, unify Arabic letter variants. */
    fun fold(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        val stripped = combiningMarks.replace(decomposed, "")
        val sb = StringBuilder(stripped.length)
        for (ch in stripped) {
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى' -> sb.append('ي')
                'ة' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                'ئ' -> sb.append('ي')
                'ـ' -> Unit // tatweel
                else -> sb.append(ch.lowercaseChar())
            }
        }
        return Normalizer.normalize(sb, Normalizer.Form.NFC)
    }
}
