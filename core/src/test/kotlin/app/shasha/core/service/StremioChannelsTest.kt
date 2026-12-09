package app.shasha.core.service

import app.shasha.core.FakeHttp
import app.shasha.core.FakeHttp.Companion.raw
import app.shasha.core.FakeHttp.Companion.route
import app.shasha.core.client.StremioAddonClient
import app.shasha.core.model.SourceConfig
import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamKind
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StremioChannelsTest {
    private val http = FakeHttp(
        listOf(
            route("tvaddon.example.invalid/manifest.json", "stremio/tv_manifest.json"),
            route("catalog/tv/iptv_all/skip=2.json", "stremio/tv_page2.json"),
            route("catalog/tv/iptv_all/skip=4.json", "stremio/tv_empty.json"),
            route("catalog/tv/iptv_all.json", "stremio/tv_page1.json"),
            route("catalog/channel/by_country/genre=France.json", "stremio/tv_france.json"),
            route("catalog/channel/by_country/genre=Morocco.json", "stremio/tv_morocco.json"),
            route("stream/tv/tvx%3A1.json", "stremio/tv_streams.json"),
            raw("brokentv.example.invalid", "", 500),
        ),
    )
    private val addon = SourceConfig.StremioAddon("a9", "IPTV", "https://tvaddon.example.invalid/manifest.json")

    private fun sync(vararg sources: SourceConfig): RecordingSink {
        val sink = RecordingSink()
        runBlocking { SourceSync(http.client, sink).run(sources.toList(), nowMs = 0L, jobs = setOf(SyncJob.ADDONS)).toList() }
        return sink
    }

    @Test
    fun `an addon's TV catalogs become its Live TV channels, each once`() {
        val sink = sync(addon)
        val channels = sink.channels.getValue("a9")
        // Page 1, page 2 (its repeat dropped), France (News again dropped), Morocco; the search and movie catalogs are not read.
        assertEquals(listOf("Fixture News HD", "Fixture Sport", "Fixture Movies", "Fixture France 1", "Fixture Maroc"), channels.map { it.name })
        assertEquals(listOf("News", "All channels", "All channels", "France", "Morocco"), channels.map { it.group })
        assertEquals("https://img.example.invalid/1.png", channels[0].logo)
        assertEquals("https://img.example.invalid/2.png", channels[1].logo, "the poster stands in for a missing logo")
        assertTrue(sink.events.containsAll(listOf("begin a9 LIVE", "commit a9 LIVE true", "commit a9 ADDONS true")))
    }

    @Test
    fun `a channel keeps one lookup stream naming its addon item`() {
        val s = sync(addon).channels.getValue("a9").first { it.name == "Fixture France 1" }.streams.single()
        assertEquals(StreamKind.LOOKUP, s.kind)
        assertFalse(s.kind.playableInApp)
        assertEquals(SourceKind.STREMIO_ADDON, s.sourceKind)
        assertEquals("channel" to "tvx:4", StremioChannels.ref(s), "the catalog's type, since items often leave it out")
    }

    @Test
    fun `the lookup asks the addon's stream resource for playable links`() = runBlocking {
        val client = StremioAddonClient(http.client)
        val manifest = client.fetchManifest(addon.manifestUrl)
        val (type, id) = StremioChannels.ref(StremioChannels.lookup("a9", "tv", "tvx:1", "IPTV"))!!
        val streams = client.streams(manifest, type, id)
        assertEquals(listOf(StreamKind.DIRECT, StreamKind.P2P), streams.map { it.kind })
        assertEquals("https://live.example.invalid/news/index.m3u8", streams[0].url)
        assertEquals("https://live.example.invalid/", streams[0].headers["Referer"])
    }

    @Test
    fun `only lookup streams with a type and an id are refs`() {
        assertNull(StremioChannels.ref(StreamCandidate("a", SourceKind.STREMIO_ADDON, StreamKind.DIRECT, url = "stremio:tv:x")))
        assertNull(StremioChannels.ref(StreamCandidate("a", SourceKind.STREMIO_ADDON, StreamKind.LOOKUP, url = "stremio:tv")))
        assertEquals("tv" to "a:b:c", StremioChannels.ref(StremioChannels.lookup("a", "tv", "a:b:c", "")))
    }

    @Test
    fun `an addon without TV catalogs replaces its channels with none`() {
        val sink = RecordingSink()
        val movies = SourceConfig.StremioAddon("a1", "Movies", "https://addon.example.invalid/manifest.json")
        val withMovies = FakeHttp(listOf(route("addon.example.invalid/manifest.json", "stremio/manifest.json")))
        runBlocking { SourceSync(withMovies.client, sink).run(listOf(movies), nowMs = 0L, jobs = setOf(SyncJob.ADDONS)).toList() }
        assertTrue(sink.channels["a1"].isNullOrEmpty())
        assertTrue(sink.events.containsAll(listOf("begin a1 LIVE", "commit a1 LIVE true")))
    }

    @Test
    fun `a TV catalog that fails keeps the old channels`() {
        val failing = FakeHttp(
            listOf(route("tvaddon.example.invalid/manifest.json", "stremio/tv_manifest.json"), raw("catalog/", "", 500)),
        )
        val sink = RecordingSink()
        val last = runBlocking { SourceSync(failing.client, sink).run(listOf(addon), nowMs = 0L, jobs = setOf(SyncJob.ADDONS)).toList() }.last()
        assertTrue(sink.events.contains("commit a9 LIVE false"))
        assertEquals(listOf("IPTV"), last[SyncJob.ADDONS]!!.failedSources)
    }
}
