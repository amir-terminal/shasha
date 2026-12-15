package app.shasha.tv.data

import app.shasha.core.service.EpgIndex
import app.shasha.core.service.ExtraJob
import app.shasha.core.service.SourceSync
import app.shasha.core.service.SyncJob
import app.shasha.core.service.SyncSnapshot
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.platform.SettingsRepo
import kotlinx.coroutines.CoroutineScope
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs one sync at a time and shares its progress with Building your TV (01-09), Launch & sync (02-01),
 * Sources (07-01) and the refresh workers.
 */
@Singleton
class SyncCoordinator @Inject constructor(
    private val repo: SourceRepository,
    private val db: ShashaDatabase,
    private val http: OkHttpClient,
    private val settings: SettingsRepo,
    private val indexer: ChannelIndexer,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<SyncSnapshot?>(null)
    private val _running = MutableStateFlow(false)
    private var current: Job? = null

    /** Latest progress of the running (or last) sync. */
    val state: StateFlow<SyncSnapshot?> = _state.asStateFlow()
    val running: StateFlow<Boolean> = _running.asStateFlow()

    /** Starts a sync unless one is running; returns the running one. [only] limits it to one source. */
    @Synchronized
    fun start(jobs: Set<SyncJob> = SyncJob.entries.toSet(), only: String? = null): Job {
        current?.takeIf { it.isActive }?.let { return it }
        _running.value = true
        return scope.launch {
            // A failed refresh keeps the previous data; it must never take the app down.
            try {
                run(jobs, only)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Sync stopped: ${e.javaClass.simpleName}") // class only: messages can hold links
            } finally {
                _running.value = false
            }
        }.also { current = it }
    }

    private suspend fun run(jobs: Set<SyncJob>, only: String?) {
        val now = System.currentTimeMillis()
        val configs = repo.configs().filter { only == null || it.id == only }
        for (c in configs) db.sources().get(c.id)?.let { db.sources().upsert(it.copy(lastOk = null, lastError = null)) }

        val headerGuides = ConcurrentHashMap<String, List<String>>()
        val known = configs.associate { it.id to repo.secretsOf(it.id)?.headerGuides.orEmpty() }
        val sink = RoomSyncSink(db, configs, onGuideUrls = { id, urls -> headerGuides[id] = urls })
        val choices = settings.current().cleanup
        val extras = mapOf(
            // Cleanup choices are applied when lists are read; this counts what they hide.
            SyncJob.CHOICES to ExtraJob {
                val keep = choices.keepLanguages.toList()
                db.channels().countHidden(choices.hideAdult, choices.hideLoops, choices.hideOtherLanguages && keep.isNotEmpty(), keep.ifEmpty { listOf("") })
            },
            // SPORTS (milestone 9) and DEAD_CHECK (milestone 10) are reported as skipped until then.
        )

        var last: SyncSnapshot? = null
        SourceSync(http, sink, repo.opener).run(configs, extras, now, jobs, known).collect { _state.value = it; last = it }

        headerGuides.forEach { (id, urls) -> repo.saveHeaderGuides(id, urls) }
        last?.jobs?.forEach { p ->
            val msg = p.message ?: return@forEach
            configs.filter { it.name in p.failedSources }.forEach { c ->
                db.sources().get(c.id)?.let { db.sources().upsert(it.copy(lastOk = false, lastError = msg)) }
            }
        }
        db.guide().prune(EpgIndex.pruneBefore(now, CATCHUP_DAYS))
        indexer.rebuild()
        settings.update { it.copy(lastSyncMs = now) }
    }

    private companion object {
        const val CATCHUP_DAYS = 7
        const val TAG = "SyncCoordinator"
    }
}
