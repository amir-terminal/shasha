package app.shasha.core.service

import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamFormat

/**
 * The order in which a live channel's streams are tried (06-03): the ranked streams first, then the
 * other format of each Xtream stream (HLS `.m3u8` ↔ MPEG-TS `.ts`), since some channels only play in one.
 * Streams that can't play in the app are left out.
 */
object FallbackPlan {

    fun attempts(ranked: List<StreamCandidate>): List<StreamCandidate> {
        val playable = ranked.filter { it.kind.playableInApp && it.url != null }
        val seen = playable.mapNotNull { it.url }.toHashSet()
        val alternates = playable.filter { it.sourceKind == SourceKind.XTREAM }.mapNotNull { c ->
            val alt = XtreamFormats.alternate(c.url!!) ?: return@mapNotNull null
            if (!seen.add(alt)) return@mapNotNull null
            c.copy(url = alt, format = StreamFormat.fromUrl(alt), detail = c.detail)
        }
        return playable + alternates
    }
}

/** Xtream live links exist as `/live/u/p/id.m3u8` and `/live/u/p/id.ts` (also without `/live`). */
object XtreamFormats {
    private val live = Regex("""^(.*/)([^/?#]+)\.(m3u8|ts)(\?[^#]*)?$""", RegexOption.IGNORE_CASE)

    /** The same stream in the other format, or null when [url] isn't a `.m3u8`/`.ts` Xtream link. */
    fun alternate(url: String): String? {
        val m = live.matchEntire(url) ?: return null
        val (base, id, ext, query) = m.destructured
        if (id.toLongOrNull() == null) return null
        val other = if (ext.equals("ts", ignoreCase = true)) "m3u8" else "ts"
        return "$base$id.$other$query"
    }
}
