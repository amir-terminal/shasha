package app.shasha.tv.data

import app.shasha.core.model.Channel
import app.shasha.core.model.EpgChannel
import app.shasha.core.service.CatchupUrls
import app.shasha.core.service.ChannelMatcher
import app.shasha.tv.data.db.GuideChannelRow
import app.shasha.tv.data.db.IndexRow

/**
 * Per merged channel: its guide channel (core [ChannelMatcher]: tvg-id, then normalized name) and how
 * many days it can replay. Rows are in source order, so the first source with a match or archive wins.
 */
internal class GuideLinks(val epg: Map<String, String>, val archive: Map<String, Int>) {
    companion object {
        /** Name matches below this need the user's review in Channel manager (milestone 10). */
        const val MIN_CONFIDENCE = 90

        fun of(rows: List<IndexRow>, mergeKeys: Map<Long, String>, guide: List<GuideChannelRow>): GuideLinks {
            val matcher = ChannelMatcher(guide.map { EpgChannel(it.channelId, it.names.split('|').filter(String::isNotBlank)) })
            val epg = HashMap<String, String>()
            val archive = HashMap<String, Int>()
            for (r in rows) {
                val key = mergeKeys[r.rowId] ?: continue
                if (key !in epg && guide.isNotEmpty()) {
                    matcher.match(Channel(r.sourceId, r.name, emptyList(), r.tvgId, r.tvgName))
                        ?.takeIf { it.confidence >= MIN_CONFIDENCE }?.let { epg[key] = it.epgChannelId }
                }
                if (r.catchupDays > 0 && CatchupUrls.supports(r.catchupMode, if (r.hasCatchupSource) "x" else null)) {
                    archive[key] = maxOf(archive[key] ?: 0, r.catchupDays)
                }
            }
            return GuideLinks(epg, archive)
        }
    }
}
