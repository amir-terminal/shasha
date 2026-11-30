package app.shasha.core.service

/**
 * Builds the Live TV list from channels of every source (milestone 5).
 *
 * Duplicates across sources share a [mergeKey]: the guide id when there is one, else the normalized name +
 * group (the same rule as [DuplicateMerger], without its transitive links so it can be stored per row and
 * grouped in SQL). The first row in source order is the *primary* one: it decides the group, name and
 * number shown; the others are extra streams for the Stream error fallback.
 */
object LiveIndex {

    fun mergeKey(tvgId: String?, name: String, group: String?): String {
        tvgId?.trim()?.takeIf { it.isNotEmpty() }?.let { return "id:" + it.lowercase() }
        return "name:" + NameNormalizer.channelKey(name) + "|" + NameNormalizer.channelKey(group.orEmpty())
    }

    /** One stored channel row, in source order then playlist position. */
    data class Row(val id: Long, val mergeKey: String, val playlistNumber: Int?)

    /** What [index] decides for one row. */
    data class Entry(val id: Long, val primary: Boolean, val number: Int, val ordinal: Int)

    /**
     * Picks the primary row per merge key and gives every channel a number.
     *
     * Playlist numbers (`tvg-chno`) are kept when they are positive and not taken yet. Channels without
     * one get the lowest free number after the previous channel's number, so a list numbered 101, 102…
     * keeps counting from there. Merged rows share their primary's number.
     *
     * @param rows every committed channel row, in source order then position.
     */
    fun index(rows: List<Row>): List<Entry> {
        val primaries = LinkedHashMap<String, Row>()
        for (r in rows) primaries.putIfAbsent(r.mergeKey, r)

        val taken = HashSet<Int>()
        primaries.values.forEach { r -> r.playlistNumber?.takeIf { it > 0 }?.let { taken.add(it) } }
        val claimed = HashSet<Int>()
        val numbers = HashMap<String, Int>()
        var last = 0
        for (r in primaries.values) {
            val wanted = r.playlistNumber?.takeIf { it > 0 && claimed.add(it) }
            val n = wanted ?: run {
                var c = last + 1
                while (c in taken || c in claimed) c++
                claimed.add(c)
                c
            }
            numbers[r.mergeKey] = n
            last = n
        }
        val ordinals = primaries.keys.withIndex().associate { (i, k) -> k to i }
        return rows.map { r ->
            Entry(r.id, primaries[r.mergeKey]?.id == r.id, numbers.getValue(r.mergeKey), ordinals.getValue(r.mergeKey))
        }
    }
}

/** Number entry in the player and Live TV (05-04): up to 3 digits, committed after a pause. */
object QuickZap {
    const val MAX_DIGITS = 3
    const val COMMIT_AFTER_MS = 1_500L

    /** Adds a digit; a 4th digit starts over. */
    fun type(entered: String, digit: Int): String {
        require(digit in 0..9)
        return (if (entered.length >= MAX_DIGITS) "" else entered) + digit
    }

    /** Channel numbers starting with what was typed, closest first ("20" → 20, 201, 202…). */
    fun matches(entered: String, numbers: Collection<Int>, limit: Int = 3): List<Int> {
        val n = entered.trimStart('0')
        if (n.isEmpty()) return emptyList()
        return numbers.filter { it.toString().startsWith(n) }.sortedWith(compareBy({ it.toString().length }, { it })).take(limit)
    }

    /** The channel to open when the entry commits: the exact number, else the first match, else null. */
    fun target(entered: String, numbers: Collection<Int>): Int? {
        val n = entered.trimStart('0').toIntOrNull() ?: return null
        return if (n in numbers) n else matches(entered, numbers, 1).firstOrNull()
    }
}
