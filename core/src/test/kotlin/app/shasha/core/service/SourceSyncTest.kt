package app.shasha.core.service

import app.shasha.core.FakeHttp
import app.shasha.core.FakeHttp.Companion.raw
import app.shasha.core.FakeHttp.Companion.route
import app.shasha.core.Fixtures
import app.shasha.core.client.LocalOpener
import app.shasha.core.model.Channel
import app.shasha.core.model.EpgChannel
import app.shasha.core.model.Programme
import app.shasha.core.model.SourceConfig
import app.shasha.core.model.StremioAddon
import app.shasha.core.model.VodItem
import app.shasha.core.model.VodType
import app.shasha.core.model.XtreamAccount
import app.shasha.core.model.XtreamCredentials
import app.shasha.core.parser.XmltvTime
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Records what SourceSync writes. */
class RecordingSink : SyncSink {
    val events = mutableListOf<String>()
    val channels = mutableMapOf<String, MutableList<Channel>>()
    val vod = mutableMapOf<String, MutableList<VodItem>>()
    val guideChannels = mutableMapOf<String, MutableList<EpgChannel>>()
    val programmes = mutableMapOf<String, MutableList<Programme>>()
    val addons = mutableListOf<StremioAddon>()
    val accounts = mutableMapOf<String, XtreamAccount>()
    val batches = mutableListOf<Int>()

    override fun begin(sourceId: String, job: SyncJob) { events += "begin $sourceId $job" }
    override fun account(sourceId: String, account: XtreamAccount) { accounts[sourceId] = account }
    override fun channels(sourceId: String, batch: List<Channel>) { batches += batch.size; channels.getOrPut(sourceId) { mutableListOf() } += batch }
    override fun vod(sourceId: String, batch: List<VodItem>) { vod.getOrPut(sourceId) { mutableListOf() } += batch }
    override fun guideChannels(sourceId: String, guideId: String, batch: List<EpgChannel>) { guideChannels.getOrPut(guideId) { mutableListOf() } += batch }
    override fun programmes(sourceId: String, guideId: String, batch: List<Programme>) { programmes.getOrPut(guideId) { mutableListOf() } += batch }
    override fun addon(sourceId: String, addon: StremioAddon) { addons += addon }
    val guideUrls = mutableMapOf<String, List<String>>()
    override fun guideUrls(sourceId: String, urls: List<String>) { guideUrls[sourceId] = urls }
    override fun commit(sourceId: String, job: SyncJob, ok: Boolean) { events += "commit $sourceId $job $ok" }
}

class SourceSyncTest {
    private val now = XmltvTime.parse("20261125020000 +0000")!!
    private val creds = XtreamCredentials("http://xtream.example.invalid:8080", "fixture user", "s3cret-pass")

    private val http = FakeHttp(
        listOf(
            route("playlist.example.invalid", "m3u/basic.m3u"),
            route("epg.example.invalid", "xmltv/guide.xml"),
            route("xmltv.php", "xmltv/guide.xml"),
            route("action=get_live_categories", "xtream/live_categories.json"),
            route("action=get_live_streams", "xtream/live_streams.json"),
            route("action=get_vod_categories", "xtream/vod_categories.json"),
            route("action=get_vod_streams", "xtream/vod_streams.json"),
            route("action=get_series_categories", "xtream/series_categories.json"),
            route("action=get_series", "xtream/series.json"),
            route("player_api.php", "xtream/account.json"),
            route("addon.example.invalid/manifest.json", "stremio/manifest.json"),
            raw("broken.example.invalid", "", 500),
        ),
    )

    private val m3u = SourceConfig.M3u("m1", "Playlist", "http://playlist.example.invalid/get.php?username=u&password=p")
    private val xtream = SourceConfig.Xtream("x1", "Xtream", creds)
    private val addon = SourceConfig.StremioAddon("a1", "Addon", "https://addon.example.invalid/manifest.json")

    private fun run(sink: RecordingSink, vararg sources: SourceConfig, extras: Map<SyncJob, ExtraJob> = emptyMap(), batch: Int = 500, opener: LocalOpener = LocalOpener { null }) =
        runBlocking { SourceSync(http.client, sink, opener, batchSize = batch).run(sources.toList(), extras, now).toList() }

    @Test
    fun `syncs every kind of source into the sink`() {
        val sink = RecordingSink()
        val snapshots = run(sink, m3u, xtream, addon, extras = mapOf(SyncJob.CHOICES to ExtraJob { report -> report(1); 3 }))
        val last = snapshots.last()
        assertTrue(last.finished)
        assertEquals(1f, last.fraction)

        assertEquals(3, sink.channels.getValue("m1").size)
        assertEquals(1, sink.vod.getValue("m1").size)
        assertEquals(2, sink.channels.getValue("x1").size)
        assertEquals(listOf(VodType.MOVIE, VodType.MOVIE, VodType.SERIES), sink.vod.getValue("x1").map { it.type })
        assertNotNull(sink.accounts["x1"])
        assertEquals(1, sink.addons.size)

        assertEquals(3 + 2, last[SyncJob.LIVE]!!.count)
        assertEquals(1 + 3, last[SyncJob.VOD]!!.count)
        assertEquals(1, last[SyncJob.ADDONS]!!.count)
        assertEquals(JobState.DONE, last[SyncJob.CHOICES]!!.state)
        assertEquals(3, last[SyncJob.CHOICES]!!.count)
        assertEquals(JobState.SKIPPED, last[SyncJob.SPORTS]!!.state)

        // Guides: two from the playlist header plus the Xtream xmltv.php; one fixture of 6 programmes each.
        assertEquals(setOf("m1#epg0", "m1#epg1", "x1#xmltv"), sink.programmes.keys)
        assertEquals(JobState.DONE, last[SyncJob.GUIDE]!!.state)
        assertTrue(sink.events.contains("commit m1 VOD true"))
        assertTrue(sink.events.contains("commit x1 GUIDE true"))
    }

    @Test
    fun `a failing source keeps its old data and the others finish`() {
        val sink = RecordingSink()
        val broken = SourceConfig.M3u("bad", "Broken list", "http://broken.example.invalid/list.m3u?password=topsecret")
        val last = run(sink, broken, m3u).last()
        val live = last[SyncJob.LIVE]!!
        assertEquals(JobState.DONE, live.state)
        assertEquals(listOf("Broken list"), live.failedSources)
        assertFalse(live.message!!.contains("topsecret"))
        assertTrue(sink.events.contains("commit bad LIVE false"))
        assertTrue(sink.events.contains("commit bad VOD false"))
        assertEquals(3, sink.channels.getValue("m1").size)
    }

    @Test
    fun `a job fails when every source in it fails`() {
        val bad = SourceConfig.StremioAddon("a2", "Bad addon", "https://broken.example.invalid/manifest.json")
        val last = run(RecordingSink(), bad).last()
        assertEquals(JobState.FAILED, last[SyncJob.ADDONS]!!.state)
        assertEquals(JobState.SKIPPED, last[SyncJob.LIVE]!!.state)
    }

    @Test
    fun `channels are written in batches`() {
        val sink = RecordingSink()
        run(sink, m3u, batch = 2)
        assertEquals(listOf(2, 1), sink.batches)
    }

    @Test
    fun `a playlist file is read through the local opener`() {
        val sink = RecordingSink()
        val file = SourceConfig.M3u("f1", "USB list", "content://usb/list.m3u")
        val last = run(sink, file, opener = { if (it == "content://usb/list.m3u") Fixtures.stream("m3u/basic.m3u") else null }).last()
        assertEquals(3, sink.channels.getValue("f1").size)
        assertEquals(JobState.DONE, last[SyncJob.LIVE]!!.state)
    }

    @Test
    fun `an extra job failure is reported without stopping later jobs`() {
        val last = run(
            RecordingSink(), addon,
            extras = mapOf(SyncJob.CHOICES to ExtraJob { error("boom") }, SyncJob.SPORTS to ExtraJob { 2 }),
        ).last()
        assertEquals(JobState.FAILED, last[SyncJob.CHOICES]!!.state)
        assertEquals(JobState.DONE, last[SyncJob.SPORTS]!!.state)
    }

    @Test
    fun `the Xtream password never appears in progress messages`() {
        val failing = FakeHttp(listOf(raw("player_api.php", "", 500)))
        val last = runBlocking { SourceSync(failing.client, RecordingSink()).run(listOf(xtream), nowMs = now).toList() }.last()
        val msg = last[SyncJob.LIVE]!!.message!!
        assertFalse(msg.contains("s3cret-pass"), msg)
        assertFalse(msg.contains("fixture user"), msg)
    }

    @Test
    fun `guide-only refresh uses known header links and xmltv php`() {
        val first = RecordingSink()
        run(first, m3u)
        assertEquals(2, first.guideUrls.getValue("m1").size)

        val sink = RecordingSink()
        val last = runBlocking {
            SourceSync(http.client, sink).run(listOf(m3u, xtream), nowMs = now, jobs = setOf(SyncJob.GUIDE), knownGuides = first.guideUrls).toList()
        }.last()
        assertEquals(JobState.SKIPPED, last[SyncJob.LIVE]!!.state)
        assertEquals(JobState.SKIPPED, last[SyncJob.VOD]!!.state)
        assertEquals(JobState.DONE, last[SyncJob.GUIDE]!!.state)
        assertTrue(sink.channels.isEmpty())
        assertEquals(setOf("m1#epg0", "m1#epg1", "x1#xmltv"), sink.programmes.keys)
    }
}
