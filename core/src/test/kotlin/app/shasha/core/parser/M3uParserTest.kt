package app.shasha.core.parser

import app.shasha.core.Fixtures
import app.shasha.core.model.Quality
import app.shasha.core.model.StreamFormat
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import okio.source
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class M3uParserTest {

    private fun parse(fixture: String, parser: M3uParser = M3uParser()): Pair<M3uHeader?, List<M3uEntry>> {
        var header: M3uHeader? = null
        val entries = ArrayList<M3uEntry>()
        Fixtures.stream(fixture).source().buffer().use { parser.parse(it, { h -> header = h }) { e -> entries += e } }
        return header to entries
    }

    @Test
    fun `parses header EPG urls and standard attributes`() {
        val (header, entries) = parse("m3u/basic.m3u")
        assertEquals(
            listOf("http://epg.example.invalid/guide.xml.gz", "http://epg.example.invalid/extra.xml"),
            header!!.epgUrls,
        )
        assertEquals(4, entries.size)

        val n24 = entries[0]
        assertEquals("News 24", n24.title)
        assertEquals("news24.test", n24.tvgId)
        assertEquals("http://logos.example.invalid/n24.png", n24.logo)
        assertEquals(101, n24.number)
        assertEquals("News", n24.group)
        assertEquals("default", n24.catchup!!.mode)
        assertEquals(7, n24.catchup!!.days)
        assertEquals(M3uKind.LIVE, n24.kind)
        assertEquals(-1.0, n24.durationSecs)
    }

    @Test
    fun `reads EXTVLCOPT headers, tvg-shift and quality`() {
        val (_, entries) = parse("m3u/basic.m3u")
        val sports = entries[2]
        assertEquals(mapOf("User-Agent" to "TestAgent/1.0", "Referer" to "http://ref.example.invalid/"), sports.headers)
        assertEquals(-1.5, sports.tvgShiftHours)
        val channel = sports.toChannel("src1")
        assertEquals(Quality.FHD_1080, channel.streams.single().quality)
        assertEquals(StreamFormat.HLS, channel.streams.single().format)
        assertEquals(sports.headers, channel.streams.single().headers)
    }

    @Test
    fun `classifies VOD by extension and VOD group`() {
        val (_, entries) = parse("m3u/basic.m3u")
        assertEquals(M3uKind.VOD, entries[3].kind)
        assertEquals("VOD | Action", entries[3].group)
        assertEquals(120.0, entries[3].durationSecs)
    }

    @Test
    fun `tolerates BOM, CRLF, missing header, unquoted values and commas in quotes`() {
        val (header, entries) = parse("m3u/messy.m3u")
        assertNull(header)
        assertEquals(5, entries.size)

        val first = entries[0]
        assertEquals("unquoted.test", first.tvgId)
        assertEquals("Single Quoted", first.tvgName)
        assertEquals("Kids, Family", first.group)
        assertEquals("Cartoons, Classics & More", first.title)
        assertEquals("http://stream.example.invalid/kids/1", first.url)
        assertEquals(mapOf("User-Agent" to "Pipe Agent", "Referer" to "http://ref.example.invalid/"), first.headers)
    }

    @Test
    fun `falls back to EXTGRP, handles bare URLs and keeps live groups named Movies live`() {
        val (_, entries) = parse("m3u/messy.m3u")
        val noGroup = entries[1]
        assertNull(noGroup.tvgId)
        assertEquals("Music", noGroup.group)

        val bare = entries[2]
        assertEquals("", bare.title)
        assertEquals("3.m3u8", bare.displayName)
        assertTrue(bare.headers.isEmpty())

        assertEquals(M3uKind.LIVE, entries[3].kind, "a live group called Movies must stay live")
        assertEquals(M3uKind.VOD, entries[4].kind, "/series/ path is VOD")
    }

    @Test
    fun `user group override wins`() {
        val (_, entries) = parse("m3u/messy.m3u", M3uParser(mapOf("Movies" to M3uKind.VOD)))
        assertEquals(M3uKind.VOD, entries[3].kind)
    }

    @Test
    fun `streams a 150k line playlist without loading it all`() {
        val count = 50_000
        val generated = GeneratedPlaylist(count)
        var seen = 0
        var last: M3uEntry? = null
        M3uParser().parse(generated.buffer()) { seen++; last = it }
        assertEquals(count, seen)
        assertEquals("Channel ${count - 1}", last!!.title)
        assertTrue(generated.maxBufferedBytes < 1_000_000, "generator never held the whole file")
    }

    /** Produces `#EXTM3U` + [entries] × 3 lines lazily, like a slow network body. */
    private class GeneratedPlaylist(private val entries: Int) : Source {
        private var i = -1
        var maxBufferedBytes = 0L
        override fun read(sink: Buffer, byteCount: Long): Long {
            if (i >= entries) return -1
            val chunk = Buffer()
            if (i == -1) chunk.writeUtf8("#EXTM3U\n")
            else chunk.writeUtf8(
                "#EXTINF:-1 tvg-id=\"c$i.test\" group-title=\"G${i % 40}\",Channel $i\n" +
                    "#EXTVLCOPT:http-user-agent=UA\nhttp://stream.example.invalid/live/$i.ts\n",
            )
            i++
            maxBufferedBytes = maxOf(maxBufferedBytes, chunk.size)
            val n = chunk.size
            sink.writeAll(chunk)
            return n
        }
        override fun timeout(): Timeout = Timeout.NONE
        override fun close() = Unit
    }
}
