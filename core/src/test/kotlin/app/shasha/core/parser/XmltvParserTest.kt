package app.shasha.core.parser

import app.shasha.core.Fixtures
import app.shasha.core.model.EpgChannel
import app.shasha.core.model.EpisodeNumber
import app.shasha.core.model.Programme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.zip.GZIPOutputStream

class XmltvParserTest {

    private fun utc(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        OffsetDateTime.of(y, mo, d, h, mi, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()

    private fun parse(
        bytes: ByteArray = Fixtures.stream("xmltv/guide.xml").readBytes(),
        window: TimeWindow? = null,
        shift: Int = 0,
    ): Triple<List<EpgChannel>, List<Programme>, XmltvStats> {
        val channels = ArrayList<EpgChannel>()
        val programmes = ArrayList<Programme>()
        val stats = XmltvParser().parse(ByteArrayInputStream(bytes), window, shift, { channels += it }) { programmes += it }
        return Triple(channels, programmes, stats)
    }

    @Test
    fun `reads channels with all display names and icon`() {
        val (channels, _, _) = parse()
        assertEquals(listOf("news24.test", "sportsone.test", "arabic.test"), channels.map { it.id })
        assertEquals(listOf("News 24", "N24 HD"), channels[0].displayNames)
        assertEquals("http://logos.example.invalid/n24.png", channels[0].icon)
        assertEquals("الأخبار", channels[2].displayNames.single())
    }

    @Test
    fun `reads programmes, entities, CDATA, nested markup and episode numbers`() {
        val (_, programmes, _) = parse()
        assertEquals(5, programmes.size)
        val headlines = programmes[0]
        assertEquals("Top stories & weather.", headlines.description)
        assertEquals(listOf("News"), headlines.categories)
        assertEquals(utc(2026, 11, 25, 1, 30), headlines.startMs)
        assertEquals("en", headlines.language)

        val bulletin = programmes[1]
        assertEquals("Evening Bulletin", bulletin.title)
        assertEquals("Part", bulletin.subTitle, "child elements are skipped, own text kept")
        assertEquals("Programme synopsis from the guide.", bulletin.description)
        assertEquals(EpisodeNumber(2, 5), bulletin.episode)
        assertEquals("http://img.example.invalid/eb.jpg", bulletin.icon)

        val replay = programmes[2]
        assertEquals(utc(2026, 11, 25, 2, 30), replay.startMs, "+0100 offset applied")
        assertEquals(EpisodeNumber(2, 5), replay.episode)

        assertEquals("نشرة الأخبار", programmes[4].title)
    }

    @Test
    fun `channel without id counts as invalid`() {
        val (_, _, stats) = parse()
        assertEquals(3, stats.channels)
        // one channel without id + one programme with a bogus time
        assertEquals(2, stats.skippedInvalid)
    }

    @Test
    fun `keeps only programmes inside the window`() {
        val window = TimeWindow(utc(2026, 11, 25, 2, 0), utc(2026, 11, 26, 0, 0))
        val (_, programmes, stats) = parse(window = window)
        assertEquals(listOf("Evening Bulletin", "Match Replay", "نشرة الأخبار"), programmes.map { it.title })
        assertEquals(2, stats.skippedOutsideWindow) // Headlines ends exactly at window start; Far Future
    }

    @Test
    fun `applies per-source time shift`() {
        val (_, programmes, _) = parse(shift = -90)
        assertEquals(utc(2026, 11, 25, 0, 0), programmes[0].startMs)
    }

    @Test
    fun `detects gzip by magic bytes, not by name`() {
        val raw = Fixtures.stream("xmltv/guide.xml").readBytes()
        val gz = ByteArrayOutputStream().also { GZIPOutputStream(it).use { z -> z.write(raw) } }.toByteArray()
        val (channels, programmes, _) = parse(bytes = gz)
        assertEquals(3, channels.size)
        assertEquals(5, programmes.size)
    }

    @ParameterizedTest
    @CsvSource(
        "20261125013000 +0000, 2026-11-25T01:30:00Z",
        "20261125013000 -0530, 2026-11-25T07:00:00Z",
        "20261125013000+01:00, 2026-11-25T00:30:00Z",
        "20261125013000, 2026-11-25T01:30:00Z",
        "202611250130 +0000, 2026-11-25T01:30:00Z",
        "20260101000000 +0100, 2025-12-31T23:00:00Z",
        "20240229120000 Z, 2024-02-29T12:00:00Z",
    )
    fun `parses XMLTV times`(raw: String, iso: String) {
        assertEquals(OffsetDateTime.parse(iso).toInstant().toEpochMilli(), XmltvTime.parse(raw))
    }

    @ParameterizedTest
    @CsvSource("bogus", "2026", "20261325000000 +0000", "20261125013000 +ab00", "20261125013000 0100")
    fun `rejects malformed times`(raw: String) {
        assertNull(XmltvTime.parse(raw))
    }

    @Test
    fun `civil day conversion matches java time across eras`() {
        var date = LocalDate.of(1899, 12, 25)
        repeat(60_000) {
            val days = XmltvTime.daysFromCivil(date.year, date.monthValue, date.dayOfMonth)
            assertEquals(date.toEpochDay(), days)
            assertEquals(Triple(date.year, date.monthValue, date.dayOfMonth), XmltvTime.civilFromDays(days))
            date = date.plusDays(3)
        }
    }

    @Test
    fun `episode number formats`() {
        assertEquals(EpisodeNumber(1, 3), XmltvParser.parseXmltvNs("0.2.0/1"))
        assertEquals(EpisodeNumber(null, 10), XmltvParser.parseXmltvNs(".9."))
        assertEquals(EpisodeNumber(3, 1), XmltvParser.parseXmltvNs("2/5.0/10."))
        assertNull(XmltvParser.parseXmltvNs("nonsense"))
        assertEquals(EpisodeNumber(12, 3), XmltvParser.parseOnscreen("s12.e3"))
    }
}
