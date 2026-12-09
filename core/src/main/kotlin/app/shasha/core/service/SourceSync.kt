package app.shasha.core.service

import app.shasha.core.client.LocalOpener
import app.shasha.core.client.SourceException
import app.shasha.core.client.StremioAddonClient
import app.shasha.core.client.XtreamClient
import app.shasha.core.client.getAndRead
import app.shasha.core.client.isRemote
import app.shasha.core.model.Channel
import app.shasha.core.model.EpgChannel
import app.shasha.core.model.Programme
import app.shasha.core.model.SourceConfig
import app.shasha.core.model.StremioAddon
import app.shasha.core.model.VodItem
import app.shasha.core.model.XtreamAccount
import app.shasha.core.parser.M3uKind
import app.shasha.core.parser.M3uParser
import app.shasha.core.parser.TimeWindow
import app.shasha.core.parser.XmltvParser
import app.shasha.core.security.Redactor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okio.buffer
import okio.source
import java.io.InputStream

/** Rows of the "Building your TV" (01-09) and "Launch & sync" (02-01) lists, in display order. */
enum class SyncJob { LIVE, VOD, GUIDE, ADDONS, CHOICES, SPORTS, DEAD_CHECK }

enum class JobState { PENDING, RUNNING, DONE, FAILED, SKIPPED }

data class JobProgress(
    val job: SyncJob,
    val state: JobState = JobState.PENDING,
    val count: Int = 0,
    /** Names of sources that failed in this job; the job still finishes for the others. */
    val failedSources: List<String> = emptyList(),
    /** Redacted reason for the first failure. */
    val message: String? = null,
)

data class SyncSnapshot(val jobs: List<JobProgress>) {
    val finished: Boolean get() = jobs.none { it.state == JobState.PENDING || it.state == JobState.RUNNING }
    val fraction: Float get() = if (jobs.isEmpty()) 1f else jobs.count { it.state != JobState.PENDING && it.state != JobState.RUNNING }.toFloat() / jobs.size
    operator fun get(job: SyncJob): JobProgress? = jobs.firstOrNull { it.job == job }
}

/**
 * Where synced data goes (Room in the app, a fake in tests). Called on a background thread, in batches.
 * Per source and job: [begin], data calls, then [commit] — `ok = false` means keep the previous data.
 */
interface SyncSink {
    fun begin(sourceId: String, job: SyncJob)
    fun account(sourceId: String, account: XtreamAccount)
    fun channels(sourceId: String, batch: List<Channel>)
    fun vod(sourceId: String, batch: List<VodItem>)
    /** [guideId] identifies one guide file of [sourceId] (a source may announce several). */
    fun guideChannels(sourceId: String, guideId: String, batch: List<EpgChannel>)
    fun programmes(sourceId: String, guideId: String, batch: List<Programme>)
    fun addon(sourceId: String, addon: StremioAddon)
    /** Guide links announced by a playlist header; kept (encrypted) so a guide-only refresh can use them. */
    fun guideUrls(sourceId: String, urls: List<String>) {}
    fun commit(sourceId: String, job: SyncJob, ok: Boolean)
}

/** A job the app runs itself (your choices, sports, dead-channel check). Returns its count. */
fun interface ExtraJob {
    suspend fun run(report: (Int) -> Unit): Int
}

/**
 * Pulls every source into a [SyncSink]: live channels, movies and series, guides, addons, then the
 * app's [ExtraJob]s. Streams large playlists and guides; one failing source or job never stops the rest.
 * Error messages are redacted with each source's secrets.
 */
class SourceSync(
    private val http: OkHttpClient,
    private val sink: SyncSink,
    private val localOpener: LocalOpener = LocalOpener { null },
    private val xmltvParser: () -> XmltvParser = { XmltvParser() },
    private val guidePastDays: Int = 7,
    private val guideFutureDays: Int = 7,
    private val batchSize: Int = 500,
) {
    private class Guide(val source: SourceConfig, val guideId: String, val url: String, val shiftMinutes: Int, val headers: Map<String, String>)

    fun run(
        sources: List<SourceConfig>,
        extras: Map<SyncJob, ExtraJob> = emptyMap(),
        nowMs: Long = System.currentTimeMillis(),
        /** Jobs to run; the rest are SKIPPED. Without LIVE, guides come from [knownGuides] and Xtream's xmltv.php. */
        jobs: Set<SyncJob> = SyncJob.entries.toSet(),
        /** Playlist-header guide links from an earlier sync, by source id. */
        knownGuides: Map<String, List<String>> = emptyMap(),
    ): Flow<SyncSnapshot> = channelFlow {
        val state = LinkedHashMap<SyncJob, JobProgress>()
        SyncJob.entries.forEach { state[it] = JobProgress(it) }
        suspend fun emit() = send(SyncSnapshot(state.values.toList()))
        suspend fun update(job: SyncJob, f: (JobProgress) -> JobProgress) {
            state[job] = f(state.getValue(job)); emit()
        }

        val m3u = sources.filterIsInstance<SourceConfig.M3u>()
        val xtream = sources.filterIsInstance<SourceConfig.Xtream>()
        val addons = sources.filterIsInstance<SourceConfig.StremioAddon>()
        val guides = ArrayList<Guide>()
        sources.filterIsInstance<SourceConfig.Xmltv>().forEach { guides += Guide(it, it.id, it.url, it.shiftMinutes, emptyMap()) }
        m3u.forEach { s -> s.epgUrl?.let { guides += Guide(s, "${s.id}#epg", it, 0, ua(s.userAgent)) } }
        if (SyncJob.LIVE !in jobs) {
            m3u.filter { it.epgUrl == null }.forEach { s ->
                knownGuides[s.id].orEmpty().forEachIndexed { i, u -> guides += Guide(s, "${s.id}#epg$i", u, 0, ua(s.userAgent)) }
            }
            xtream.forEach { s -> guides += Guide(s, "${s.id}#xmltv", XtreamClient(http, s.credentials, s.id, s.userAgent).xmltvUrl(), 0, ua(s.userAgent)) }
        }
        emit()

        // Live (and M3U VOD entries, read in the same pass).
        if (SyncJob.LIVE !in jobs || (m3u.isEmpty() && xtream.isEmpty())) update(SyncJob.LIVE) { it.copy(state = JobState.SKIPPED) }
        else {
            update(SyncJob.LIVE) { it.copy(state = JobState.RUNNING) }
            for (s in m3u) runSource(s, SyncJob.LIVE, ::update) { syncM3u(s, guides) { live, vod -> update(SyncJob.LIVE) { p -> p.copy(count = p.count + live) }; update(SyncJob.VOD) { p -> p.copy(count = p.count + vod) } } }
            for (s in xtream) runSource(s, SyncJob.LIVE, ::update) { syncXtreamLive(s, guides) { n -> update(SyncJob.LIVE) { p -> p.copy(count = p.count + n) } } }
            finish(SyncJob.LIVE, ::update)
        }

        // Movies & series.
        if (SyncJob.VOD !in jobs || xtream.isEmpty() && (m3u.isEmpty() || SyncJob.LIVE !in jobs)) update(SyncJob.VOD) { it.copy(state = JobState.SKIPPED) }
        else {
            update(SyncJob.VOD) { it.copy(state = JobState.RUNNING) }
            for (s in xtream) runSource(s, SyncJob.VOD, ::update) { syncXtreamVod(s) { n -> update(SyncJob.VOD) { p -> p.copy(count = p.count + n) } } }
            finish(SyncJob.VOD, ::update)
        }

        // Guides.
        if (SyncJob.GUIDE !in jobs || guides.isEmpty()) update(SyncJob.GUIDE) { it.copy(state = JobState.SKIPPED) }
        else {
            update(SyncJob.GUIDE) { it.copy(state = JobState.RUNNING) }
            val window = TimeWindow(nowMs - guidePastDays * DAY_MS, nowMs + guideFutureDays * DAY_MS)
            for (g in guides.distinctBy { it.url }) runSource(g.source, SyncJob.GUIDE, ::update) {
                syncGuide(g, window) { n -> update(SyncJob.GUIDE) { p -> p.copy(count = p.count + n) } }
            }
            finish(SyncJob.GUIDE, ::update)
        }

        // Addons.
        if (SyncJob.ADDONS !in jobs || addons.isEmpty()) update(SyncJob.ADDONS) { it.copy(state = JobState.SKIPPED) }
        else {
            update(SyncJob.ADDONS) { it.copy(state = JobState.RUNNING) }
            val client = StremioAddonClient(http)
            for (s in addons) runSource(s, SyncJob.ADDONS, ::update) {
                sink.begin(s.id, SyncJob.ADDONS)
                val manifest = client.fetchManifest(s.manifestUrl)
                sink.addon(s.id, manifest)
                syncAddonChannels(s, manifest, client)
                update(SyncJob.ADDONS) { p -> p.copy(count = p.count + 1) }
            }
            finish(SyncJob.ADDONS, ::update)
        }

        // App jobs.
        for (job in listOf(SyncJob.CHOICES, SyncJob.SPORTS, SyncJob.DEAD_CHECK)) {
            val extra = extras[job]?.takeIf { job in jobs }
            if (extra == null) { update(job) { it.copy(state = JobState.SKIPPED) }; continue }
            update(job) { it.copy(state = JobState.RUNNING) }
            try {
                val n = extra.run { c -> state[job] = state.getValue(job).copy(count = c); trySend(SyncSnapshot(state.values.toList())) }
                update(job) { it.copy(state = JobState.DONE, count = n) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                update(job) { it.copy(state = JobState.FAILED, message = Redactor.redact(e.message ?: e.javaClass.simpleName)) }
            }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun finish(job: SyncJob, update: suspend (SyncJob, (JobProgress) -> JobProgress) -> Unit) =
        update(job) { it.copy(state = if (it.failedSources.isNotEmpty() && it.count == 0) JobState.FAILED else JobState.DONE) }

    /** Runs one source's part of [job]; commits on success, keeps old data and records the failure otherwise. */
    private suspend fun runSource(
        source: SourceConfig,
        job: SyncJob,
        update: suspend (SyncJob, (JobProgress) -> JobProgress) -> Unit,
        block: suspend () -> Unit,
    ) {
        try {
            block()
            sink.commit(source.id, job, ok = true)
            if (source is SourceConfig.M3u && job == SyncJob.LIVE) sink.commit(source.id, SyncJob.VOD, ok = true)
        } catch (e: CancellationException) {
            sink.commit(source.id, job, ok = false)
            throw e
        } catch (e: Exception) {
            sink.commit(source.id, job, ok = false)
            if (source is SourceConfig.M3u && job == SyncJob.LIVE) sink.commit(source.id, SyncJob.VOD, ok = false)
            val msg = Redactor.redact(e.message ?: e.javaClass.simpleName, source.secrets)
            update(job) { it.copy(failedSources = it.failedSources + source.name, message = it.message ?: msg) }
        }
    }

    /**
     * An addon's TV catalogs into Live TV (core [StremioChannels]): every page, each channel once, at most
     * [StremioChannels.MAX_CHANNELS]. Always replaces the addon's channels, so an addon that drops its TV
     * catalogs leaves none behind; a failure keeps the old ones.
     */
    private suspend fun syncAddonChannels(s: SourceConfig.StremioAddon, addon: StremioAddon, client: StremioAddonClient): Int {
        sink.begin(s.id, SyncJob.LIVE)
        val batch = ArrayList<Channel>(batchSize)
        val seen = HashSet<String>()
        var total = 0
        try {
            all@ for (c in StremioChannels.catalogs(addon)) for (genre in StremioChannels.genres(c)) {
                var skip = 0
                var pages = 0
                while (pages++ < StremioChannels.MAX_PAGES) {
                    val page = client.catalog(addon, c.type, c.id, CatalogPaging.extra(c, skip, genre))
                    val fresh = page.filter { seen.add(it.id) }
                    for (p in fresh) {
                        batch += StremioChannels.toChannel(s.id, addon.manifest.name, c, p, genre)
                        if (batch.size >= batchSize) { sink.channels(s.id, batch.toList()); batch.clear() }
                        if (++total >= StremioChannels.MAX_CHANNELS) break@all
                    }
                    // Addons that ignore `skip` send the same page again: nothing new ends the catalog.
                    if (fresh.isEmpty()) break
                    skip = CatalogPaging.nextSkip(c, skip + page.size, page.size) ?: break
                    currentCoroutineContext().ensureActive()
                }
            }
            if (batch.isNotEmpty()) sink.channels(s.id, batch)
            sink.commit(s.id, SyncJob.LIVE, ok = true)
            return total
        } catch (e: Exception) {
            sink.commit(s.id, SyncJob.LIVE, ok = false)
            throw e
        }
    }

    private fun ua(userAgent: String?): Map<String, String> = userAgent?.let { mapOf("User-Agent" to it) } ?: emptyMap()

    private suspend fun syncM3u(s: SourceConfig.M3u, guides: MutableList<Guide>, progress: suspend (Int, Int) -> Unit) {
        val url = s.url ?: throw SourceException.Malformed("No playlist link or file")
        sink.begin(s.id, SyncJob.LIVE)
        sink.begin(s.id, SyncJob.VOD)
        val live = ArrayList<Channel>(batchSize)
        val vod = ArrayList<VodItem>(batchSize)
        var liveTotal = 0
        var vodTotal = 0
        var epgFromHeader: List<String> = emptyList()
        val read: (InputStream) -> Unit = { input ->
            M3uParser().parse(input.source().buffer(), { epgFromHeader = it.epgUrls }) { e ->
                if (e.kind == M3uKind.LIVE) {
                    live += e.toChannel(s.id); liveTotal++
                    if (live.size >= batchSize) { sink.channels(s.id, live.toList()); live.clear() }
                } else {
                    vod += e.toVodItem(s.id); vodTotal++
                    if (vod.size >= batchSize) { sink.vod(s.id, vod.toList()); vod.clear() }
                }
            }
        }
        if (isRemote(url)) http.getAndRead(url, ua(s.userAgent), s.secrets) { read(it.body.byteStream()) }
        else (localOpener.open(url) ?: throw SourceException.Network("The playlist file can't be opened", null)).use(read)
        if (live.isNotEmpty()) sink.channels(s.id, live)
        if (vod.isNotEmpty()) sink.vod(s.id, vod)
        if (liveTotal + vodTotal == 0) throw SourceException.Malformed("No channels found in the playlist")
        // The playlist's own guide links are used when the user gave none.
        sink.guideUrls(s.id, epgFromHeader)
        if (s.epgUrl == null) epgFromHeader.forEachIndexed { i, u -> guides += Guide(s, "${s.id}#epg$i", u, 0, ua(s.userAgent)) }
        progress(liveTotal, vodTotal)
    }

    private suspend fun syncXtreamLive(s: SourceConfig.Xtream, guides: MutableList<Guide>, progress: suspend (Int) -> Unit) {
        val client = XtreamClient(http, s.credentials, s.id, s.userAgent)
        sink.begin(s.id, SyncJob.LIVE)
        sink.account(s.id, client.account())
        val names = client.liveCategories().associate { it.id to it.name }
        val batch = ArrayList<Channel>(batchSize)
        val total = client.liveStreams { st ->
            batch += client.toChannel(st, names)
            if (batch.size >= batchSize) { sink.channels(s.id, batch.toList()); batch.clear() }
        }
        if (batch.isNotEmpty()) sink.channels(s.id, batch)
        guides += Guide(s, "${s.id}#xmltv", client.xmltvUrl(), 0, ua(s.userAgent))
        progress(total)
    }

    private suspend fun syncXtreamVod(s: SourceConfig.Xtream, progress: suspend (Int) -> Unit) {
        val client = XtreamClient(http, s.credentials, s.id, s.userAgent)
        sink.begin(s.id, SyncJob.VOD)
        val vodNames = client.vodCategories().associate { it.id to it.name }
        val seriesNames = client.seriesCategories().associate { it.id to it.name }
        var n = 0
        client.vodStreams().map { client.toVodItem(it, vodNames) }.chunked(batchSize).forEach { sink.vod(s.id, it); n += it.size }
        currentCoroutineContext().ensureActive()
        client.series().map { client.toVodItem(it, seriesNames) }.chunked(batchSize).forEach { sink.vod(s.id, it); n += it.size }
        progress(n)
    }

    private suspend fun syncGuide(g: Guide, window: TimeWindow, progress: suspend (Int) -> Unit) {
        sink.begin(g.source.id, SyncJob.GUIDE)
        val channels = ArrayList<EpgChannel>(batchSize)
        val programmes = ArrayList<Programme>(batchSize)
        var total = 0
        val read: (InputStream) -> Unit = { input ->
            xmltvParser().parse(input, window, g.shiftMinutes, onChannel = { c ->
                channels += c
                if (channels.size >= batchSize) { sink.guideChannels(g.source.id, g.guideId, channels.toList()); channels.clear() }
            }) { p ->
                programmes += p; total++
                if (programmes.size >= batchSize) { sink.programmes(g.source.id, g.guideId, programmes.toList()); programmes.clear() }
            }
        }
        if (isRemote(g.url)) http.getAndRead(g.url, g.headers, g.source.secrets + g.url) { read(it.body.byteStream()) }
        else (localOpener.open(g.url) ?: throw SourceException.Network("The guide file can't be opened", null)).use(read)
        if (channels.isNotEmpty()) sink.guideChannels(g.source.id, g.guideId, channels)
        if (programmes.isNotEmpty()) sink.programmes(g.source.id, g.guideId, programmes)
        progress(total)
    }

    private companion object {
        const val DAY_MS = 86_400_000L
    }
}
