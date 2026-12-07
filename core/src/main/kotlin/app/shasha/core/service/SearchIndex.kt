package app.shasha.core.service

/**
 * Search (03-05) over channel names, guide titles and movie and series titles.
 *
 * Every searchable row stores a search key ([key]: lower case, no accents, Arabic letter variants unified,
 * punctuation gone). A query matches when each of its words starts a word of the key, so "new" finds
 * "News 24" and "Sky News" but not "Renewal". The database narrows the rows with the longest word
 * ([probe] in a `LIKE`), then [matches] and [rank] decide here, so the lists are never loaded whole
 * (DATA_SOURCES.md › Search index; 1–2 GB boxes).
 */
object SearchIndex {
    /** Words searched for at most; more add nothing on a TV keyboard. */
    private const val MAX_WORDS = 5

    data class Query(val text: String, val words: List<String>) {
        /** The word given to the database: the longest narrows the most. */
        val probe: String get() = words.maxBy { it.length }
    }

    /** The search key stored next to a name. */
    fun key(name: String): String = NameNormalizer.searchKey(name)

    /** Null when there is nothing to search for (blank or only punctuation). */
    fun query(text: String): Query? {
        val words = key(text).split(' ').filter { it.isNotEmpty() }.distinct().take(MAX_WORDS)
        return if (words.isEmpty()) null else Query(text.trim(), words)
    }

    /** `LIKE` pattern for a key column written as `(' ' || searchKey)`: the probe starts a word. */
    fun likePattern(q: Query): String = "% " + escapeLike(q.probe) + "%"

    /** Escape character for [likePattern] (`LIKE ? ESCAPE '\'`). */
    const val LIKE_ESCAPE = "\\"

    private fun escapeLike(s: String) = s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    /** Every word of the query starts a word of [key]. */
    fun matches(key: String, q: Query): Boolean {
        val parts = key.split(' ')
        return q.words.all { w -> parts.any { it.startsWith(w) } }
    }

    /**
     * How well [key] answers [q]; lower is better. 0: the whole key; 1: the key starts with the query;
     * 2: the words in order at word starts; 3: anywhere at word starts; null: no match.
     */
    fun score(key: String, q: Query): Int? {
        if (!matches(key, q)) return null
        val joined = q.words.joinToString(" ")
        return when {
            key == joined -> 0
            key.startsWith(joined) -> 1
            (" $key").contains(" $joined") -> 2
            else -> 3
        }
    }

    /** The matching items, best first; ties keep their order (channel number, start time…). */
    fun <T> rank(items: List<T>, q: Query, keyOf: (T) -> String): List<T> =
        items.mapIndexedNotNull { i, item -> score(keyOf(item), q)?.let { Triple(it, i, item) } }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .map { it.third }
}
