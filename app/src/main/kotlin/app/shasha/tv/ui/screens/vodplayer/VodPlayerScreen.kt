package app.shasha.tv.ui.screens.vodplayer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.Text
import app.shasha.core.service.SubtitleFile
import app.shasha.tv.R
import app.shasha.tv.data.TitleRef
import app.shasha.tv.platform.MediaKey
import app.shasha.tv.platform.RemoteAction
import app.shasha.tv.playback.PlayStatus
import app.shasha.tv.playback.PlayerController
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.screens.player.OsdChip
import app.shasha.tv.ui.screens.player.PanelButton
import app.shasha.tv.ui.screens.player.RoundButton
import app.shasha.tv.ui.screens.player.SeekBar
import app.shasha.tv.ui.screens.player.audioChip
import app.shasha.tv.ui.screens.player.body
import app.shasha.tv.ui.screens.player.qualityChip
import app.shasha.tv.ui.screens.profiles.ClockText
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaMotion
import kotlinx.coroutines.delay
import java.util.Locale

private const val SEEK_MS = 10_000L

/** Position of a movie or episode, read from the player while the controls or subtitles show. */
internal data class VodPositionInfo(val positionMs: Long = 0, val durationMs: Long = 0, val playing: Boolean = true, val seekable: Boolean = false)

/** Movies and episodes full screen (05-01 controls for VOD), 05-03 Playback options, 06-02 Up next. */
@Composable
fun VodPlayerScreen(vm: VodPlayerViewModel, onBack: () -> Unit, onDetails: (TitleRef) -> Unit) {
    val playback by vm.playback.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val subs by vm.subs.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val exo by vm.player.player.collectAsStateWithLifecycle()
    val embeddedCues by vm.player.cues.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var osd by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf<TracksTab?>(null) }
    var lastInput by remember { mutableLongStateOf(0L) }
    var position by remember { mutableStateOf(VodPositionInfo()) }
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val right = if (ltr) 1 else -1
    val root = remember { FocusRequester() }
    val playButton = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is VodEvent.Message -> android.widget.Toast.makeText(context, e.text, android.widget.Toast.LENGTH_SHORT).show()
                VodEvent.Finished -> onBack()
            }
        }
    }
    LifecycleResumeEffect(Unit) {
        vm.resume()
        onPauseOrDispose { vm.saveProgress() }
    }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val failed = playback.status == PlayStatus.FAILED || playback.status == PlayStatus.NO_STREAMS || state.error
    val upNext = state.upNext
    val showOsd = osd && !failed && panel == null && upNext == null
    val hasSubs = subs.selected != null

    LaunchedEffect(showOsd, lastInput) {
        if (!showOsd) return@LaunchedEffect
        delay(ShashaMotion.OsdHideMs.toLong())
        osd = false
    }
    LaunchedEffect(showOsd, failed, panel, upNext != null) {
        delay(16)
        if (failed || panel != null || upNext != null) return@LaunchedEffect
        runCatching { if (showOsd) playButton.requestFocus() else root.requestFocus() }
    }
    // Position: twice a second with the controls, ten times a second for addon subtitles.
    val loading = playback.status == PlayStatus.LOADING || state.loading
    LaunchedEffect(exo, showOsd, hasSubs, subs.cues.isNotEmpty(), loading) {
        while (true) {
            // The shared player still holds the previous item until the new one is prepared.
            if (loading) position = VodPositionInfo()
            else exo?.let { p ->
                position = VodPositionInfo(
                    p.currentPosition.coerceAtLeast(0),
                    p.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0,
                    p.playWhenReady,
                    p.isCurrentMediaItemSeekable,
                )
            }
            delay(if (subs.cues.isNotEmpty()) 100 else if (showOsd) 500 else 2_000)
        }
    }

    fun touch() { lastInput = System.nanoTime() }
    fun seek(delta: Long) {
        val p = exo ?: return
        if (!p.isCurrentMediaItemSeekable) return
        val target = (p.currentPosition + delta).coerceIn(0, p.duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
        p.seekTo(target)
        position = position.copy(positionMs = target)
        osd = true
        touch()
    }
    fun togglePlay() {
        val p = exo ?: return
        if (p.isPlaying) p.pause() else p.play()
        position = position.copy(playing = !position.playing)
        touch()
    }

    val series = state.episode != null
    val options = listOfNotNull(
        RemoteOption(stringResource(R.string.player_tracks)) { panel = TracksTab.Subtitles },
        RemoteOption(stringResource(R.string.player_quality)) { panel = TracksTab.Quality },
        RemoteOption(stringResource(R.string.vod_next_episode)) { vm.playNext() }.takeIf { series },
        RemoteOption(stringResource(R.string.vod_restart)) { exo?.seekTo(0); touch() },
        RemoteOption(stringResource(if (series) R.string.vod_all_episodes else R.string.vod_details)) { onDetails(vm.titleRef) },
    )
    RemoteActions(options = options) { action ->
        touch()
        when (action) {
            is RemoteAction.Media -> {
                when (action.key) {
                    MediaKey.PlayPause -> togglePlay()
                    MediaKey.Play -> exo?.play()
                    MediaKey.Pause -> exo?.pause()
                    MediaKey.FastForward -> seek(SEEK_MS * 3)
                    MediaKey.Rewind -> seek(-SEEK_MS * 3)
                }
                true
            }
            RemoteAction.Info -> { osd = !osd; true }
            else -> false
        }
    }

    BackHandler {
        when {
            panel != null -> panel = null
            upNext != null -> vm.watchCredits()
            showOsd -> osd = false
            else -> onBack()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(if (upNext != null) ShashaColors.UpNextBg else ShashaColors.VideoBg)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                touch()
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                when {
                    failed || panel != null || upNext != null -> false
                    !showOsd -> when (e.key) {
                        Key.DirectionLeft -> { seek(-right * SEEK_MS); true }
                        Key.DirectionRight -> { seek(right * SEEK_MS); true }
                        Key.DirectionUp, Key.DirectionDown -> { osd = true; true }
                        else -> if (ok) { osd = true; true } else false
                    }
                    else -> false
                }
            },
    ) {
        Box(Modifier.fillMaxSize().focusRequester(root).focusable().semantics { contentDescription = vm.title })
        VodVideo(
            vm.player,
            if (upNext != null) Modifier.padding(start = 48.dp, top = 40.dp).size(500.dp, 281.dp).clip(RoundedCornerShape(9.dp)) else Modifier.fillMaxSize(),
            visible = playback.status == PlayStatus.PLAYING || playback.status == PlayStatus.LOADING,
        )
        // Subtitles: an addon file drawn by the app (sync both ways) or the stream's own track.
        val lines = if (subs.cues.isNotEmpty()) SubtitleFile.at(subs.cues, position.positionMs, subs.offsetMs).map { it.text } else if (hasSubs) embeddedCues else emptyList()
        if (lines.isNotEmpty() && upNext == null && !failed) {
            SubtitleLines(lines, settings?.subtitleSize ?: 1, settings?.subtitleStyle ?: 0, raised = showOsd, panelOpen = panel != null)
        }
        if (failed) {
            VodError(vm, playback, onBack = onBack)
        }
        if (showOsd) {
            VodTopBar(vm, playback, state, settings?.clock ?: app.shasha.tv.platform.ClockFormat.AUTO, onBack)
            VodBottomPanel(
                position, playButton, series,
                onSeek = ::seek, onTogglePlay = ::togglePlay,
                onTracks = { panel = TracksTab.Subtitles }, onQuality = { panel = TracksTab.Quality },
                onNext = { vm.playNext() }, onDetails = { onDetails(vm.titleRef) },
            )
        }
        if (!showOsd && !failed && (state.loading || playback.status == PlayStatus.LOADING) && upNext == null) {
            Text(
                stringResource(R.string.vod_starting), color = ShashaColors.TextRail, style = body(9.sp),
                modifier = Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 27.dp)
                    .background(ShashaColors.VideoChip, RoundedCornerShape(5.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (upNext != null) UpNextOverlay(vm, state, upNext, position, onAllEpisodes = { onDetails(vm.titleRef) }, onOpen = onDetails)
        panel?.let { tab -> TracksPanel(vm, tab, subs, settings, onTab = { panel = it }, onClose = { panel = null }) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VodVideo(controller: PlayerController, modifier: Modifier, visible: Boolean) {
    val player by controller.player.collectAsStateWithLifecycle()
    val p = player ?: return
    if (visible) ContentFrame(p, modifier, keepContentOnReset = true)
}

/** Subtitle lines in the chosen size and style (05-03): outline, box, yellow. */
@Composable
internal fun BoxScope.SubtitleLines(lines: List<String>, size: Int, style: Int, raised: Boolean, panelOpen: Boolean) {
    val fontSize = when (size) { 0 -> 17.sp; 2 -> 28.sp; else -> 22.sp }
    val color = if (style == 2) ShashaColors.SubtitleYellow else ShashaColors.TextPrimary
    val shadow = if (style == 1) null else androidx.compose.ui.graphics.Shadow(ShashaColors.VideoBg, blurRadius = 6f)
    Column(
        Modifier.align(Alignment.BottomCenter)
            .padding(bottom = if (raised) 160.dp else 55.dp, end = if (panelOpen) 320.dp else 0.dp)
            .fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            lines.joinToString("\n"),
            color = color,
            textAlign = TextAlign.Center,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = fontSize, shadow = shadow, lineHeight = fontSize * 1.25f),
            modifier = Modifier.widthIn(max = 760.dp)
                .then(if (style == 1) Modifier.background(ShashaColors.SubtitleBox, RoundedCornerShape(3.dp)) else Modifier)
                .padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun VodTopBar(vm: VodPlayerViewModel, playback: app.shasha.tv.playback.PlaybackState, state: VodUiState, clock: app.shasha.tv.platform.ClockFormat, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(70.dp).background(ShashaColors.OsdTop).padding(horizontal = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(stringResource(R.string.player_back), 28.dp, onBack) { Text("‹", color = it, style = TextStyle(fontFamily = BodyFamily, fontSize = 18.sp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val e = state.episode
            val kicker = listOfNotNull(
                if (e != null) stringResource(R.string.vod_episode_code, e.season, e.episode) else stringResource(R.string.vod_movie),
                playback.current?.sourceName,
            ).joinToString(" · ")
            Text(kicker, color = ShashaColors.TextFaint, maxLines = 1, style = body(9.sp))
            Text(
                if (e != null) "${vm.title} · ${e.title}" else vm.title,
                color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
            )
        }
        playback.info?.let { info ->
            qualityChip(info)?.let { OsdChip(it) }
            audioChip(info)?.let { OsdChip(it) }
        }
        ClockText(clock, Modifier.padding(start = 6.dp))
    }
}

/** h:mm:ss or m:ss. */
internal fun clockTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(Locale.ROOT, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(Locale.ROOT, s / 60, s % 60)
}

@Composable
private fun BoxScope.VodBottomPanel(
    position: VodPositionInfo,
    playButton: FocusRequester,
    series: Boolean,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onTracks: () -> Unit,
    onQuality: () -> Unit,
    onNext: () -> Unit,
    onDetails: () -> Unit,
) {
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(150.dp).background(ShashaColors.OsdBottom)
            .padding(start = 48.dp, end = 48.dp, top = 18.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        val played = if (position.durationMs > 0) position.positionMs / position.durationMs.toFloat() else 0f
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Text(clockTime(position.positionMs), color = ShashaColors.TextOnVideo, style = body(9.sp), modifier = Modifier.width(40.dp))
            SeekBar(1f, played.coerceIn(0f, 1f), Modifier.weight(1f))
            Text(
                if (position.durationMs > 0) "−" + clockTime(position.durationMs - position.positionMs) else "",
                color = ShashaColors.TextOnVideo, style = body(9.sp), modifier = Modifier.width(44.dp), textAlign = TextAlign.End,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            RoundButton(stringResource(R.string.player_rewind), 36.dp, { onSeek(-SEEK_MS) }, enabled = position.seekable) { Text("−10", color = it, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 8.5.sp)) }
            RoundButton(
                stringResource(if (position.playing) R.string.player_pause else R.string.player_play), 48.dp, onTogglePlay,
                modifier = Modifier.focusRequester(playButton), light = true,
            ) { Text(if (position.playing) "❚❚" else "▶", color = it, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)) }
            RoundButton(stringResource(R.string.player_forward), 36.dp, { onSeek(SEEK_MS) }, enabled = position.seekable) { Text("+10", color = it, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 8.5.sp)) }
            if (series) RoundButton(stringResource(R.string.vod_next_episode), 36.dp, onNext) { Text("⏭", color = it, style = body(13.sp)) }
            Spacer(Modifier.weight(1f))
            PanelButton(stringResource(R.string.player_tracks), onTracks)
            PanelButton(stringResource(R.string.player_quality), onQuality)
            PanelButton(stringResource(if (series) R.string.vod_all_episodes else R.string.vod_details), onDetails)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            for (h in listOf(R.string.player_hint_seek, R.string.player_hint_back, R.string.player_hint_hold)) {
                Text(stringResource(h), color = ShashaColors.TextOnVideo, maxLines = 1, style = body(8.sp))
            }
        }
    }
}

/** A movie or episode that won't play: what happened, the countdown to the next source, the others. */
@Composable
private fun VodError(vm: VodPlayerViewModel, playback: app.shasha.tv.playback.PlaybackState, onBack: () -> Unit) {
    val first = remember { FocusRequester() }
    val state by vm.state.collectAsStateWithLifecycle()
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(playback.switchAtMs) {
        while (playback.switchAtMs != null) { tick = System.currentTimeMillis(); delay(200) }
    }
    LaunchedEffect(playback.status, playback.index, state.error) { delay(16); runCatching { first.requestFocus() } }
    val noStreams = playback.status == PlayStatus.NO_STREAMS || (state.options.none { it.playable } && !state.loading)
    Box(Modifier.fillMaxSize().background(ShashaColors.PinBg), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(460.dp).background(ShashaColors.ErrorDialog, RoundedCornerShape(14.dp)).padding(horizontal = 24.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(
                    when {
                        state.error -> R.string.vod_err_load
                        noStreams -> R.string.vod_err_no_streams
                        else -> R.string.vod_err_title
                    },
                ),
                color = ShashaColors.TextRail, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
            )
            val bodyText = when {
                state.error -> stringResource(R.string.err_body_network)
                noStreams -> stringResource(R.string.vod_err_no_streams_body)
                else -> stringResource(app.shasha.tv.ui.screens.player.errBody(playback.failure?.cause, false))
            }
            Text(bodyText, color = ShashaColors.TextOnVideo, style = body(9.5.sp).copy(lineHeight = 14.sp))
            playback.switchAtMs?.let { at ->
                val left = ((at - tick).coerceAtLeast(0) + 999) / 1000
                Text(stringResource(R.string.vod_err_next_in, left.toInt()), color = ShashaColors.Accent, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val pad = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                val next = playback.index + 1
                if (!state.error && next < playback.attempts.size) {
                    ShashaButton(stringResource(R.string.vod_err_try_next), { vm.player.tryAttempt(next) }, Modifier.focusRequester(first), kind = ButtonKind.Primary, padding = pad, fontSize = 9f, radius = 6.dp)
                    ShashaButton(stringResource(R.string.err_retry), { vm.player.retry() }, padding = pad, fontSize = 9f, radius = 6.dp)
                } else if (!noStreams || state.error) {
                    ShashaButton(stringResource(R.string.err_retry), { if (state.error) vm.retry() else vm.player.retry() }, Modifier.focusRequester(first), kind = ButtonKind.Primary, padding = pad, fontSize = 9f, radius = 6.dp)
                }
                // No stream at all: there is no source to retry, so Back is the only (and first) choice.
                val onlyBack = noStreams && !state.error
                ShashaButton(
                    stringResource(R.string.player_back), onBack, if (onlyBack) Modifier.focusRequester(first) else Modifier,
                    kind = if (onlyBack) ButtonKind.Primary else ButtonKind.Secondary, padding = pad, fontSize = 9f, radius = 6.dp,
                )
            }
        }
    }
}
