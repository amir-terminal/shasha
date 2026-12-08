package app.shasha.tv.playback

import android.content.Context
import android.media.MediaCodecList
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import app.shasha.core.multiview.Multiview
import app.shasha.core.multiview.MultiviewLayout
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveRepository
import app.shasha.tv.data.PlayAttempt
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

enum class TileStatus { EMPTY, LOADING, PLAYING, FAILED, NO_DECODER }

/** One Multiview tile: its channel, how it is doing, and the source of the stream it plays (for stream limits). */
data class MvTile(val channel: LiveChannel? = null, val status: TileStatus = TileStatus.EMPTY, val sourceId: String? = null)

/**
 * Multiview (05-06, ANDROID_TV.md): up to four ExoPlayers, one per tile, all muted but the selected one, each
 * limited to a video height that fits its tile. The full-screen player is released first, so at most one
 * full-quality decoder is ever open besides these.
 *
 * Hardware decoders are limited and vary by device: [decoderLimit] reads what the H.264 decoder says it can
 * run at once; tiles past it, or any tile whose decoder fails to open, show "can't play more videos" instead
 * of starting. A stream that fails moves on to the channel's next stream, like the player.
 */
@OptIn(UnstableApi::class)
@Singleton
class MultiviewController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: OkHttpClient,
    private val live: LiveRepository,
    private val main: PlayerController,
) {
    private val scope = MainScope()
    private val factory = ShashaMediaSourceFactory(http)

    private val _tiles = MutableStateFlow(List(Multiview.MAX_TILES) { MvTile() })
    val tiles: StateFlow<List<MvTile>> = _tiles.asStateFlow()

    private val _players = MutableStateFlow<List<ExoPlayer?>>(List(Multiview.MAX_TILES) { null })
    val players: StateFlow<List<ExoPlayer?>> = _players.asStateFlow()

    private class Slot {
        var player: ExoPlayer? = null
        var attempts: List<PlayAttempt> = emptyList()
        var index = 0
        var job: Job? = null
        var timeout: Job? = null
        var forcedHls = false
    }

    private val slots = List(Multiview.MAX_TILES) { Slot() }
    private var layout = MultiviewLayout.GRID
    private var audio = 0
    private var running = false

    /** Decoders this device says it can run at once (1–4); lowered when one fails to open. */
    var decoderLimit: Int = probeDecoders()
        private set

    private var session = 0

    /**
     * Starts Multiview with [channels] (index = tile; null = empty) in [layout], sound on tile [audio]. Returns
     * this session's number for [close], so a Multiview page that goes away late can't stop a newer one.
     */
    fun open(channels: List<LiveChannel?>, layout: MultiviewLayout, audio: Int = 0): Int {
        main.release()
        stopAll()
        this.layout = layout
        this.audio = audio
        running = true
        _tiles.value = List(Multiview.MAX_TILES) { MvTile(channels.getOrNull(it)) }
        startVisible()
        return ++session
    }

    /** Back from the background, or a layout with more tiles: start what is shown and not playing. */
    fun resume() {
        if (running) return
        running = true
        startVisible()
    }

    /** The app went to the background: free every decoder and connection, keep the channels. */
    fun pause() {
        running = false
        stopAll()
        _tiles.update { list -> list.map { t -> t.copy(status = if (t.channel == null) TileStatus.EMPTY else TileStatus.LOADING) } }
    }

    /** Leaving Multiview ([of] = the number [open] gave; null = whatever is open). */
    fun close(of: Int? = null) {
        if (of != null && of != session) return
        pause()
        _tiles.value = List(Multiview.MAX_TILES) { MvTile() }
    }

    fun setLayout(l: MultiviewLayout) {
        layout = l
        // Hidden tiles stop (their decoder may be needed); shown ones get a size cap for their new place.
        for (i in slots.indices) if (i >= l.tiles) stop(i) else slots[i].player?.let { capSize(it, i) }
        if (audio >= l.tiles) setAudio(0)
        if (running) startVisible()
    }

    fun setAudio(i: Int) {
        audio = i
        slots.forEachIndexed { j, s -> s.player?.volume = if (j == i) 1f else 0f }
    }

    fun setChannel(i: Int, channel: LiveChannel) {
        stop(i)
        _tiles.update { it.toMutableList().also { l -> l[i] = MvTile(channel, TileStatus.LOADING) } }
        if (running && i < layout.tiles) load(i)
    }

    fun clear(i: Int) {
        stop(i)
        _tiles.update { it.toMutableList().also { l -> l[i] = MvTile() } }
    }

    // ---- internals

    private fun startVisible() {
        val shown = (0 until layout.tiles).filter { _tiles.value[it].channel != null }
        shown.forEachIndexed { n, i ->
            if (slots[i].player != null) return@forEachIndexed
            if (n >= decoderLimit) setStatus(i, TileStatus.NO_DECODER) else load(i)
        }
    }

    private fun load(i: Int) {
        val channel = _tiles.value[i].channel ?: return
        val playing = slots.count { it.player != null }
        if (playing >= decoderLimit) { setStatus(i, TileStatus.NO_DECODER); return }
        setStatus(i, TileStatus.LOADING)
        val slot = slots[i]
        slot.job?.cancel()
        slot.job = scope.launch {
            val attempts = runCatching { live.attempts(channel.key) }.getOrDefault(emptyList())
            if (_tiles.value[i].channel?.key != channel.key) return@launch
            slot.attempts = attempts
            if (attempts.isEmpty()) { setStatus(i, TileStatus.FAILED); return@launch }
            start(i, 0)
        }
    }

    private fun start(i: Int, index: Int) {
        val slot = slots[i]
        val a = slot.attempts.getOrNull(index) ?: run { stop(i); setStatus(i, TileStatus.FAILED); return }
        slot.index = index
        slot.forcedHls = false
        val p = slot.player ?: build(i).also { slot.player = it; publish() }
        capSize(p, i)
        p.volume = if (i == audio) 1f else 0f
        p.setMediaItem(mediaItemFor(a.candidate))
        p.prepare()
        p.playWhenReady = true
        _tiles.update { it.toMutableList().also { l -> l[i] = l[i].copy(status = TileStatus.LOADING, sourceId = a.candidate.sourceId) } }
        slot.timeout?.cancel()
        slot.timeout = scope.launch {
            delay(START_TIMEOUT_MS)
            if (_tiles.value[i].status == TileStatus.LOADING) next(i)
        }
    }

    private fun next(i: Int) {
        val slot = slots[i]
        Log.w(TAG, "Tile ${i + 1}: stream ${slot.index + 1}/${slot.attempts.size} failed") // never the link
        slot.player?.stop()
        start(i, slot.index + 1)
    }

    private fun build(i: Int): ExoPlayer =
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(factory)
            // Smaller buffers than full screen: four of these share 1–2 GB boxes.
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(8_000, 15_000, 1_500, 3_000).build())
            // No audio focus: the tiles would take it from each other.
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), false)
            .build()
            .also { p -> p.addListener(listenerFor(i, p)) }

    private fun listenerFor(i: Int, p: ExoPlayer) = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY && slots[i].player === p && _tiles.value[i].status == TileStatus.LOADING) {
                slots[i].timeout?.cancel()
                setStatus(i, TileStatus.PLAYING)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (slots[i].player !== p) return
            when {
                error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> { p.seekToDefaultPosition(); p.prepare() }
                error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> {
                    // The device has no decoder left: this tile and any more than are playing now can't run.
                    stop(i)
                    decoderLimit = slots.count { it.player != null }.coerceAtLeast(1)
                    setStatus(i, TileStatus.NO_DECODER)
                    Log.w(TAG, "Tile ${i + 1}: no decoder free; limit now $decoderLimit")
                }
                !slots[i].forcedHls && error.errorCode in PARSING_ERRORS &&
                    slots[i].attempts.getOrNull(slots[i].index)?.candidate?.format == app.shasha.core.model.StreamFormat.UNKNOWN -> {
                    slots[i].forcedHls = true
                    p.setMediaItem(mediaItemFor(slots[i].attempts[slots[i].index].candidate, forceHls = true)); p.prepare()
                }
                else -> next(i)
            }
        }
    }

    /** Lowest suitable bitrate for small tiles: the video height is capped to what the tile shows. */
    private fun capSize(p: ExoPlayer, i: Int) {
        val rect = layout.rects.getOrNull(i) ?: return
        val screen = context.resources.displayMetrics.heightPixels.coerceAtLeast(720)
        val h = Multiview.maxHeight(rect, screen)
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setMaxVideoSize(Int.MAX_VALUE, h).build()
    }

    private fun stop(i: Int) {
        val slot = slots[i]
        slot.job?.cancel(); slot.timeout?.cancel()
        slot.player?.release()
        slot.player = null
        slot.attempts = emptyList()
        publish()
    }

    private fun stopAll() = slots.indices.forEach(::stop)

    private fun publish() { _players.value = slots.map { it.player } }

    private fun setStatus(i: Int, s: TileStatus) {
        _tiles.update { list -> list.toMutableList().also { it[i] = it[i].copy(status = s) } }
    }

    /** What the device's H.264 hardware decoder says it can run at once, 1–4 (4 when it doesn't say). */
    private fun probeDecoders(): Int = runCatching {
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals("video/avc", true) } &&
                (if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated else !info.name.startsWith("OMX.google.") && !info.name.startsWith("c2.android."))
        }
        codecs.maxOfOrNull { it.getCapabilitiesForType("video/avc").maxSupportedInstances } ?: Multiview.MAX_TILES
    }.getOrDefault(Multiview.MAX_TILES).coerceIn(1, Multiview.MAX_TILES)

    private companion object {
        const val TAG = "Multiview"
        const val START_TIMEOUT_MS = 12_000L
        val PARSING_ERRORS = setOf(
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
        )
    }
}
