package app.shasha.core.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneId

class CatchupUrlsTest {
    // 2026-11-25 12:00:00 UTC – 13:00, now 2026-11-25 18:30.
    private val start = Instant.parse("2026-11-25T12:00:00Z").toEpochMilli()
    private val req = CatchupUrls.Request(start, start + 3_600_000, start + 6 * 3_600_000 + 1_800_000)
    private val s = start / 1000

    @Test
    fun `xtream timeshift link from the live link`() {
        assertEquals(
            "http://tv.example.com:8080/timeshift/user/pass/60/2026-11-25:12-00/1234.ts",
            CatchupUrls.build("xtream", "http://tv.example.com:8080/live/user/pass/1234.m3u8", null, req),
        )
        // Without "live/" and with the server's time zone (London is UTC+0 in November, Paris +1).
        assertEquals(
            "http://h/timeshift/u/p/60/2026-11-25:13-00/9.ts",
            CatchupUrls.build("xc", "http://h/u/p/9.ts", null, req, serverZone = "Europe/Paris"),
        )
        assertEquals(
            "https://h/sub/timeshift/u/p/60/2026-11-25:12-00/9.ts",
            CatchupUrls.xtream("https://h/sub/live/u/p/9.ts", req, "Not/AZone"),
        )
        assertNull(CatchupUrls.build("xtream", "http://h/stream.m3u8", null, req))
    }

    @Test
    fun `default and append fill placeholders`() {
        assertEquals(
            "http://h/arch/news.m3u8?start=$s&end=${s + 3600}&dur=3600&off=${6 * 3600 + 1800}",
            CatchupUrls.build("default", "http://h/live.m3u8", "http://h/arch/news.m3u8?start={utc}&end={utcend}&dur={duration}&off={offset}", req),
        )
        assertEquals(
            "http://h/live.m3u8?ts=$s&min=60&d=2026/11/25-12:00:00",
            CatchupUrls.build("append", "http://h/live.m3u8", "?ts=\${start}&min={duration:60}&d={Y}/{m}/{d}-{H}:{M}:{S}", req),
        )
        assertEquals("x-20261125120000", CatchupUrls.fill("x-{utc:YmdHMS}", req))
        assertEquals("keep {unknown}", CatchupUrls.fill("keep {unknown}", req))
        // Default needs a template.
        assertNull(CatchupUrls.build("default", "http://h/live.m3u8", null, req))
        assertFalse(CatchupUrls.supports("default", null))
        assertTrue(CatchupUrls.supports("append", null))
        assertFalse(CatchupUrls.supports("vod", "x"))
    }

    @Test
    fun `shift and flussonic`() {
        assertEquals("http://h/live.m3u8?a=1&utc=$s&lutc=${req.nowMs / 1000}", CatchupUrls.build("shift", "http://h/live.m3u8?a=1", null, req))
        assertEquals("http://h/ch/index-$s-3600.m3u8?token=t", CatchupUrls.build("flussonic", "http://h/ch/index.m3u8?token=t", null, req))
        assertEquals("http://h/ch/video-$s-3600-fmp4.m3u8", CatchupUrls.build("fs", "http://h/ch/video-fmp4.m3u8", null, req))
        assertEquals("http://h/ch/timeshift_abs-$s.ts", CatchupUrls.build("flussonic", "http://h/ch/mpegts", null, req))
        assertNull(CatchupUrls.build("flussonic", "http://h/ch/other.ts", null, req))
        assertNull(CatchupUrls.build(null, "http://h/x", null, req))
    }
}

class GuideGridTest {
    private val m = 60_000L
    private val slot = GuideGrid.SLOT_MS

    @Test
    fun `rows fill gaps, trim overlaps and clip to the window`() {
        val row = GuideGrid.row(
            listOf(Triple(0L, 60 * m, "A"), Triple(50 * m, 90 * m, "B"), Triple(120 * m, 120 * m, "C"), Triple(200 * m, 260 * m, "D")),
            fromMs = 30 * m, toMs = 240 * m,
        )
        assertEquals(listOf("A", "B", null, "C", "D"), row.map { it.item })
        assertEquals(30 * m, row[0].startMs)
        assertEquals(50 * m, row[0].stopMs) // trimmed where B starts
        assertEquals(90 * m to 120 * m, row[2].startMs to row[2].stopMs)
        assertEquals(200 * m, row[3].stopMs) // no stop: until the next programme
        assertEquals(240 * m, row[4].stopMs) // clipped
        assertEquals(listOf<String?>(null), GuideGrid.row(emptyList<Triple<Long, Long, String>>(), 0, slot).map { it.item })
        // Gaps are cut at every hour.
        assertEquals(listOf(0L to 60 * m, 60 * m to 120 * m, 120 * m to 150 * m), GuideGrid.row(emptyList<Triple<Long, Long, String>>(), 0, 150 * m).map { it.startMs to it.stopMs })
        assertEquals(1, GuideGrid.at(row, 60 * m))
        assertEquals(0, GuideGrid.at(row, 0))
        assertEquals(4, GuideGrid.at(row, 999 * m))
    }

    @Test
    fun `one schedule decides what is on, the same rule as the grid`() {
        // A provider guide with overlaps (seen on a real Xtream server): a long show, then one starting inside it.
        val spans = listOf(Triple(120 * m, 240 * m, "Volleyball"), Triple(180 * m, 240 * m, "Cricket"), Triple(240 * m, 300 * m, "Highlights"))
        val s = GuideGrid.schedule(spans)
        assertEquals(listOf("Volleyball", "Cricket", "Highlights"), s.map { it.item })
        assertEquals(180 * m, s[0].stopMs) // the earlier show ends where the next one starts
        assertEquals("Cricket", GuideGrid.onAt(spans, 215 * m)?.item)
        assertEquals("Volleyball", GuideGrid.onAt(spans, 150 * m)?.item)
        assertEquals(240 * m, GuideGrid.onAt(spans, 215 * m)?.stopMs)
        assertNull(GuideGrid.onAt(spans, 400 * m))
        // The grid shows the same show at that moment.
        val row = GuideGrid.row(spans, 0, 300 * m)
        assertEquals("Cricket", row[GuideGrid.at(row, 215 * m)].item)
        // Same start: the first one is kept. A show with no stop runs to the next one.
        assertEquals(listOf("A", "C"), GuideGrid.schedule(listOf(Triple(0L, 30 * m, "A"), Triple(0L, 60 * m, "B"), Triple(30 * m, 30 * m, "C"), Triple(90 * m, 120 * m, "D"))).take(2).map { it.item })
        assertEquals(90 * m, GuideGrid.schedule(listOf(Triple(30 * m, 30 * m, "C"), Triple(90 * m, 120 * m, "D")))[0].stopMs)
        // Order of the input doesn't matter.
        assertEquals("Cricket", GuideGrid.onAt(spans.reversed(), 215 * m)?.item)
    }

    @Test
    fun `left and right move by programme and scroll the view`() {
        val row = GuideGrid.row(listOf(Triple(0L, 30 * m, "A"), Triple(30 * m, 150 * m, "B"), Triple(150 * m, 180 * m, "C")), 0, 600 * m)
        val visible = 150 * m
        var f = GuideGrid.Focus(0, 10 * m, viewStartMs = 0)
        f = GuideGrid.horizontal(row, f, +1, visible, 0, 600 * m)!!
        assertEquals(30 * m, f.anchorMs)
        assertEquals(0L, f.viewStartMs)
        f = GuideGrid.horizontal(row, f, +1, visible, 0, 600 * m)!!
        assertEquals(150 * m, f.anchorMs)
        assertEquals(120 * m, f.viewStartMs) // C started past the right edge: one slot of context before it
        f = GuideGrid.horizontal(row, f, -1, visible, 0, 600 * m)!!
        assertEquals("B", row[GuideGrid.at(row, f.anchorMs)].item)
        assertTrue(f.viewStartMs <= 30 * m)
        // Left edge of what can be shown.
        val first = GuideGrid.Focus(0, 5 * m, 0)
        assertNull(GuideGrid.horizontal(row, first, -1, visible, 0, 600 * m))
    }

    @Test
    fun `up down keep the time, jump to now and days`() {
        val f = GuideGrid.Focus(row = 0, anchorMs = 100 * m, viewStartMs = 90 * m)
        assertEquals(1, GuideGrid.vertical(f, +1, 3)!!.row)
        assertNull(GuideGrid.vertical(f, -1, 3))
        val now = GuideGrid.now(f, nowMs = 1000 * m, minMs = 0)
        assertEquals(1000 * m, now.anchorMs)
        assertEquals(960 * m, now.viewStartMs)
        val day = GuideGrid.DAY_MS
        val d = GuideGrid.day(GuideGrid.Focus(0, 3 * day, 3 * day), +1, 0, 10 * day)!!
        assertEquals(4 * day, d.anchorMs)
        assertEquals(4 * day, d.viewStartMs)
        // Clamped to the edge once, then nothing.
        val edge = GuideGrid.day(GuideGrid.Focus(0, 9 * day + 2 * slot, 9 * day), +1, 0, 10 * day)!!
        assertEquals(10 * day - 1, edge.anchorMs)
        assertNull(GuideGrid.day(edge, +1, 0, 10 * day))
        assertEquals(listOf(0L, slot, 2 * slot), GuideGrid.slots(10 * m, 90 * m))
    }
}

class CatchupRulesTest {
    private val h = 3_600_000L
    private val now = 100 * 24 * h

    @Test
    fun `programme states`() {
        assertEquals(ReplayState.LATER, CatchupRules.state(now + h, now + 2 * h, now, 7, null, null))
        assertEquals(ReplayState.ON_NOW, CatchupRules.state(now - h, now + h, now, 7, null, null))
        assertEquals(ReplayState.REPLAY, CatchupRules.state(now - 2 * h, now - h, now, 7, null, null))
        assertEquals(ReplayState.PARTLY_WATCHED, CatchupRules.state(now - 2 * h, now - h, now, 7, null, 0.42f))
        assertEquals(ReplayState.WATCHED, CatchupRules.state(now - 2 * h, now - h, now, 7, true, 0.95f))
        assertEquals(ReplayState.NOT_AVAILABLE, CatchupRules.state(now - 2 * h, now - h, now, 7, false, null))
        assertEquals(ReplayState.NOT_AVAILABLE, CatchupRules.state(now - 8 * 24 * h, now - 8 * 24 * h + h, now, 7, null, null))
        assertTrue(CatchupRules.canReplay(now - h, now, 1, null))
        assertFalse(CatchupRules.canReplay(now - h, now, 0, null))
    }

    @Test
    fun `day strip disables days beyond the archive`() {
        val zone = ZoneId.of("Europe/London")
        val dayStart = { t: Long -> Instant.ofEpochMilli(t).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli() }
        val noon = Instant.parse("2026-11-25T12:00:00Z").toEpochMilli()
        val strip = CatchupRules.dayStrip(noon, archiveDays = 2, days = 7, dayStart = dayStart)
        assertEquals(8, strip.size)
        assertEquals(Instant.parse("2026-11-18T00:00:00Z").toEpochMilli(), strip.first().first)
        assertEquals(Instant.parse("2026-11-25T00:00:00Z").toEpochMilli(), strip.last().first)
        assertEquals(listOf(false, false, false, false, false, true, true, true), strip.map { it.second })
        // Across a DST change every day is still there once.
        val paris = ZoneId.of("Europe/Paris")
        val ds = { t: Long -> Instant.ofEpochMilli(t).atZone(paris).toLocalDate().atStartOfDay(paris).toInstant().toEpochMilli() }
        val days = CatchupRules.dayStrip(Instant.parse("2026-03-31T10:00:00Z").toEpochMilli(), 7, 7, ds).map { it.first }
        assertEquals(8, days.distinct().size)
    }
}
