package app.shasha.core.service

/** Age limits a profile can have (Settings shows "Up to 12+"). */
enum class AgeLimit(val years: Int) { ALL(0), AGE_6(6), AGE_12(12), AGE_16(16), AGE_18(18) }

/**
 * What a Kids profile may see: titles rated at or below its limit, and live groups that look like kids
 * groups. Unknown ratings are hidden from kids profiles: it is safer to miss a cartoon than to show a horror film.
 */
object KidsPolicy {
    val DEFAULT_LIMIT = AgeLimit.AGE_12

    fun allows(rating: String?, limit: AgeLimit): Boolean {
        val age = minimumAge(rating) ?: return false
        return age <= limit.years
    }

    /** Minimum age for common rating systems (MPAA, US TV, FSK, PEGI/BBFC-style numbers, "12+"). Null when unknown. */
    fun minimumAge(rating: String?): Int? {
        val r = rating?.trim()?.uppercase()?.replace('_', '-') ?: return null
        if (r.isEmpty()) return null
        WORDS[r]?.let { return it }
        WORDS[r.removePrefix("TV-").let { "TV-$it" }]?.let { return it }
        val number = Regex("""(\d{1,2})""").find(r)?.groupValues?.get(1)?.toInt() ?: return null
        return number.takeIf { it in 0..21 }
    }

    fun isKidsGroup(name: String): Boolean {
        val n = name.lowercase()
        return KIDS_WORDS.any { it in n }
    }

    private val WORDS = mapOf(
        "G" to 0, "U" to 0, "ALL" to 0, "TV-Y" to 0, "TV-G" to 0, "TP" to 0,
        "TV-Y7" to 7, "TV-Y7-FV" to 7, "PG" to 8, "TV-PG" to 8,
        "PG-13" to 13, "TV-14" to 14, "R" to 17, "NC-17" to 18, "TV-MA" to 17, "X" to 18, "XXX" to 18,
    )

    private val KIDS_WORDS = listOf(
        "kid", "child", "cartoon", "junior", "toon", "family", "anime kids",
        "أطفال", "اطفال", "كرتون", "kinder", "enfant", "infantil", "çocuk", "bambini",
    )
}
