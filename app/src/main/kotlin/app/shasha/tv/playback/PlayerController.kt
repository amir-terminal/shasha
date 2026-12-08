package app.shasha.tv.playback

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import app.shasha.tv.data.Playable
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import app.shasha.core.model.StreamFormat
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveRepository
import app.shasha.tv.data.PlayAttempt
import app.shasha.tv.platform.SettingsRepo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/** Live TV preview (muted, silent fallback) or the full-screen player (sound, Stream error screen). */
enum class PlayMode { PREVIEW, FULL }

enum class PlayStatus { IDLE, LOADING, PLAYING, FAILED, NO_STREAMS }

/** Plain-language causes for 06-03. */
enum class FailureCause { TIMEOUT, NOT_ALLOWED, NOT_FOUND, SERVER, NETWORK, FORMAT, DECODER, UNKNOWN }

/** What the Stream error screen shows. [details] never contain a link or a login. */
data class Failure(val cause: FailureCause, val attempt: Int, val details: List<String>)

/** The alternatives check on the Stream error screen. */
sealed interface ProbeState {
    data object Untested : ProbeState
    data object Checking : ProbeState
    data class Working(val ms: Long) : ProbeState
    data object Failed : ProbeState
}

/** Quality and codec chips (05-01) and the Live TV preview chip. */
data class StreamInfo(val height: Int?, val bitrate: Int?, val format: StreamFormat, val audioChannels: Int?, val audioLanguage: String?)

/** A past programme played from the channel's archive (catch-up). */
data class Replay(val startMs: Long, val stopMs: Long, val title: String)

/** A movie or episode (milestone 7). */
data class VodPlay(val item: Playable)

/** An audio, subtitle or video track of the playing stream (05-03). */
data class TrackChoice(val group: TrackGroup, val index: Int, val format: Format, val selected: Boolean) {
    val language: String? get() = format.language?.takeIf { it != C.LANGUAGE_UNDETERMINED }
}

data class PlaybackState(
    val channel: LiveChannel? = null,
    /** Set while a past programme plays instead of the live channel. */
    val replay: Replay? = null,
    /** Set while a movie or episode plays ([channel] is null then). */
    val vod: VodPlay? = null,
    val mode: PlayMode = PlayMode.PREVIEW,
    val attempts: List<PlayAttempt> = emptyList(),
    val index: Int = 0,
    val status: PlayStatus = PlayStatus.IDLE,
    val failure: Failure? = null,
    /** Next source is tried at this time (06-03 countdown); null = auto-switch off or nothing left. */
    val switchAtMs: Long? = null,
    val autoSwitch: Boolean = true,
    val probes: Map<Int, ProbeState> = emptyMap(),
    val info: StreamInfo? = null,
    val preloaded: Boolean = false,
    /** A replay reached its end. */
    val ended: Boolean = false,
) {
    val current: PlayAttempt? get() = attempts.getOrNull(index)
}

/**
 * The one player of the app (milestone 5). Live TV's muted preview and the full-screen player share it,
 * so OK on a channel goes full screen without loading again.
 *
 * A stream fails when it errors or shows no video within [START_TIMEOUT_MS]. In the preview the next
 * stream is tried at once; full screen the Stream error screen counts down [SWITCH_DELAY_MS] first.
 * The player is released when the app stops (screens start it again when they come back).
 */
@OptIn(UnstableApi::class)
@Singleton
class PlayerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: OkHttpClient,
    private val live: LiveRepository,
    private val settings: SettingsRepo,
) {
    private val scope = MainScope()
    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    /**
     * The Player page is on screen. Leaving it keeps the channel playing in [PlayMode.FULL] (for the mini player
     * and coming back), so the mode alone doesn't say the viewer is watching. Counted, as a Player page that
     * replaces another comes in before the old one leaves.
     */
    val pageShown: Boolean get() = pages.get() > 0
    private val pages = java.util.concurrent.atomic.AtomicInteger(0)
    fun pageEntered() { pages.incrementAndGet() }
    fun pageLeft() { pages.updateAndGet { (it - 1).coerceAtLeast(0) } }

    private val mediaSources = ShashaMediaSourceFactory(http)
    private val preloader = ZapPreloader(context, mediaSources)
    val lowRam: Boolean = (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).let { it.isLowRamDevice || it.memoryClass < 192 }

    private var startJob: Job? = null
    private var timeoutJob: Job? = null
    private var switchJob: Job? = null
    private var probeJob: Job? = null
    private var startedAtMs = 0L
    private var forcedHls = false
    private var resumePositionMs = 0L

    private val _cues = MutableStateFlow<List<String>>(emptyList())
    /** Lines of the selected embedded subtitle track; the screen draws them in the chosen style. */
    val cues: StateFlow<List<String>> = _cues.asStateFlow()

    private val _tracks = MutableStateFlow(Tracks.EMPTY)
    val tracks: StateFlow<Tracks> = _tracks.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) onReady()
            if (playbackState == Player.STATE_ENDED) _state.update { it.copy(ended = true) }
        }

        override fun onPlayerError(error: PlaybackException) = onError(error)

        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) { _tracks.value = tracks; updateInfo() }
        override fun onCues(cueGroup: CueGroup) { _cues.value = cueGroup.cues.mapNotNull { it.text?.toString()?.takeIf(String::isNotBlank) } }
        override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) = updateInfo()
    }

    private fun ensurePlayer(): ExoPlayer = _player.value ?: preloader.buildPlayer(
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSources)
            // Small buffers: many TV boxes have 1–2 GB of RAM.
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 30_000, 1_500, 3_000).build())
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true),
    ).also { p ->
        p.addListener(listener)
        scope.launch {
            p.videoChangeFrameRateStrategy =
                if (settings.current().matchFrameRate) C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS else C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
        }
        _player.value = p
    }

    /** Plays [channel] (or switches mode if it is already playing). */
    fun play(channel: LiveChannel, mode: PlayMode) {
        val s = _state.value
        if (s.channel?.key == channel.key && s.replay == null && s.status != PlayStatus.IDLE && _player.value != null) {
            setMode(mode)
            return
        }
        load(channel, null, null, mode) { live.attempts(channel.key) }
    }

    /**
     * Plays a past programme of [channel] full screen (Catch-up, the guide), from its start or from
     * [positionMs] (coming back from the background).
     */
    fun playReplay(channel: LiveChannel, replay: Replay, positionMs: Long = 0L) {
        val s = _state.value
        if (s.channel?.key == channel.key && s.replay == replay && s.status != PlayStatus.IDLE && _player.value != null) return
        preloader.clear()
        resumePositionMs = positionMs
        load(channel, replay, null, PlayMode.FULL) { live.replayAttempts(channel.key, replay.startMs, replay.stopMs) }
    }

    /**
     * Plays a movie or episode full screen from [positionMs], trying [attempts] in order (best first); a
     * stream that fails moves on to the next one and keeps the position. [startIndex] = a stream picked in
     * the Streams panel.
     */
    fun playVod(item: Playable, attempts: List<PlayAttempt>, positionMs: Long, startIndex: Int = 0) {
        val s = _state.value
        if (s.vod?.item?.itemKey == item.itemKey && s.index == startIndex && s.status != PlayStatus.IDLE && _player.value != null) return
        preloader.clear()
        resumePositionMs = positionMs
        _cues.value = emptyList()
        load(null, null, VodPlay(item), PlayMode.FULL, startIndex) { attempts }
    }

    private fun same(s: PlaybackState, channel: LiveChannel?, replay: Replay?, vod: VodPlay?): Boolean =
        s.channel?.key == channel?.key && s.replay == replay && s.vod?.item?.itemKey == vod?.item?.itemKey

    private fun load(channel: LiveChannel?, replay: Replay?, vod: VodPlay?, mode: PlayMode, startIndex: Int = 0, attemptsOf: suspend () -> List<PlayAttempt>) {
        cancelJobs()
        _state.value = PlaybackState(channel = channel, replay = replay, vod = vod, mode = mode, status = PlayStatus.LOADING)
        applyVolume(mode)
        // Track choices belong to one title: start each item from the defaults.
        _player.value?.let { p ->
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .clearOverrides().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE).build()
        }
        _cues.value = emptyList()
        startJob = scope.launch {
            val attempts = attemptsOf()
            val now = _state.value
            if (!same(now, channel, replay, vod)) return@launch
            if (attempts.isEmpty()) {
                _player.value?.stop()
                _state.update { it.copy(status = PlayStatus.NO_STREAMS) }
                return@launch
            }
            _state.update { it.copy(attempts = attempts) }
            start(startIndex.coerceIn(0, attempts.lastIndex))
        }
    }

    fun setMode(mode: PlayMode) {
        _state.update { it.copy(mode = mode) }
        applyVolume(mode)
        if (mode == PlayMode.PREVIEW) {
            switchJob?.cancel(); probeJob?.cancel()
            _state.update { it.copy(switchAtMs = null) }
            preloader.clear()
            // The preview never shows the error screen: move on quietly.
            if (_state.value.status == PlayStatus.FAILED) next()
        }
    }

    /** Tries stream [i] (Play selected source, or the countdown). */
    fun tryAttempt(i: Int) {
        val s = _state.value
        if (i !in s.attempts.indices) return
        cancelJobs()
        start(i)
    }

    /** The countdown and "Stop auto-switch" on 06-03. Turning it off keeps the error up. */
    fun setAutoSwitch(on: Boolean) {
        _state.update { it.copy(autoSwitch = on) }
        switchJob?.cancel()
        if (on) scheduleSwitch() else _state.update { it.copy(switchAtMs = null) }
    }

    fun retry() = tryAttempt(_state.value.index)

    fun stop() {
        cancelJobs()
        _player.value?.stop()
        preloader.clear()
        _state.value = PlaybackState()
    }

    /** App went to the background: free the decoder and the connection. */
    fun release() {
        cancelJobs()
        preloader.release()
        _player.value?.let { it.removeListener(listener); it.release() }
        _player.value = null
        _maxHeight.value = null
        _state.update { it.copy(status = PlayStatus.IDLE, info = null) }
    }

    // ---- tracks (05-03)

    fun audioTracks(): List<TrackChoice> = choices(C.TRACK_TYPE_AUDIO)
    fun textTracks(): List<TrackChoice> = choices(C.TRACK_TYPE_TEXT)
    fun videoTracks(): List<TrackChoice> = choices(C.TRACK_TYPE_VIDEO)

    private fun choices(type: Int): List<TrackChoice> = _tracks.value.groups.filter { it.type == type }.flatMap { g ->
        (0 until g.length).filter { g.isTrackSupported(it) }.map { i -> TrackChoice(g.mediaTrackGroup, i, g.getTrackFormat(i), g.isTrackSelected(i)) }
    }

    fun selectTrack(type: Int, track: TrackChoice) {
        val p = _player.value ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(track.group, track.index))
            .build()
    }

    /** Subtitles from the stream off (an addon file may still be drawn by the screen). */
    fun disableText() {
        val p = _player.value ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        _cues.value = emptyList()
    }

    private val _maxHeight = MutableStateFlow<Int?>(null)
    /** The quality cap in force on the player (null = Auto); it stays across channels until the player is released. */
    val maxHeight: StateFlow<Int?> = _maxHeight.asStateFlow()

    /** Quality: null = Auto, else the highest picture height allowed. */
    fun setMaxHeight(height: Int?) {
        val p = _player.value ?: return
        _maxHeight.value = height
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .setMaxVideoSize(Int.MAX_VALUE, height ?: Int.MAX_VALUE)
            .build()
    }

    /** Instant zapping: what is around the playing channel in the list being zapped through. */
    fun preloadAround(neighbours: List<LiveChannel>) {
        scope.launch {
            val s = settings.current()
            val allowed = s.instantSwitching && !lowRam && _state.value.mode == PlayMode.FULL && _state.value.replay == null
            val items = if (!allowed) emptyList() else neighbours.mapNotNull { c ->
                if (!live.allowsPreload(c.sourceId)) return@mapNotNull null
                live.attempts(c.key).firstOrNull()?.let { c.key to it }
            }
            preloader.set(items.associate { (key, a) -> key to mediaItemFor(a.candidate) })
        }
    }

    // ---- internals

    private fun start(i: Int) {
        val s = _state.value
        val attempt = s.attempts.getOrNull(i) ?: return
        val player = ensurePlayer()
        forcedHls = false
        _state.update { it.copy(index = i, status = PlayStatus.LOADING, failure = null, switchAtMs = null, info = null, preloaded = false) }
        val key = s.channel?.key
        val preloaded = if (i == 0 && key != null && s.replay == null) preloader.take(key) else null
        when {
            preloaded != null -> player.setMediaSource(preloaded)
            (s.replay != null || s.vod != null) && resumePositionMs > 0 -> player.setMediaItem(mediaItemFor(attempt.candidate), resumePositionMs)
            else -> player.setMediaItem(mediaItemFor(attempt.candidate))
        }
        _state.update { it.copy(preloaded = preloaded != null) }
        player.prepare()
        player.playWhenReady = true
        startedAtMs = System.currentTimeMillis()
        armTimeout()
    }

    private fun armTimeout() {
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay(START_TIMEOUT_MS)
            if (_state.value.status == PlayStatus.LOADING) fail(FailureCause.TIMEOUT, listOf("error: timeout after ${START_TIMEOUT_MS / 1000} s", "last HTTP status: none"))
        }
    }

    private fun onReady() {
        val s = _state.value
        if (s.status != PlayStatus.LOADING) return
        timeoutJob?.cancel()
        _state.update { it.copy(status = PlayStatus.PLAYING) }
        updateInfo()
        // Replay links change with every programme: only live streams feed the ranking.
        if (s.replay == null) s.current?.let { a -> scope.launch { live.recordResult(a.candidate, true, System.currentTimeMillis() - startedAtMs) } }
    }

    private fun onError(e: PlaybackException) {
        val p = _player.value ?: return
        // A live stream fell behind its window: jump back to live, it isn't broken.
        if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            p.seekToDefaultPosition(); p.prepare(); return
        }
        val s = _state.value
        val a = s.current ?: return
        // A link without an extension that isn't TS/MP4 may be HLS: try that once before giving up on it.
        if (!forcedHls && a.candidate.format == StreamFormat.UNKNOWN && e.errorCode in PARSING_ERRORS) {
            forcedHls = true
            p.setMediaItem(mediaItemFor(a.candidate, forceHls = true)); p.prepare(); armTimeout()
            return
        }
        val http = (e.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        val cause = when {
            http == 401 || http == 403 -> FailureCause.NOT_ALLOWED
            http == 404 || http == 410 -> FailureCause.NOT_FOUND
            http != null && http >= 500 -> FailureCause.SERVER
            e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> FailureCause.TIMEOUT
            e.errorCode in 2000..2999 -> FailureCause.NETWORK
            e.errorCode in PARSING_ERRORS -> FailureCause.FORMAT
            e.errorCode in 4000..4999 -> FailureCause.DECODER
            else -> FailureCause.UNKNOWN
        }
        fail(cause, listOf("error: ${e.errorCodeName}", "last HTTP status: ${http ?: "none"}"))
    }

    private fun fail(cause: FailureCause, extra: List<String>) {
        timeoutJob?.cancel()
        val s = _state.value
        val a = s.current ?: return
        Log.w(TAG, "Stream failed: ${cause.name} attempt ${s.index + 1}/${s.attempts.size}") // no link: it can hold a login
        if (s.replay == null) scope.launch { live.recordResult(a.candidate, false, null) }
        // A movie that breaks halfway carries on from there on the next source.
        if (s.vod != null) _player.value?.currentPosition?.takeIf { it > resumePositionMs }?.let { resumePositionMs = it }
        _player.value?.stop()
        val details = listOf(
            "attempt: ${s.index + 1} of ${s.attempts.size}",
            "format: " + formatLabel(a.candidate.format, a.candidate.url),
            "host: " + (a.candidate.url?.toHttpUrlOrNull()?.let { "${it.host}:${it.port}" } ?: "–"),
            "user-agent: " + (if (a.candidate.headers.keys.any { it.equals("User-Agent", true) }) "custom" else "app default"),
        ) + extra
        _state.update { it.copy(status = PlayStatus.FAILED, failure = Failure(cause, s.index, details), info = null) }
        if (s.mode == PlayMode.PREVIEW) next() else { scheduleSwitch(); probeOthers() }
    }

    /** The next stream after the current one, if any. */
    private fun next() {
        val s = _state.value
        if (s.index + 1 < s.attempts.size) start(s.index + 1)
    }

    private fun scheduleSwitch() {
        val s = _state.value
        if (!s.autoSwitch || s.index + 1 >= s.attempts.size || s.status != PlayStatus.FAILED) return
        val at = System.currentTimeMillis() + SWITCH_DELAY_MS
        _state.update { it.copy(switchAtMs = at) }
        switchJob = scope.launch {
            delay(SWITCH_DELAY_MS)
            if (isActive) next()
        }
    }

    /** Checks the other streams one at a time (never in parallel: providers limit connections). */
    private fun probeOthers() {
        probeJob?.cancel()
        val s = _state.value
        probeJob = scope.launch {
            for ((i, a) in s.attempts.withIndex()) {
                if (i == s.index || _state.value.probes[i] is ProbeState.Working) continue
                _state.update { it.copy(probes = it.probes + (i to ProbeState.Checking)) }
                val r = StreamProbe.check(http, a.candidate)
                if (!same(_state.value, s.channel, s.replay, s.vod)) return@launch
                _state.update { it.copy(probes = it.probes + (i to (r?.let(ProbeState::Working) ?: ProbeState.Failed))) }
            }
        }
    }

    private fun updateInfo() {
        val p = _player.value ?: return
        val a = _state.value.current ?: return
        val v: Format? = p.videoFormat
        val au: Format? = p.audioFormat
        _state.update {
            it.copy(
                info = StreamInfo(
                    height = v?.height?.takeIf { h -> h > 0 },
                    bitrate = (v?.bitrate?.takeIf { b -> b > 0 } ?: v?.averageBitrate?.takeIf { b -> b > 0 }),
                    format = if (forcedHls) StreamFormat.HLS else a.candidate.format,
                    audioChannels = au?.channelCount?.takeIf { c -> c > 0 },
                    audioLanguage = au?.language?.takeIf { l -> l != C.LANGUAGE_UNDETERMINED },
                ),
            )
        }
    }

    private fun applyVolume(mode: PlayMode) {
        _player.value?.volume = if (mode == PlayMode.PREVIEW) 0f else 1f
    }

    private fun cancelJobs() {
        startJob?.cancel(); timeoutJob?.cancel(); switchJob?.cancel(); probeJob?.cancel()
    }

    companion object {
        const val START_TIMEOUT_MS = 15_000L
        const val SWITCH_DELAY_MS = 5_000L
        private const val TAG = "PlayerController"
        private val PARSING_ERRORS = 3000..3999

        fun formatLabel(format: StreamFormat, url: String?): String = when (format) {
            StreamFormat.HLS -> "HLS (.m3u8)"
            StreamFormat.DASH -> "DASH (.mpd)"
            StreamFormat.MPEG_TS -> "MPEG-TS (.ts)"
            StreamFormat.PROGRESSIVE -> url?.let { "." + StreamFormat.urlExtension(it) } ?: "file"
            StreamFormat.UNKNOWN -> "unknown"
        }
    }
}
