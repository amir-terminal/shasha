package app.shasha.core.client

import app.shasha.core.FakeHttp
import app.shasha.core.FakeHttp.Companion.raw
import app.shasha.core.FakeHttp.Companion.route
import app.shasha.core.model.Quality
import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamFormat
import app.shasha.core.model.XtreamCredentials
import app.shasha.core.parser.XtreamJson
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class XtreamClientTest {

    private val creds = XtreamCredentials("http://xtream.example.invalid:8080/", "fixture user", "p@ss/w0rd")

    private fun client(vararg routes: Pair<(String) -> Boolean, Pair<Int, String>>): Pair<XtreamClient, FakeHttp> {
        val http = FakeHttp(routes.toList())
        return XtreamClient(http.client, creds, "xt1", userAgent = "Shasha-Test") to http
    }

    @Test
    fun `account info is parsed from mixed string and number fields`() = runBlocking {
        val (c, http) = client(route("player_api.php", "xtream/account.json"))
        val account = c.account()
        assertTrue(account.authenticated)
        assertEquals("Active", account.status)
        assertEquals(1796083200L, account.expiresAtSec)
        assertEquals(1, account.activeConnections)
        assertEquals(2, account.maxConnections)
        assertFalse(account.isTrial)
        assertEquals(listOf("m3u8", "ts"), account.allowedFormats)
        assertEquals("Europe/London", account.serverTimezone)

        // 2026-11-25 00:00 UTC → expires 2026-12-01 00:00 UTC
        val now = 1796083200_000L - 6 * 86_400_000L
        assertEquals(6L, account.daysUntilExpiry(now))
        assertTrue(account.expiresSoon(now))
        assertTrue(account.wouldExceedConnections(3))
        assertFalse(account.wouldExceedConnections(2))

        val url = http.requested.single()
        assertTrue(url.startsWith("http://xtream.example.invalid:8080/player_api.php?username=fixture%20user&password=p%40ss%2Fw0rd"), url)
        assertEquals("Shasha-Test", http.requestHeaders.single()["User-Agent"])
    }

    @Test
    fun `rejected login throws AuthFailed without leaking credentials`() {
        val (c, _) = client(route("player_api.php", "xtream/account_auth_failed.json"))
        val e = assertThrows<SourceException.AuthFailed> { runBlocking { c.account() } }
        assertNoSecrets(e.message)
    }

    @Test
    fun `HTTP errors are redacted`() {
        val (c, _) = client(raw("player_api.php", "", code = 500))
        val e = assertThrows<SourceException.Http> { runBlocking { c.liveStreams() } }
        assertEquals(500, e.code)
        assertTrue("player_api.php" in e.message!!)
        assertNoSecrets(e.message)
    }

    @Test
    fun `403 maps to AuthFailed`() {
        val (c, _) = client(raw("player_api.php", "", code = 403))
        assertThrows<SourceException.AuthFailed> { runBlocking { c.liveCategories() } }
    }

    @Test
    fun `malformed body becomes Malformed`() {
        val (c, _) = client(raw("player_api.php", "<html>oops"))
        val e = assertThrows<SourceException.Malformed> { runBlocking { c.vodInfo(1) } }
        assertNoSecrets(e.message)
    }

    @Test
    fun `categories and live streams tolerate bad entries`() = runBlocking {
        val (c, http) = client(
            route("get_live_categories", "xtream/live_categories.json"),
            route("get_live_streams", "xtream/live_streams.json"),
        )
        val cats = c.liveCategories()
        assertEquals(listOf("1" to "News", "2" to "Sports"), cats.map { it.id to it.name })
        assertNull(cats[0].parentId)

        val streams = c.liveStreams(categoryId = "2")
        assertEquals(2, streams.size)
        assertEquals(101L, streams[0].streamId)
        assertTrue(streams[0].tvArchive)
        assertEquals(7, streams[0].tvArchiveDays)
        assertEquals(2, streams[1].number)
        assertNull(streams[1].icon)
        assertNull(streams[1].epgChannelId)
        assertTrue(http.requested.last().contains("action=get_live_streams&category_id=2"))

        val channel = c.toChannel(streams[1], cats.associate { it.id to it.name })
        assertEquals("Sports", channel.group)
        assertNull(channel.catchup)
        val stream = channel.streams.single()
        assertEquals(SourceKind.XTREAM, stream.sourceKind)
        assertEquals(Quality.UHD_4K, stream.quality)
        assertEquals(StreamFormat.HLS, stream.format)
        assertEquals("http://xtream.example.invalid:8080/live/fixture%20user/p@ss%2Fw0rd/201.m3u8", stream.url)
        assertNoSecrets(stream.toString())

        assertEquals("xtream", c.toChannel(streams[0], emptyMap()).catchup!!.mode)
    }

    @Test
    fun `streaming variant yields items one by one`() = runBlocking {
        val (c, _) = client(route("get_live_streams", "xtream/live_streams.json"))
        val names = ArrayList<String>()
        val n = c.liveStreams(null) { names += it.name }
        assertEquals(2, n)
        assertEquals(listOf("News 24", "Sports One 4K"), names)
    }

    @Test
    fun `object-shaped and empty list responses are handled`() = runBlocking {
        val (c1, _) = client(route("get_live_streams", "xtream/live_streams_object.json"))
        assertEquals(listOf(101L, 102L), c1.liveStreams().map { it.streamId })

        val (c2, _) = client(raw("get_vod_streams", "  "))
        assertTrue(c2.vodStreams().isEmpty())

        val (c3, _) = client(raw("get_series", "﻿[]"))
        assertTrue(c3.series().isEmpty())

        val (c4, _) = client(raw("get_live_streams", """{"user_info":{"auth":0}}"""))
        assertThrows<SourceException.AuthFailed> { runBlocking { c4.liveStreams() } }
        Unit
    }

    @Test
    fun `vod info, empty info and series info`() = runBlocking {
        val (c, _) = client(
            route("vod_id=555", "xtream/vod_info.json"),
            route("vod_id=556", "xtream/vod_info_empty.json"),
            route("get_series_info", "xtream/series_info.json"),
        )
        val vod = c.vodInfo(555)
        assertEquals("mkv", vod.containerExtension)
        assertEquals(5940, vod.durationSecs)
        assertEquals("http://img.example.invalid/m1-bg.jpg", vod.backdrop)
        assertEquals("12345", vod.tmdbId)

        val empty = c.vodInfo(556)
        assertEquals("#556", empty.name)
        assertEquals("mp4", empty.containerExtension)

        val series = c.seriesInfo(77)
        assertEquals("Series Two", series.name)
        assertNull(series.backdrop)
        assertEquals(listOf(1, 2), series.episodes.keys.toList())
        assertEquals(listOf(9001L, 9002L), series.episodes[2]!!.map { it.id })
        assertEquals(2820, series.episodes[2]!![1].durationSecs)
        assertEquals("Pilot", series.episodes[1]!![0].plot)
        assertEquals(
            "http://xtream.example.invalid:8080/series/fixture%20user/p@ss%2Fw0rd/9001.mkv",
            c.episodeStream(series.episodes[2]!![0]).url,
        )
    }

    @Test
    fun `short EPG decodes base64 and uses unix timestamps`() = runBlocking {
        val (c, http) = client(route("get_short_epg", "xtream/short_epg.json"))
        val epg = c.shortEpg(101, limit = 2)
        assertEquals(2, epg.size)
        assertEquals("Evening Bulletin", epg[0].title)
        assertEquals("Programme description — two lines max.", epg[0].description)
        assertEquals(1795924800_000L, epg[0].startMs)
        assertEquals(true, epg[0].hasArchive)
        assertEquals("نشرة", epg[1].title)
        assertNull(epg[1].description)
        assertEquals("101", epg[0].channelId)
        assertTrue(http.requested.single().contains("stream_id=101&limit=2"))
    }

    @Test
    fun `base64 decoding leaves plain text alone`() {
        assertEquals("Plain title!", XtreamJson.decodeBase64Text("Plain title!"))
        assertEquals("Hello", XtreamJson.decodeBase64Text("SGVsbG8="))
        assertNull(XtreamJson.decodeBase64Text(null))
    }

    @Test
    fun `media and catch-up URLs`() {
        val (c, _) = client()
        assertEquals("http://xtream.example.invalid:8080/live/fixture%20user/p@ss%2Fw0rd/101.ts", c.liveUrl(101, LiveFormat.MPEG_TS))
        assertEquals("http://xtream.example.invalid:8080/movie/fixture%20user/p@ss%2Fw0rd/555.mkv", c.movieUrl(555, "mkv"))
        assertEquals(
            "http://xtream.example.invalid:8080/xmltv.php?username=fixture%20user&password=p%40ss%2Fw0rd",
            c.xmltvUrl(),
        )
        // 2026-11-25 02:00 UTC, server at UTC+1 → 03-00 local
        val start = 1795572000_000L
        assertEquals(
            "http://xtream.example.invalid:8080/timeshift/fixture%20user/p@ss%2Fw0rd/60/2026-11-25:03-00/101.ts",
            c.catchupUrl(101, start, 60, serverUtcOffsetMinutes = 60),
        )
        assertNoSecrets(c.toString())
    }

    private fun assertNoSecrets(text: String?) {
        val t = text.orEmpty()
        for (s in listOf("fixture user", "fixture%20user", "p@ss/w0rd", "p%40ss%2Fw0rd", "p@ss%2Fw0rd")) {
            assertFalse(s in t, "secret leaked: $t")
        }
    }
}
