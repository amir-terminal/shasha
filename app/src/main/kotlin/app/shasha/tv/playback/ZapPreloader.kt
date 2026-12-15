package app.shasha.tv.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager
import androidx.media3.exoplayer.source.preload.TargetPreloadStatusControl

/**
 * Instant zapping (ANDROID_TV.md): keeps the channels next to the playing one prepared with a couple of
 * seconds loaded, so CH ± starts at once. [PlayerController] only feeds it channels whose provider allows
 * 2+ connections, never on low-RAM devices and never in the Live TV preview.
 */
@OptIn(UnstableApi::class)
class ZapPreloader(private val context: Context, private val factory: MediaSource.Factory) {
    private var manager: DefaultPreloadManager? = null
    private val items = LinkedHashMap<String, MediaItem>()
    /** The preloaded source the player is using now; kept until the player moves on. */
    private var playing: Pair<String, MediaItem>? = null
    /** Sources the player used before; released on the next [set], once the player has switched. */
    private val retired = ArrayList<MediaItem>()

    private val control = TargetPreloadStatusControl<Int, DefaultPreloadManager.PreloadStatus> { rank ->
        if (rank in 1..2) DefaultPreloadManager.PreloadStatus.specifiedRangeLoaded(PRELOAD_MS)
        else DefaultPreloadManager.PreloadStatus.PRELOAD_STATUS_NOT_PRELOADED
    }

    /** Builds the player through the preload manager so both share threads and bandwidth. */
    fun buildPlayer(builder: ExoPlayer.Builder): ExoPlayer {
        val b = DefaultPreloadManager.Builder(context, control).setMediaSourceFactory(factory)
        val player = b.buildExoPlayer(builder)
        manager = b.build().also { it.setCurrentPlayingIndex(0) }
        return player
    }

    /** Preloads exactly these channels (key → item); others are dropped. */
    fun set(wanted: Map<String, MediaItem>) {
        val m = manager ?: return
        retired.forEach(m::remove)
        retired.clear()
        val keep = playing?.second
        items.entries.removeAll { (key, item) ->
            (wanted[key] != item).also { drop -> if (drop && item != keep) m.remove(item) }
        }
        wanted.entries.forEachIndexed { i, (key, item) ->
            if (items[key] == null) { items[key] = item; m.add(item, i + 1) }
        }
        m.invalidate()
    }

    /** The preloaded source for [key], or null. The caller plays it with `setMediaSource`. */
    fun take(key: String): MediaSource? {
        val m = manager ?: return null
        val item = items.remove(key) ?: run { forgetPlaying(); return null }
        val source = m.getMediaSource(item)
        forgetPlaying()
        playing = key to item
        return source
    }

    fun clear() = set(emptyMap())

    fun release() {
        manager?.release()
        manager = null
        items.clear()
        retired.clear()
        playing = null
    }

    private fun forgetPlaying() {
        playing?.second?.let(retired::add)
        playing = null
    }

    private companion object {
        const val PRELOAD_MS = 2_000L
    }
}
