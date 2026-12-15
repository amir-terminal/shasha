package app.shasha.core.service

import app.shasha.core.model.Channel
import app.shasha.core.model.EpgChannel

enum class MatchMethod { MANUAL, TVG_ID, TVG_ID_IGNORE_CASE, NAME }

/** A guide channel matched to a playlist channel. [confidence] is 0–100 (Guide matching: accept all ≥ 90). */
data class EpgMatch(val epgChannelId: String, val method: MatchMethod, val confidence: Int)

/**
 * Links playlist channels to guide channels.
 *
 * Order: manual map (the user's choice always wins) → exact `tvg-id` → `tvg-id` ignoring case →
 * normalized name (display names vs channel name and `tvg-name`).
 *
 * @param manualMap stable channel key → guide channel id (from Channel manager › Guide matching).
 */
class ChannelMatcher(epgChannels: Collection<EpgChannel>, private val manualMap: Map<String, String> = emptyMap()) {

    private val ids: Set<String> = epgChannels.mapTo(HashSet()) { it.id }
    private val idsLower: Map<String, String> = epgChannels.associateBy({ it.id.lowercase() }, { it.id })
    private val byName: Map<String, List<String>> = buildMap<String, MutableList<String>> {
        for (c in epgChannels) {
            val keys = (c.displayNames + c.id).map(NameNormalizer::channelKey).filter { it.isNotEmpty() }.toSet()
            for (k in keys) getOrPut(k) { ArrayList() }.let { if (c.id !in it) it += c.id }
        }
    }

    fun match(channel: Channel): EpgMatch? {
        manualMap[ChannelKeys.stable(channel)]?.let { return EpgMatch(it, MatchMethod.MANUAL, 100) }
        channel.tvgId?.trim()?.takeIf { it.isNotEmpty() }?.let { id ->
            if (id in ids) return EpgMatch(id, MatchMethod.TVG_ID, 100)
            idsLower[id.lowercase()]?.let { return EpgMatch(it, MatchMethod.TVG_ID_IGNORE_CASE, 98) }
        }
        for (name in listOfNotNull(channel.tvgName, channel.name)) {
            val key = NameNormalizer.channelKey(name)
            if (key.isEmpty()) continue
            val hits = byName[key] ?: continue
            // A unique name match is reliable; an ambiguous one needs the user's review.
            return EpgMatch(hits.first(), MatchMethod.NAME, if (hits.size == 1) 92 else 70)
        }
        return null
    }
}

object ChannelKeys {
    /**
     * Stable key for per-profile edits, favourites and manual matches: `tvg-id` if present,
     * else `sourceId + normalized name`. Survives playlist refreshes.
     */
    fun stable(channel: Channel): String =
        channel.tvgId?.trim()?.takeIf { it.isNotEmpty() }?.let { "id:${it.lowercase()}" }
            ?: "name:${channel.sourceId}:${NameNormalizer.channelKey(channel.name)}"
}
