package app.shasha.core.service

import app.shasha.core.model.Channel
import app.shasha.core.model.EpgChannel
import app.shasha.core.model.Quality
import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamKind
import app.shasha.core.model.VodItem
import app.shasha.core.model.VodType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class NameNormalizerTest {
    @ParameterizedTest
    @CsvSource(
        "'UK: News 24 FHD', 'news 24'",
        "'AR | MBC 1 HD (backup)', 'mbc 1'",
        "'[VIP] Sports One 4K', 'sports one'",
        "'Sports.One-HEVC', 'sports one'",
        "'Télé Monde', 'tele monde'",
        "'BBC - One', 'bbc one'",
        "'News 24 | 1080p 50fps', 'news 24'",
    )
    fun `channel keys`(input: String, expected: String) {
        assertEquals(expected, NameNormalizer.channelKey(input))
    }

    @Test
    fun `arabic normalization unifies letter variants and drops harakat and tatweel`() {
        assertEquals(NameNormalizer.fold("الاخباريه"), NameNormalizer.fold("الإخباريّة"))
        assertEquals("مساء", NameNormalizer.fold("مســاء"))
        assertEquals(NameNormalizer.fold("مصطفي"), NameNormalizer.fold("مصطفى"))
        assertEquals(NameNormalizer.fold("ا"), NameNormalizer.fold("ٱ"))
        assertEquals(NameNormalizer.fold("سوال"), NameNormalizer.fold("سؤال"))
    }

    @Test
    fun `search key keeps words, folds case and accents`() {
        assertEquals("cafe news 24", NameNormalizer.searchKey("Café — NEWS, 24!"))
    }
}

class QualityParserTest {
    @ParameterizedTest
    @CsvSource(
        "Movie.2160p.HDR, UHD_4K",
        "'4K HDR', UHD_4K",
        "1080p WEB, FHD_1080",
        "Full HD, FHD_1080",
        "'720p', HD_720",
        "News HD, HD_720",
        "HDR only, UNKNOWN",
        "480p, SD",
        "'Stream', UNKNOWN",
    )
    fun `parses quality`(text: String, expected: Quality) {
        assertEquals(expected, QualityParser.parse(text))
    }
}

class ChannelMatcherTest {
    private val epg = listOf(
        EpgChannel("news24.test", listOf("News 24", "N24 HD")),
        EpgChannel("World.Report.uk", listOf("World Report")),
        EpgChannel("dup.a", listOf("Sports One")),
        EpgChannel("dup.b", listOf("Sports One HD")),
        EpgChannel("ar.news", listOf("الإخبارية")),
    )

    private fun ch(name: String, tvgId: String? = null, tvgName: String? = null) =
        Channel(sourceId = "s1", name = name, streams = emptyList(), tvgId = tvgId, tvgName = tvgName)

    @Test
    fun `matches in order manual, tvg-id, case-insensitive id, name`() {
        val manualKey = ChannelKeys.stable(ch("My Channel"))
        val m = ChannelMatcher(epg, mapOf(manualKey to "news24.test"))

        assertEquals(EpgMatch("news24.test", MatchMethod.MANUAL, 100), m.match(ch("My Channel")))
        assertEquals(EpgMatch("news24.test", MatchMethod.TVG_ID, 100), m.match(ch("x", tvgId = "news24.test")))
        assertEquals(EpgMatch("World.Report.uk", MatchMethod.TVG_ID_IGNORE_CASE, 98), m.match(ch("x", tvgId = "world.report.UK")))
        assertEquals(EpgMatch("news24.test", MatchMethod.NAME, 92), m.match(ch("UK: N24 FHD", tvgId = "unknown")))
        assertEquals(EpgMatch("ar.news", MatchMethod.NAME, 92), m.match(ch("AR: الاخباريه HD")))
    }

    @Test
    fun `ambiguous name match has low confidence, no match returns null`() {
        val m = ChannelMatcher(epg)
        assertEquals(70, m.match(ch("Sports One FHD"))!!.confidence)
        assertNull(m.match(ch("Totally Unknown")))
    }

    @Test
    fun `tvg-name is tried before the display name`() {
        val m = ChannelMatcher(epg)
        assertEquals("World.Report.uk", m.match(ch("Channel 7", tvgName = "World Report"))!!.epgChannelId)
    }
}

class StreamRankerTest {
    private fun s(
        source: String,
        kind: SourceKind,
        q: Quality,
        streamKind: StreamKind = StreamKind.DIRECT,
        label: String = "$source-$q",
    ) = StreamCandidate(source, kind, streamKind, url = if (streamKind == StreamKind.P2P) null else "https://x.invalid/$label", quality = q, label = label)

    @Test
    fun `quality first, unsupported last, matches the Details screen order`() {
        val p2p = s("addonC", SourceKind.STREMIO_ADDON, Quality.UHD_4K, StreamKind.P2P)
        val m3u720 = s("m3u", SourceKind.M3U, Quality.HD_720)
        val addonB1080 = s("addonB", SourceKind.STREMIO_ADDON, Quality.FHD_1080)
        val xtream1080 = s("xt", SourceKind.XTREAM, Quality.FHD_1080)
        val addonA4k = s("addonA", SourceKind.STREMIO_ADDON, Quality.UHD_4K)

        val ranked = StreamRanker(sourceOrder = listOf("addonA", "xt", "addonB", "m3u"))
            .rank(listOf(p2p, m3u720, addonB1080, xtream1080, addonA4k))
        assertEquals(listOf(addonA4k, xtream1080, addonB1080, m3u720, p2p), ranked)
    }

    @Test
    fun `in-app beats external at equal quality, default kind order when source not listed`() {
        val ext = s("a", SourceKind.STREMIO_ADDON, Quality.HD_720, StreamKind.EXTERNAL)
        val m3u = s("m", SourceKind.M3U, Quality.HD_720)
        val xt = s("x", SourceKind.XTREAM, Quality.HD_720)
        val addon = s("b", SourceKind.STREMIO_ADDON, Quality.HD_720)
        assertEquals(listOf(addon, xt, m3u, ext), StreamRanker().rank(listOf(ext, m3u, xt, addon)))
    }

    @Test
    fun `history then startup time break ties, otherwise input order kept`() {
        val a = s("src", SourceKind.M3U, Quality.SD, label = "a")
        val b = s("src", SourceKind.M3U, Quality.SD, label = "b")
        val c = s("src", SourceKind.M3U, Quality.SD, label = "c")
        val d = s("src", SourceKind.M3U, Quality.SD, label = "d")
        val history = object : StreamHistory {
            override fun successScore(historyKey: String) = when (historyKey) { b.historyKey -> 2; a.historyKey -> -1; else -> 0 }
            override fun averageStartupMs(historyKey: String) = when (historyKey) { d.historyKey -> 300L; c.historyKey -> 900L; else -> null }
        }
        assertEquals(listOf(b, d, c, a), StreamRanker(history = history).rank(listOf(a, b, c, d)))
        assertEquals(listOf(a, b, c, d), StreamRanker().rank(listOf(a, b, c, d)))
    }

    @Test
    fun `best skips streams that cannot play in the app`() {
        val p2p = s("a", SourceKind.STREMIO_ADDON, Quality.UHD_4K, StreamKind.P2P)
        val ext = s("b", SourceKind.STREMIO_ADDON, Quality.UHD_4K, StreamKind.EXTERNAL)
        val sd = s("c", SourceKind.M3U, Quality.SD)
        assertEquals(sd, StreamRanker().best(listOf(p2p, ext, sd)))
        assertNull(StreamRanker().best(listOf(p2p)))
    }
}

class DuplicateMergerTest {
    private fun ch(source: String, name: String, tvgId: String? = null, group: String? = "Sports") =
        Channel(source, name, listOf(StreamCandidate(source, SourceKind.M3U, StreamKind.DIRECT, url = "https://x.invalid/$source/$name")), tvgId = tvgId, group = group)

    @Test
    fun `merges by tvg-id and by name in the same group, preferred source first`() {
        val xt = ch("xt", "Sports One HD", tvgId = "sportsone.test")
        val m3u = ch("m3u", "UK: Sports One", tvgId = "SportsOne.test")
        val backup = ch("xt", "Sports One (backup)")
        val otherGroup = ch("m3u", "Sports One", group = "Kids")
        val news = ch("m3u", "News 24", tvgId = "news24.test", group = "News")

        val merged = DuplicateMerger(preferredSourceIds = listOf("m3u", "xt")).mergeChannels(listOf(xt, m3u, backup, otherGroup, news))

        assertEquals(3, merged.size)
        // m3u is preferred; xt and its backup (same name + group as xt) follow in input order.
        assertEquals(listOf(m3u, xt, backup), merged[0].members)
        assertEquals("id:sportsone.test", merged[0].key)
        assertEquals(3, merged[0].streams.size)
        assertEquals(listOf(otherGroup), merged[1].members, "same name in a different group stays apart")
        assertEquals(listOf(news), merged[2].members)
    }

    @Test
    fun `merges titles by imdb, tmdb or title plus year`() {
        fun v(source: String, title: String, imdb: String? = null, tmdb: String? = null, year: Int? = null, type: VodType = VodType.MOVIE) =
            VodItem(source, SourceKind.XTREAM, "$source:$title", type, title, year = year, imdbId = imdb, tmdbId = tmdb)

        val a = v("addon", "Movie One", imdb = "tt1", year = 2021)
        val b = v("xt", "Movie One (2021)", tmdb = "55")
        val c = v("m3u", "MOVIE ONE", tmdb = "55")
        val d = v("xt", "Movie One", year = 2019)
        val e = v("xt", "Movie One", year = 2021, type = VodType.SERIES)

        val merged = DuplicateMerger(listOf("addon", "xt", "m3u")).mergeTitles(listOf(a, b, c, d, e))
        assertEquals(listOf(listOf(a, b, c), listOf(d), listOf(e)), merged.map { it.members })
        assertEquals("tt1", merged[0].key)
    }
}
