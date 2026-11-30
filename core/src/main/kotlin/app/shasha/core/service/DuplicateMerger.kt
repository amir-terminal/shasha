package app.shasha.core.service

import app.shasha.core.model.Channel
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.VodItem

/** One channel shown to the user, backed by every source that carries it. [members] are in play order. */
data class MergedChannel(val key: String, val members: List<Channel>) {
    val primary: Channel get() = members.first()
    /** Preferred source first; the rest feed the Stream error fallback. */
    val streams: List<StreamCandidate> get() = members.flatMap { it.streams }
}

/** One movie or series across sources (Details › Streams merges their streams). */
data class MergedTitle(val key: String, val members: List<VodItem>) {
    val primary: VodItem get() = members.first()
}

/**
 * Merges duplicates across (and within) sources.
 *
 * Channels: same `tvg-id`, or same normalized name in the same normalized group. Links are transitive.
 * Titles: same IMDb id, else same TMDB id, else same normalized title + year + type.
 *
 * @param preferredSourceIds Settings › Live TV preferred source order; earlier plays first.
 */
class DuplicateMerger(private val preferredSourceIds: List<String> = emptyList()) {

    fun mergeChannels(channels: List<Channel>): List<MergedChannel> {
        val groups = unionBy(channels) { c ->
            listOfNotNull(
                c.tvgId?.trim()?.takeIf { it.isNotEmpty() }?.let { "id:${it.lowercase()}" },
                NameNormalizer.channelKey(c.name).takeIf { it.isNotEmpty() }
                    ?.let { "name:$it|${NameNormalizer.channelKey(c.group.orEmpty())}" },
            )
        }
        return groups.map { members ->
            val sorted = members.sortedWith(compareBy({ sourceRank(it.value.sourceId) }, { it.index })).map { it.value }
            MergedChannel(ChannelKeys.stable(sorted.first()), sorted)
        }
    }

    fun mergeTitles(items: List<VodItem>): List<MergedTitle> {
        val groups = unionBy(items) { v ->
            listOfNotNull(
                v.imdbId?.trim()?.takeIf { it.isNotEmpty() }?.let { "imdb:${it.lowercase()}" },
                v.tmdbId?.trim()?.takeIf { it.isNotEmpty() && it != "0" }?.let { "tmdb:${v.type}:$it" },
                NameNormalizer.channelKey(stripYear(v.title)).takeIf { it.isNotEmpty() }
                    ?.let { "title:${v.type}:$it:${v.year ?: yearIn(v.title) ?: ""}" },
            )
        }
        return groups.map { members ->
            val sorted = members.sortedWith(compareBy({ sourceRank(it.value.sourceId) }, { it.index })).map { it.value }
            val first = sorted.first()
            MergedTitle(first.imdbId ?: "${first.sourceId}:${first.id}", sorted)
        }
    }

    private fun sourceRank(sourceId: String): Int = preferredSourceIds.indexOf(sourceId).let { if (it < 0) Int.MAX_VALUE else it }

    /** Groups items sharing any key (union-find); groups ordered by first appearance. */
    private fun <T> unionBy(items: List<T>, keys: (T) -> List<String>): List<List<IndexedValue<T>>> {
        val parent = IntArray(items.size) { it }
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var c = x
            while (parent[c] != r) { val n = parent[c]; parent[c] = r; c = n }
            return r
        }
        val owner = HashMap<String, Int>()
        items.forEachIndexed { i, item ->
            for (k in keys(item)) {
                val o = owner[k]
                if (o == null) owner[k] = i
                else {
                    val a = find(o)
                    val b = find(i)
                    if (a != b) parent[maxOf(a, b)] = minOf(a, b)
                }
            }
        }
        val byRoot = LinkedHashMap<Int, MutableList<IndexedValue<T>>>()
        items.forEachIndexed { i, item -> byRoot.getOrPut(find(i)) { ArrayList() } += IndexedValue(i, item) }
        return byRoot.values.toList()
    }

    private val yearRegex = Regex("""[(\[]?((?:19|20)\d{2})[)\]]?\s*$""")
    private fun yearIn(title: String): Int? = yearRegex.find(title.trim())?.groupValues?.get(1)?.toIntOrNull()
    private fun stripYear(title: String): String = yearRegex.replace(title.trim(), "")
}
