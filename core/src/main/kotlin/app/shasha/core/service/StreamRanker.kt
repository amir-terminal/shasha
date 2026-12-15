package app.shasha.core.service

import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate

/** What the app remembers about past playback of a stream (see [StreamCandidate.historyKey]). */
interface StreamHistory {
    /** Positive when it played before, negative when it failed; 0 when unknown. */
    fun successScore(historyKey: String): Int
    /** Average time to first frame, or null when unknown. */
    fun averageStartupMs(historyKey: String): Long?

    object None : StreamHistory {
        override fun successScore(historyKey: String): Int = 0
        override fun averageStartupMs(historyKey: String): Long? = null
    }
}

/**
 * Orders streams best first:
 * 1. unsupported (P2P, YouTube) always last
 * 2. quality (4K > 1080p > 720p > SD > unknown)
 * 3. playable now (in-app before "opens outside the app")
 * 4. source order from Settings ([sourceOrder]: addon order, then Xtream, then M3U by default)
 * 5. previous success with this stream
 * 6. smaller expected startup time
 * Ties keep the input (addon) order.
 */
class StreamRanker(
    private val sourceOrder: List<String> = emptyList(),
    private val history: StreamHistory = StreamHistory.None,
) {
    fun rank(candidates: List<StreamCandidate>): List<StreamCandidate> {
        val sourceIndex = sourceOrder.withIndex().associate { (i, id) -> id to i }
        val comparator = compareBy<IndexedValue<StreamCandidate>>(
            { if (it.value.kind.supported) 0 else 1 },
            { -it.value.quality.rank },
            { if (it.value.kind.playableInApp) 0 else 1 },
            { sourceIndex[it.value.sourceId] ?: (sourceOrder.size + kindOrder(it.value.sourceKind)) },
            { -history.successScore(it.value.historyKey) },
            { history.averageStartupMs(it.value.historyKey) ?: Long.MAX_VALUE },
            { it.index },
        )
        return candidates.withIndex().sortedWith(comparator).map { it.value }
    }

    /** First stream that can play in the app, or null. */
    fun best(candidates: List<StreamCandidate>): StreamCandidate? = rank(candidates).firstOrNull { it.kind.playableInApp }

    private fun kindOrder(kind: SourceKind): Int = when (kind) {
        SourceKind.STREMIO_ADDON -> 0
        SourceKind.XTREAM -> 1
        SourceKind.M3U -> 2
        SourceKind.XMLTV -> 3
    }
}
