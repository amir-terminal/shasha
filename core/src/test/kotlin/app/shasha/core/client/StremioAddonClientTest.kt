package app.shasha.core.client

import app.shasha.core.FakeHttp
import app.shasha.core.FakeHttp.Companion.route
import app.shasha.core.Fixtures
import app.shasha.core.model.Quality
import app.shasha.core.model.StreamKind
import app.shasha.core.model.StremioAddon
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class StremioAddonClientTest {

    private val manifestUrl = "https://addon.example.invalid/cfg/manifest.json"

    private fun addon(fixture: String = "stremio/manifest.json") =
        StremioAddon(manifestUrl, StremioAddonClient.baseUrl(manifestUrl), StremioAddonClient.parseManifest(Fixtures.text(fixture)))

    @Test
    fun `normalizes manifest URLs`() {
        assertEquals("https://a.invalid/manifest.json", StremioAddonClient.normalizeManifestUrl("stremio://a.invalid/manifest.json"))
        assertEquals("https://a.invalid/x/manifest.json", StremioAddonClient.normalizeManifestUrl(" a.invalid/x/ "))
        assertEquals("https://a.invalid/manifest.json?k=1", StremioAddonClient.normalizeManifestUrl("https://a.invalid?k=1"))
        assertEquals("https://a.invalid/cfg", StremioAddonClient.baseUrl("https://a.invalid/cfg/manifest.json?k=1"))
    }

    @Test
    fun `parses manifest resources in both shapes and catalog extras`() {
        val m = addon().manifest
        assertEquals("org.example.fixture", m.id)
        assertEquals("[Addon A]", m.name)
        assertEquals(listOf("catalog", "meta", "stream", "subtitles"), m.resources.map { it.name })
        assertEquals(listOf("tt", "fx:"), m.resources[2].idPrefixes)
        assertNull(m.resources[0].types)
        val popular = m.catalogs[0]
        assertTrue(popular.supportsExtra("search"))
        assertEquals(listOf("Action", "Drama"), popular.extra.first { it.name == "genre" }.options)
        assertEquals(listOf("search"), m.catalogs[1].requiredExtras())
        assertFalse(m.configurationRequired)
    }

    @Test
    fun `parses legacy extraSupported and extraRequired`() {
        val c = addon("stremio/manifest_legacy.json").manifest.catalogs.single()
        assertEquals("channels", c.name)
        assertEquals(listOf("search", "genre"), c.extra.map { it.name })
        assertEquals(listOf("genre"), c.requiredExtras())
    }

    @Test
    fun `manifest without id is malformed`() {
        assertThrows<SourceException.Malformed> { StremioAddonClient.parseManifest("""{"name":"x"}""") }
    }

    @Test
    fun `supports checks resource, type and id prefix`() {
        val a = addon()
        assertTrue(a.supports("stream", "movie", "tt0000001"))
        assertTrue(a.supports("stream", "series", "fx:42"), "resource-level prefixes")
        assertFalse(a.supports("meta", "movie", "fx:42"), "meta only declares tt")
        assertFalse(a.supports("stream", "tv", "tt1"), "type not declared")
        assertTrue(a.supports("subtitles", "movie", "tt1"), "string resource uses manifest types/prefixes")
        assertFalse(a.supports("subtitles", "movie", "kitsu:1"))
        assertTrue(a.supports("catalog", "movie", "popular"))
        assertFalse(a.supports("catalog", "series", "popular"))
        assertFalse(a.supports("addon_catalog", "movie", "tt1"))
    }

    @Test
    fun `builds resource URLs with encodeURIComponent`() {
        val a = addon()
        assertEquals(
            "https://addon.example.invalid/cfg/stream/series/tt0000010%3A2%3A3.json",
            StremioAddonClient.resourceUrl(a, "stream", "series", "tt0000010:2:3"),
        )
        assertEquals(
            "https://addon.example.invalid/cfg/catalog/movie/popular/search=caf%C3%A9%20%26%20more&skip=100.json",
            StremioAddonClient.resourceUrl(a, "catalog", "movie", "popular", linkedMapOf("search" to "café & more", "skip" to "100")),
        )
        assertEquals("abc-_.!~*'()", StremioAddonClient.encodeComponent("abc-_.!~*'()"))
    }

    @Test
    fun `fetches manifest and catalog`() = runBlocking {
        val http = FakeHttp(listOf(route("/manifest.json", "stremio/manifest.json"), route("/catalog/", "stremio/catalog.json")))
        val client = StremioAddonClient(http.client)
        val a = client.fetchManifest("stremio://addon.example.invalid/cfg/manifest.json")
        assertEquals("https://addon.example.invalid/cfg", a.baseUrl)
        val metas = client.catalog(a, "movie", "popular", mapOf("genre" to "Drama"))
        assertEquals(listOf("tt0000001", "tt0000002"), metas.map { it.id })
        assertEquals(listOf("Drama"), metas[1].genres)
        assertEquals("https://addon.example.invalid/cfg/catalog/movie/popular/genre=Drama.json", http.requested.last())
    }

    @Test
    fun `does not call an addon for undeclared resources`() = runBlocking {
        val http = FakeHttp(emptyList())
        val client = StremioAddonClient(http.client)
        val a = addon()
        assertTrue(client.streams(a, "tv", "tt1").isEmpty())
        assertNull(client.meta(a, "movie", "kitsu:1"))
        assertTrue(client.catalog(a, "series", "popular").isEmpty())
        assertTrue(http.requested.isEmpty())
    }

    @Test
    fun `meta with videos sorted by season and episode`() = runBlocking {
        val http = FakeHttp(listOf(route("/meta/", "stremio/meta.json")))
        val meta = StremioAddonClient(http.client).meta(addon(), "series", "tt0000010")!!
        assertEquals("[Series title]", meta.preview.name)
        assertEquals(2024, meta.year)
        assertEquals(listOf("tt0000010:1:1", "tt0000010:1:2", "tt0000010:2:1"), meta.videos.map { it.id })
        assertEquals("Pilot 2", meta.videos[1].title)
        assertEquals(2, meta.videos[1].episode)
    }

    @Test
    fun `maps streams by kind with headers and quality`() = runBlocking {
        val http = FakeHttp(listOf(route("/stream/", "stremio/streams.json")))
        val streams = StremioAddonClient(http.client).streams(addon(), "movie", "tt0000001")
        assertEquals(5, streams.size, "a stream with nothing playable is dropped")

        val (a1080, a4k, p2p, yt, ext) = streams
        assertEquals(StreamKind.DIRECT, a1080.kind)
        assertEquals(Quality.FHD_1080, a1080.quality)
        assertEquals("org.example.fixture", a1080.sourceId)

        assertEquals(Quality.UHD_4K, a4k.quality, "from behaviorHints.filename")
        assertEquals(mapOf("User-Agent" to "AddonAgent", "Referer" to "https://ref.example.invalid/"), a4k.headers)
        assertEquals("addon-a-4k", a4k.bingeGroup)

        assertEquals(StreamKind.P2P, p2p.kind)
        assertFalse(p2p.kind.supported)
        assertNull(p2p.url)
        assertEquals(1, p2p.fileIdx)

        assertEquals(StreamKind.YOUTUBE, yt.kind)
        assertEquals(StreamKind.EXTERNAL, ext.kind)
        assertEquals("https://site.example.invalid/watch", ext.url)
        assertFalse(ext.kind.playableInApp)
    }

    @Test
    fun `subtitles skip entries without url`() = runBlocking {
        val http = FakeHttp(listOf(route("/subtitles/", "stremio/subtitles.json")))
        val subs = StremioAddonClient(http.client).subtitles(addon(), "movie", "tt0000001")
        assertEquals(listOf("ara"), subs.map { it.lang })
    }
}
