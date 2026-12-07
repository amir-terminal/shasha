package app.shasha.tv.platform

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import app.shasha.tv.MainActivity
import app.shasha.tv.data.ContinueItem
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.TitleRef
import app.shasha.tv.data.WatchRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** A Watch Next row opened from the TV home: which profile and what to play. */
data class WatchNextLink(val profileId: Long, val ref: TitleRef, val season: Int, val episode: Int) {
    companion object {
        private const val EXTRA_PROFILE = "app.shasha.tv.watchnext.PROFILE"
        private const val EXTRA_REF = "app.shasha.tv.watchnext.REF"
        private const val EXTRA_SEASON = "app.shasha.tv.watchnext.SEASON"
        private const val EXTRA_EPISODE = "app.shasha.tv.watchnext.EPISODE"
        const val ACTION = "app.shasha.tv.action.WATCH_NEXT"

        fun intent(context: Context, profileId: Long, item: ContinueItem): Intent =
            Intent(context, MainActivity::class.java).setAction(ACTION)
                .putExtra(EXTRA_PROFILE, profileId)
                .putExtra(EXTRA_REF, item.ref.encode())
                .putExtra(EXTRA_SEASON, item.progress.season ?: -1)
                .putExtra(EXTRA_EPISODE, item.progress.episode ?: -1)

        fun from(intent: Intent?): WatchNextLink? {
            if (intent?.action != ACTION) return null
            val ref = intent.getStringExtra(EXTRA_REF)?.let { TitleRef.decode(it) } ?: return null
            val profile = intent.getLongExtra(EXTRA_PROFILE, -1L).takeIf { it >= 0 } ?: return null
            return WatchNextLink(profile, ref, intent.getIntExtra(EXTRA_SEASON, -1), intent.getIntExtra(EXTRA_EPISODE, -1))
        }
    }
}

/**
 * Publishes the active profile's Continue watching to the TV home's "Watch Next" row
 * (ANDROID_TV.md › System integrations), with the platform TvContract (Android 8+; no extra library).
 * The row is visible to everyone at the TV, so a PIN-protected profile publishes nothing and clears it.
 * Launchers differ in what they show (VERIFY on Google TV vs Android TV); Fire TV has no such row and
 * every call simply fails quietly.
 */
@Singleton
class WatchNextPublisher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val session: ProfileSession,
    private val profiles: ProfileRepository,
    private val watch: WatchRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    fun start() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        scope.launch {
            session.activeId
                .flatMapLatest { id ->
                    // No profile picked yet in this run: leave the row as the last profile left it.
                    if (id == null) return@flatMapLatest emptyFlow()
                    val profile = profiles.get(id)
                    if (profile == null || profile.pinEnabled) flowOf(id to emptyList())
                    else watch.continueWatching(id, LIMIT).map { id to it }
                }
                .distinctUntilChanged()
                .debounce(DEBOUNCE_MS)
                .collect { (id, items) -> runCatching { publish(id, items) }.onFailure { Log.i(TAG, "Watch Next not updated: ${it.javaClass.simpleName}") } }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @SuppressLint("Range")
    private fun publish(profileId: Long, items: List<ContinueItem>) {
        val resolver = context.contentResolver
        // Our own rows only: the provider returns just what this app inserted.
        val existing = HashMap<String, Long>()
        resolver.query(TvContract.WatchNextPrograms.CONTENT_URI, arrayOf(TvContract.WatchNextPrograms._ID, TvContract.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID), null, null, null)?.use { c ->
            while (c.moveToNext()) existing[c.getString(1) ?: continue] = c.getLong(0)
        }
        val wanted = items.associateBy { "$profileId:${it.progress.itemKey}" }
        existing.filterKeys { it !in wanted }.values.forEach { resolver.delete(TvContract.buildWatchNextProgramUri(it), null, null) }
        wanted.forEach { (key, item) ->
            val values = values(key, profileId, item)
            val id = existing[key]
            if (id != null) resolver.update(TvContract.buildWatchNextProgramUri(id), values, null, null)
            else resolver.insert(TvContract.WatchNextPrograms.CONTENT_URI, values)
        }
        Log.i(TAG, "Watch Next: ${wanted.size} rows, ${existing.size - existing.keys.count { it in wanted }} removed")
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun values(key: String, profileId: Long, item: ContinueItem): ContentValues {
        val p = item.progress
        val episode = p.season != null
        return ContentValues().apply {
            put(TvContract.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID, key)
            put(TvContract.WatchNextPrograms.COLUMN_TYPE, if (episode) TvContract.WatchNextPrograms.TYPE_TV_EPISODE else TvContract.WatchNextPrograms.TYPE_MOVIE)
            put(
                TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE,
                if (p.queued) TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT else TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE,
            )
            put(TvContract.WatchNextPrograms.COLUMN_TITLE, p.title)
            if (episode) {
                put(TvContract.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER, p.season.toString())
                p.episode?.let { put(TvContract.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER, it.toString()) }
                p.episodeTitle?.let { put(TvContract.WatchNextPrograms.COLUMN_EPISODE_TITLE, it) }
            }
            // Artwork from the user's own source; an address carrying credentials is never handed to the launcher.
            safeArt(p.backdrop ?: p.poster)?.let {
                put(TvContract.WatchNextPrograms.COLUMN_POSTER_ART_URI, it)
                put(TvContract.WatchNextPrograms.COLUMN_POSTER_ART_ASPECT_RATIO, TvContract.WatchNextPrograms.ASPECT_RATIO_16_9)
            }
            put(TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS, p.updatedAtMs)
            if (p.durationMs > 0) {
                put(TvContract.WatchNextPrograms.COLUMN_DURATION_MILLIS, p.durationMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                put(TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, p.positionMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            }
            put(TvContract.WatchNextPrograms.COLUMN_INTENT_URI, WatchNextLink.intent(context, profileId, item).toUri(Intent.URI_INTENT_SCHEME))
        }
    }

    private companion object {
        const val TAG = "WatchNext"
        const val LIMIT = 10
        const val DEBOUNCE_MS = 2_000L

        fun safeArt(url: String?): String? {
            val u = url?.takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: return null
            val lower = u.lowercase()
            return u.takeUnless { "password" in lower || "username" in lower || "@" in u.substringAfter("://").substringBefore('/') }
        }
    }
}
