package app.shasha.tv.data

import app.shasha.core.model.SourceKind
import app.shasha.core.model.VodType
import app.shasha.core.service.WatchRules
import app.shasha.tv.data.db.PlaybackPrefsEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.data.db.WatchProgressEntity
import app.shasha.tv.data.db.WatchlistEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** What a movie or episode is, for saving progress and showing it on Continue watching. */
data class Playable(
    val ref: TitleRef,
    val title: String,
    val episode: EpisodeInfo? = null,
    val poster: String? = null,
    val backdrop: String? = null,
) {
    val itemKey: String get() = ref.key + (episode?.itemSuffix ?: "")
}

/** A Continue watching card (03-01). */
data class ContinueItem(val progress: WatchProgressEntity, val ref: TitleRef) {
    val share: Float get() = WatchRules.share(progress.positionMs, progress.durationMs)
    val remainingMs: Long get() = WatchRules.remainingMs(progress.positionMs, progress.durationMs)
    val sourceKind: SourceKind? get() = progress.sourceKind?.let { runCatching { SourceKind.valueOf(it) }.getOrNull() }
}

/** Watch progress, playback choices per series and My list titles, per profile. */
@Singleton
class WatchRepository @Inject constructor(private val db: ShashaDatabase) {
    /** Writes that must finish even when the screen that asked for them closes (leaving the player). */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun persist(block: suspend WatchRepository.() -> Unit) { scope.launch { block() } }

    suspend fun save(profileId: Long, item: Playable, positionMs: Long, durationMs: Long, sourceKind: SourceKind?, nowMs: Long = System.currentTimeMillis()) {
        val e = item.episode
        db.watch().upsert(
            WatchProgressEntity(
                profileId = profileId, itemKey = item.itemKey, titleKey = item.ref.key, type = item.ref.type,
                title = item.title, season = e?.season, episode = e?.episode, episodeTitle = e?.title,
                poster = item.poster, backdrop = item.backdrop,
                sourceKind = sourceKind?.name, ref = item.ref.encode(),
                positionMs = positionMs, durationMs = durationMs, updatedAtMs = nowMs, queued = false,
            ),
        )
    }

    /** The next episode goes into Continue watching when one finishes. */
    suspend fun queueNext(profileId: Long, next: Playable, nowMs: Long = System.currentTimeMillis()) {
        if (db.watch().get(profileId, next.itemKey)?.let { it.positionMs > 0 } == true) return
        val e = next.episode ?: return
        db.watch().upsert(
            WatchProgressEntity(
                profileId, next.itemKey, next.ref.key, next.ref.type, next.title, e.season, e.episode, e.title,
                next.poster, next.backdrop, null, next.ref.encode(), 0, (e.durationSec ?: 0) * 1000L, nowMs + 1, queued = true,
            ),
        )
    }

    suspend fun get(profileId: Long, itemKey: String): WatchProgressEntity? = db.watch().get(profileId, itemKey)

    fun observeTitle(profileId: Long?, titleKey: String): Flow<List<WatchProgressEntity>> =
        profileId?.let { db.watch().observeTitle(it, titleKey) } ?: flowOf(emptyList())

    /** Continue watching for [profileId] ([WatchRules.continueWatching]). */
    fun continueWatching(profileId: Long?, limit: Int = 20): Flow<List<ContinueItem>> {
        profileId ?: return flowOf(emptyList())
        return db.watch().observeRecent(profileId, 200).map { rows ->
            val progress = rows.map { r ->
                WatchRules.Progress(r.titleKey, r.season?.let { WatchRules.Episode(it, r.episode ?: 0) }, r.positionMs, r.durationMs, r.updatedAtMs, r.queued)
            }
            WatchRules.continueWatching(progress, limit).mapNotNull { p ->
                val r = rows[progress.indexOf(p)]
                TitleRef.decode(r.ref)?.let { ContinueItem(r, it) }
            }
        }
    }

    /** Marks an episode or movie watched (Details X) or clears it again. */
    suspend fun setWatched(profileId: Long, item: Playable, watched: Boolean, durationMs: Long) {
        if (!watched) { db.watch().delete(profileId, item.itemKey); return }
        val d = durationMs.takeIf { it > 0 } ?: ((item.episode?.durationSec ?: 0) * 1000L).takeIf { it > 0 } ?: 1L
        save(profileId, item, d, d, null)
    }

    suspend fun prefs(profileId: Long, titleKey: String): PlaybackPrefsEntity? = db.watch().prefs(profileId, titleKey)

    suspend fun savePrefs(row: PlaybackPrefsEntity) = db.watch().savePrefs(row)

    fun listKeys(profileId: Long?): Flow<Set<String>> =
        profileId?.let { id -> db.watch().observeListKeys(id).map { it.toSet() } } ?: flowOf(emptySet())

    suspend fun setInList(profileId: Long, ref: TitleRef, poster: String?, on: Boolean) {
        if (on) db.watch().addToList(WatchlistEntity(profileId, ref.key, ref.type, ref.title, poster, ref.encode(), System.currentTimeMillis()))
        else db.watch().removeFromList(profileId, ref.key)
    }

    companion object {
        fun isSeries(p: WatchProgressEntity) = p.type == VodType.SERIES.name
    }
}
