package app.shasha.core.service

import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamFormat
import app.shasha.core.model.StreamKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class LiveIndexTest {
    private fun row(id: Long, key: String, n: Int? = null) = LiveIndex.Row(id, key, n)

    @Test
    fun `merge key prefers the guide id and ignores case, else name and group`() {
        assertEquals("id:news24.uk", LiveIndex.mergeKey(" News24.UK ", "News 24", "News"))
        assertEquals(LiveIndex.mergeKey(null, "UK: News 24 FHD", "News"), LiveIndex.mergeKey("", "News 24", "NEWS"))
        assert(LiveIndex.mergeKey(null, "News 24", "News") != LiveIndex.mergeKey(null, "News 24", "Sports"))
    }

    @Test
    fun `first row per key is primary and duplicates share its number`() {
        val e = LiveIndex.index(listOf(row(1, "a", 101), row(2, "b"), row(3, "a", 7), row(4, "c")))
        assertEquals(listOf(true, true, false, true), e.map { it.primary })
        assertEquals(listOf(101, 102, 101, 103), e.map { it.number })
        assertEquals(listOf(0, 1, 0, 2), e.map { it.ordinal })
    }

    @Test
    fun `numbers without a playlist number skip numbers used later and duplicates`() {
        // 2 is claimed by a later channel; the second "5" is a duplicate number and gets a free one.
        val e = LiveIndex.index(listOf(row(1, "a"), row(2, "b"), row(3, "c", 2), row(4, "d", 5), row(5, "e", 5)))
        assertEquals(listOf(1, 3, 2, 5, 6), e.map { it.number })
    }

    @Test
    fun `quick zap matches by prefix, closest first, and commits the exact number`() {
        val numbers = listOf(2, 20, 201, 202, 210, 3)
        assertEquals("201", QuickZap.type(QuickZap.type(QuickZap.type("", 2), 0), 1))
        assertEquals("5", QuickZap.type("201", 5))
        assertEquals(listOf(20, 201, 202), QuickZap.matches("20", numbers))
        assertEquals(20, QuickZap.target("20", numbers))
        assertEquals(201, QuickZap.target("201", numbers))
        assertEquals(210, QuickZap.target("21", numbers))
        assertNull(QuickZap.target("9", numbers))
        assertEquals(3, QuickZap.target("003", numbers))
    }

    @Test
    fun `fallback tries ranked streams, then the other Xtream format, skipping unplayable ones`() {
        val xt = StreamCandidate("x", SourceKind.XTREAM, StreamKind.DIRECT, "http://h:8080/live/u/p/201.m3u8")
        val m3u = StreamCandidate("m", SourceKind.M3U, StreamKind.DIRECT, "http://other/sp1.m3u8")
        val p2p = StreamCandidate("s", SourceKind.STREMIO_ADDON, StreamKind.P2P, infoHash = "abc")
        val plan = FallbackPlan.attempts(listOf(xt, m3u, p2p))
        assertEquals(listOf(xt.url, m3u.url, "http://h:8080/live/u/p/201.ts"), plan.map { it.url })
        assertEquals(StreamFormat.MPEG_TS, plan.last().format)
    }

    @Test
    fun `xtream alternate format only for numeric stream ids`() {
        assertEquals("http://h/u/p/12.m3u8?t=1", XtreamFormats.alternate("http://h/u/p/12.ts?t=1"))
        assertNull(XtreamFormats.alternate("http://h/live/news.m3u8"))
        assertNull(XtreamFormats.alternate("http://h/movie/u/p/12.mp4"))
    }
}
