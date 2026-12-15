package app.shasha.core.service

import app.shasha.core.FakeHttp
import app.shasha.core.Fixtures
import app.shasha.core.client.StremioAddonClient
import app.shasha.core.model.StremioCatalog
import app.shasha.core.model.StremioCatalogExtra
import app.shasha.core.model.StremioMetaPreview
import app.shasha.core.model.VodType
import app.shasha.core.parser.XtreamJson
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VodRulesTest {
    private val min = 60_000L

    // ---- watch progress

    @Test
    fun `watched from 90 percent, resume rules`() {
        assertFalse(WatchRules.isWatched(89 * min, 100 * min))
        assertTrue(WatchRules.isWatched(90 * min, 100 * min))
        assertFalse(WatchRules.isWatched(5 * min, 0), "unknown length is never watched")
        assertEquals(0L, WatchRules.resumeAt(50_000, 100 * min), "under a minute starts over")
        assertEquals(0L, WatchRules.resumeAt(95 * min, 100 * min), "finished starts over")
        assertEquals(40 * min - 5_000, WatchRules.resumeAt(40 * min, 100 * min))
        assertEquals(40 * min - 5_000, WatchRules.resumeAt(40 * min, 0), "unknown length still resumes")
        assertEquals(0.4f, WatchRules.share(40 * min, 100 * min), 0.0001f)
    }

    @Test
    fun `up next in the last 30 s, or at 97 percent for long files`() {
        assertEquals(10 * min - 30_000, WatchRules.upNextAt(10 * min), "short episode: last 30 s")
        assertEquals((120 * min * 0.97).toLong(), WatchRules.upNextAt(120 * min), "film: 97 % comes first")
        assertNull(WatchRules.upNextAt(90_000), "too short for Up next")
    }

    @Test
    fun `next episode crosses seasons and skips specials`() {
        val eps = listOf(WatchRules.Episode(2, 1), WatchRules.Episode(1, 2), WatchRules.Episode(0, 1), WatchRules.Episode(1, 1))
        assertEquals(WatchRules.Episode(1, 2), WatchRules.nextEpisode(eps, WatchRules.Episode(1, 1)) { it })
        assertEquals(WatchRules.Episode(2, 1), WatchRules.nextEpisode(eps, WatchRules.Episode(1, 2)) { it })
        assertNull(WatchRules.nextEpisode(eps, WatchRules.Episode(2, 1)) { it })
        assertEquals(WatchRules.Episode(1, 1), WatchRules.nextEpisode(eps, WatchRules.Episode(0, 1)) { it }, "after a special: the show")
    }

    @Test
    fun `continue watching keeps the latest unfinished entry per title`() {
        val p = listOf(
            WatchRules.Progress("a", WatchRules.Episode(1, 1), 40 * min, 45 * min, 100), // watched
            WatchRules.Progress("a", WatchRules.Episode(1, 2), 0, 45 * min, 200, queued = true),
            WatchRules.Progress("b", null, 30_000, 90 * min, 300), // barely started
            WatchRules.Progress("c", null, 20 * min, 90 * min, 50),
            WatchRules.Progress("d", null, 88 * min, 90 * min, 400), // finished
        )
        assertEquals(listOf("a" to 2, "c" to null), WatchRules.continueWatching(p).map { it.titleKey to it.episode?.episode })
    }

    // ---- subtitles

    @Test
    fun `language codes and names normalise`() {
        assertEquals("ar", Languages.normalize("ara"))
        assertEquals("ar", Languages.normalize("Arabic"))
        assertEquals("pt", Languages.normalize("pt-BR"))
        assertEquals("fr", Languages.normalize("fre"))
        assertNull(Languages.normalize("und"))
        assertNull(Languages.normalize(""))
    }

    @Test
    fun `subtitles rank by profile language, embedded first, addon order`() {
        val opts = listOf(
            SubtitleOption("1", "eng", "English", SubtitleOrigin.EMBEDDED),
            SubtitleOption("2", "ara", "Arabic B", SubtitleOrigin.ADDON, addonOrder = 2),
            SubtitleOption("3", "ar", "Arabic A", SubtitleOrigin.ADDON, addonOrder = 1),
            SubtitleOption("4", "fr", "Français", SubtitleOrigin.ADDON),
            SubtitleOption("5", "ar", "Arabic SDH", SubtitleOrigin.EMBEDDED, special = true),
        )
        assertEquals(listOf("5", "3", "2", "1", "4"), SubtitleRanker.rank(opts, listOf("ar", "en")).map { it.id })
        assertEquals("5", SubtitleRanker.pick(opts, listOf("ar"), autoOn = true, savedLang = null, savedOff = false)?.id)
        assertEquals("4", SubtitleRanker.pick(opts, listOf("ar"), autoOn = true, savedLang = "fra", savedOff = false)?.id, "the series' saved choice wins")
        assertNull(SubtitleRanker.pick(opts, listOf("ar"), autoOn = true, savedLang = null, savedOff = true))
        assertNull(SubtitleRanker.pick(opts, listOf("de"), autoOn = true, savedLang = null, savedOff = false))
        assertNull(SubtitleRanker.pick(opts, listOf("ar"), autoOn = false, savedLang = null, savedOff = false))
    }

    @Test
    fun `srt parses, strips tags, skips broken cues and shifts both ways`() {
        val cues = SubtitleFile.parse(Fixtures.text("subtitles/sample.srt"))
        assertEquals(listOf("Where were you\nlast night?", "At home.", "Overlap line"), cues.map { it.text })
        assertEquals(1_000L, cues[0].startMs)
        assertEquals(3_500L, cues[0].endMs)
        assertEquals(listOf("At home.", "Overlap line"), SubtitleFile.at(cues, 5_700).map { it.text })
        assertTrue(SubtitleFile.at(cues, 500).isEmpty())
        assertEquals(listOf("Where were you\nlast night?"), SubtitleFile.at(cues, 1_300, offsetMs = 200).map { it.text }, "+0.2 s: shown later")
        assertTrue(SubtitleFile.at(cues, 1_100, offsetMs = 200).isEmpty())
        assertEquals(listOf("Where were you\nlast night?"), SubtitleFile.at(cues, 800, offsetMs = -300).map { it.text }, "−0.3 s: shown earlier")
    }

    @Test
    fun `vtt parses short and hour timings`() {
        val cues = SubtitleFile.parse(Fixtures.text("subtitles/sample.vtt"))
        assertEquals(listOf(1_000L, 3_600_250L), cues.map { it.startMs })
        assertEquals("Short form", cues[0].text)
    }

    @Test
    fun `subtitle bytes decode from gzip and legacy Arabic code page`() {
        val gz = Fixtures.stream("subtitles/sample.srt.gz").readBytes()
        assertEquals(3, SubtitleFile.parse(SubtitleFile.decode(gz)).size)
        val ar = Fixtures.stream("subtitles/arabic-1256.srt").readBytes()
        assertEquals("أين كنت؟", SubtitleFile.parse(SubtitleFile.decode(ar, "ara")).single().text)
    }

    // ---- library

    @Test
    fun `merge keys prefer imdb, then tmdb per type, then title and year`() {
        assertEquals("imdb:tt0111161", TitleKeys.mergeKey(VodType.MOVIE, "tt0111161", "278", "X", null))
        assertEquals("tmdb:series:999", TitleKeys.mergeKey(VodType.SERIES, null, "999", "X", null))
        assertEquals(
            TitleKeys.mergeKey(VodType.MOVIE, null, null, "UK: The Movie (2021) FHD", null),
            TitleKeys.mergeKey(VodType.MOVIE, null, "0", "the movie", 2021),
        )
        assertEquals(2021, TitleKeys.yearOf("Movie One - 2021"))
        assertEquals(1999, TitleKeys.yearOf("Movie [1999]"))
        assertNull(TitleKeys.yearOf("Blade Runner 2049 Extended"))
        assertEquals("tt1:2:3", TitleKeys.stremioEpisodeId("tt1", 2, 3))
    }

    @Test
    fun `library query builds filters, sort and paging`() {
        val now = 100 * LibraryQuery.DAY_MS
        val f = LibraryFilter(
            type = VodType.MOVIE, category = LibraryCategory.RecentlyAdded, sourceId = "s1", genre = "Drama",
            year = YearFilter.Y2010S, quality = QualityFilter.FHD, sort = LibrarySort.TITLE,
            keepLanguages = listOf("ar", "en"),
        )
        val page = LibraryQuery.page(f, now, 70, 140)
        assertEquals(
            "SELECT * FROM vod WHERE staged = 0 AND isPrimary = 1 AND type = ? AND addedAt >= ? AND sourceId = ? AND " +
                "('|' || genres || '|') LIKE ? AND year >= ? AND year <= ? AND quality >= ? AND adult = 0 AND " +
                "(language IS NULL OR language IN (?, ?)) ORDER BY title COLLATE NOCASE, rowId LIMIT ? OFFSET ?",
            page.sql,
        )
        assertEquals(listOf<Any>("MOVIE", 86 * LibraryQuery.DAY_MS, "s1", "%|Drama|%", 2010, 2019, 3, "ar", "en", 70, 140), page.args)
        val kids = LibraryQuery.where(LibraryFilter(VodType.SERIES, LibraryCategory.Group("Kids"), hideAdult = false, onlyGroups = emptyList()), now)
        assertEquals("staged = 0 AND isPrimary = 1 AND type = ? AND groupName = ? AND 0", kids.sql)
        assertTrue(LibraryQuery.groupCounts(f, now).sql.contains("GROUP BY groupName"))
        assertFalse(LibraryQuery.groupCounts(f, now).sql.contains("addedAt >="), "category counts ignore the chosen category")
    }

    @Test
    fun `badges - 4K beats NEW`() {
        val now = 30 * LibraryQuery.DAY_MS
        assertEquals("4K", LibraryQuery.badge(4, now, now))
        assertEquals("NEW", LibraryQuery.badge(3, now - 2 * LibraryQuery.DAY_MS, now))
        assertNull(LibraryQuery.badge(3, now - 20 * LibraryQuery.DAY_MS, now))
        assertNull(LibraryQuery.badge(0, null, now))
    }

    // ---- Stremio catalogs

    private fun catalog(vararg extra: Pair<String, Boolean>) =
        StremioCatalog("movie", "top", "Popular", extra.map { StremioCatalogExtra(it.first, it.second, emptyList()) })

    private fun meta(id: String) = StremioMetaPreview(id, "movie", id, null, null, null, null, null, null, null, emptyList())

    @Test
    fun `catalog paging with skip`() {
        val pageable = catalog("skip" to false, "genre" to false)
        assertTrue(CatalogPaging.discoverable(pageable))
        assertFalse(CatalogPaging.discoverable(catalog("search" to true)))
        assertEquals(emptyMap<String, String>(), CatalogPaging.extra(pageable, 0))
        assertEquals(mapOf("genre" to "Drama", "skip" to "100"), CatalogPaging.extra(pageable, 100, "Drama"))
        assertEquals(mapOf<String, String>(), CatalogPaging.extra(catalog(), 100, "Drama"), "extras the catalog doesn't declare are not sent")
        assertEquals(100, CatalogPaging.nextSkip(pageable, 100, 100))
        assertNull(CatalogPaging.nextSkip(pageable, 100, 0))
        assertNull(CatalogPaging.nextSkip(catalog(), 100, 100))
        val merged = CatalogPaging.append(listOf(meta("a"), meta("b")), listOf(meta("b"), meta("c")))
        assertEquals(listOf("a", "b", "c"), merged.map { it.id })
    }

    // ---- trailers

    @Test
    fun `trailer ids from ids and links`() {
        assertEquals("AbCdEfGhIjK", Trailers.youTubeId("AbCdEfGhIjK"))
        assertEquals("Zz9_Yy8-Xx7", Trailers.youTubeId("https://www.youtube.com/watch?v=Zz9_Yy8-Xx7&t=3"))
        assertEquals("Zz9_Yy8-Xx7", Trailers.youTubeId("https://youtu.be/Zz9_Yy8-Xx7"))
        assertNull(Trailers.youTubeId("not a trailer"))
        assertNull(Trailers.youTubeId(""))
    }

    @Test
    fun `trailers parsed from Xtream info and Stremio meta`() = runBlocking {
        val vod = XtreamJson.vodInfo(Json.parseToJsonElement(Fixtures.text("xtream/vod_info.json")), 1)
        assertEquals("Zz9_Yy8-Xx7", vod.trailer)
        val http = FakeHttp(listOf(Pair({ u: String -> "/meta/" in u }, 200 to Fixtures.text("stremio/meta.json"))))
        val addon = StremioAddonClient(http.client).let { c ->
            app.shasha.core.model.StremioAddon(
                "http://addon.example.invalid/manifest.json", "http://addon.example.invalid",
                StremioAddonClient.parseManifest(Fixtures.text("stremio/manifest.json")),
            ) to c
        }
        assertEquals("AbCdEfGhIjK", addon.second.meta(addon.first, "series", "tt0000010")?.trailer)
    }

    @Test
    fun `Xtream length prefers the HH-MM-SS duration over duration_secs`() {
        fun info(body: String) = XtreamJson.vodInfo(Json.parseToJsonElement("""{"info": {$body}, "movie_data": {}}"""), 1)
        // Some panels put minutes in duration_secs.
        assertEquals(12705, info(""""duration": "03:31:45", "duration_secs": 211""").durationSecs)
        assertEquals(5940, info(""""duration_secs": 5940""").durationSecs)
        assertEquals(5940, info(""""duration": "", "duration_secs": 5940""").durationSecs)
        assertNull(info(""""duration": "00:00:00"""").durationSecs)
        assertEquals(90, XtreamJson.hms("01:30"))
        assertNull(XtreamJson.hms("1h30"))
    }
}
