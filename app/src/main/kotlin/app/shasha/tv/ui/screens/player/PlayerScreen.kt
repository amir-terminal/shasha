package app.shasha.tv.ui.screens.player

import app.shasha.tv.ui.screens.vodplayer.SubtitleLines
import app.shasha.tv.ui.screens.vodplayer.TracksPanel
import app.shasha.tv.ui.screens.vodplayer.TracksTab
import app.shasha.tv.ui.screens.player.match.CentrePanelWidth
import app.shasha.tv.ui.screens.player.match.MatchCentre
import app.shasha.tv.ui.screens.player.match.MatchStrip
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import app.shasha.tv.ui.theme.ShashaFocus
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.Text
import app.shasha.core.model.StreamFormat
import app.shasha.tv.R
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.OnNow
import app.shasha.tv.data.PlayAttempt
import app.shasha.tv.data.db.ProgrammeEntity
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.platform.MediaKey
import app.shasha.tv.platform.RemoteAction
import app.shasha.tv.playback.FailureCause
import app.shasha.tv.playback.PlayMode
import app.shasha.tv.playback.PlayStatus
import app.shasha.tv.playback.PlaybackState
import app.shasha.tv.playback.PlayerController
import app.shasha.tv.playback.ProbeState
import app.shasha.tv.playback.Replay
import app.shasha.tv.playback.StreamInfo
import app.shasha.tv.ui.components.Backdrop
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.PlaceholderArt
import app.shasha.tv.ui.components.LocalRemoteActions
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.screens.live.ChannelLogo
import app.shasha.tv.ui.screens.live.ProgressLine
import app.shasha.tv.ui.screens.live.ZapDigits
import app.shasha.tv.ui.screens.live.formatShort
import app.shasha.tv.ui.screens.live.groupName
import app.shasha.tv.ui.screens.live.rememberTimeFormat
import app.shasha.tv.ui.screens.profiles.ClockText
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaMotion
import kotlinx.coroutines.delay
import java.util.Locale

private const val SEEK_MS = 10_000L
/** Further behind live than this shows "−m:ss · GO LIVE" instead of LIVE. */
private const val BEHIND_LIVE_MS = 15_000L

/** Seek bar and live position, read from the player twice a second while the controls show. */
private data class LivePosition(
    val seekable: Boolean = false,
    val behindMs: Long = 0,
    val windowMs: Long = 0,
    val positionMs: Long = 0,
    val playing: Boolean = true,
)

/** 05-01 Player, 05-04 Quick zap strip, the mini channel list and 06-03 Stream error. */
@Composable
fun PlayerScreen(vm: PlayerViewModel, onBack: () -> Unit, onGuide: () -> Unit, onNotReady: () -> Unit, onMultiview: (String) -> Unit = { onNotReady() }) {
    val playback by vm.playback.collectAsStateWithLifecycle()
    val exo by vm.player.player.collectAsStateWithLifecycle()
    val game by vm.game.collectAsStateWithLifecycle()
    val list by vm.list.collectAsStateWithLifecycle()
    val onNow by vm.onNow.collectAsStateWithLifecycle()
    val upcoming by vm.upcoming.collectAsStateWithLifecycle()
    val favourites by vm.favourites.collectAsStateWithLifecycle()
    val strip by vm.strip.collectAsStateWithLifecycle()
    val clock by vm.clock.collectAsStateWithLifecycle()
    val digits by vm.zap.digits.collectAsStateWithLifecycle()
    val matches by vm.zap.matches.collectAsStateWithLifecycle()
    val matchView by vm.matchView.collectAsStateWithLifecycle()
    val matchTable by vm.table.collectAsStateWithLifecycle()
    val otherGames by vm.otherGames.collectAsStateWithLifecycle()
    val time = rememberTimeFormat(clock)
    val context = androidx.compose.ui.platform.LocalContext.current

    var osd by remember { mutableStateOf(true) }
    var listOpen by remember { mutableStateOf(false) }
    // 05-03 Playback options sheet, open on this tab.
    var tracks by remember { mutableStateOf<TracksTab?>(null) }
    val subs by vm.subs.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val cues by vm.player.cues.collectAsStateWithLifecycle()
    var lastInput by remember { mutableLongStateOf(0L) }
    var position by remember { mutableStateOf(LivePosition()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // ◀▶ move on screen: in right-to-left layouts the strip and the seek bar are mirrored.
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val right = if (ltr) 1 else -1
    val root = remember { FocusRequester() }
    val playButton = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            if (e is PlayerEvent.Message) android.widget.Toast.makeText(context, e.text, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    LifecycleResumeEffect(Unit) {
        vm.resume()
        onPauseOrDispose { vm.saveReplayProgress() }
    }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        vm.pageShown(true)
        onDispose { view.keepScreenOn = false; vm.pageShown(false) }
    }

    val replay = playback.replay
    val failed = playback.mode == PlayMode.FULL && (playback.status == PlayStatus.FAILED || playback.status == PlayStatus.NO_STREAMS)
    // The live match strip (10.7) or Match centre (05-05), only over a live game.
    val matchGame = game?.takeIf { replay == null && !failed }
    val matchOpen = matchView != MatchView.NONE && matchGame != null
    val tracksOpen = tracks != null
    val showOsd = osd && !failed && !strip.visible && !listOpen && !matchOpen && !tracksOpen

    // The options menu (Hold OK) sits above the player: keep the controls while it is open, and put
    // focus back on the player's own control when it closes.
    val menuOpen = LocalRemoteActions.current.menu != null
    // Controls hide after a few seconds without a key.
    LaunchedEffect(showOsd, lastInput, menuOpen) {
        if (!showOsd || menuOpen) return@LaunchedEffect
        delay(ShashaMotion.OsdHideMs.toLong())
        osd = false
    }
    // Focus: the play button while the controls show, the video itself otherwise.
    LaunchedEffect(showOsd, failed, listOpen, menuOpen, matchOpen, tracksOpen) {
        delay(16)
        if (failed || listOpen || menuOpen || matchOpen || tracksOpen) return@LaunchedEffect
        runCatching { if (showOsd) playButton.requestFocus() else root.requestFocus() }
    }
    LaunchedEffect(exo, showOsd) {
        while (true) {
            now = System.currentTimeMillis()
            exo?.let { position = it.livePosition(replay != null) }
            delay(if (showOsd) 500 else 5_000)
        }
    }

    fun touch() { lastInput = System.nanoTime() }
    fun seek(delta: Long) {
        val p = exo ?: return
        if (!p.isCurrentMediaItemSeekable) return
        p.seekTo((p.currentPosition + delta).coerceAtLeast(0))
        position = p.livePosition(replay != null)
        osd = true
        touch()
    }
    fun goLive() { exo?.seekToDefaultPosition(); touch() }
    fun togglePlay() {
        val p = exo ?: return
        if (p.isPlaying) p.pause() else p.play()
        position = p.livePosition(replay != null)
        touch()
    }
    fun zap(delta: Int) {
        // A replay doesn't zap: ▲▼ show the controls instead.
        if (replay != null) { osd = true; touch(); return }
        osd = false
        listOpen = false
        vm.zapBy(delta)
    }
    // ▼ opens the match strip while the player shows a game's score; otherwise it zaps.
    val canOpenMatch = matchGame != null && digits.isEmpty() && !listOpen && !strip.visible
    fun openMatch(v: MatchView) { osd = false; listOpen = false; if (strip.visible) vm.hideStrip(); vm.showMatch(v) }
    fun multiview() { playback.channel?.key?.let(onMultiview) ?: onNotReady() }
    fun closeMatch() { vm.showMatch(MatchView.NONE); runCatching { root.requestFocus() } }
    fun openTracks(tab: TracksTab) {
        osd = false; listOpen = false
        if (strip.visible) vm.hideStrip()
        if (matchView != MatchView.NONE) vm.showMatch(MatchView.NONE)
        tracks = tab
    }
    fun closeTracks() { tracks = null; runCatching { root.requestFocus() } }
    fun down() { if (canOpenMatch) openMatch(MatchView.STRIP) else zap(-1) }

    val favourite = playback.channel?.key in favourites
    val replayOptions = listOf(
        RemoteOption(stringResource(R.string.player_watch_live)) { vm.watchLive() },
        RemoteOption(stringResource(R.string.player_tracks)) { openTracks(TracksTab.Audio) },
        RemoteOption(stringResource(R.string.player_quality)) { openTracks(TracksTab.Quality) },
        RemoteOption(stringResource(R.string.player_more)) { onNotReady() },
    )
    val liveOptions = listOfNotNull(
        RemoteOption(stringResource(R.string.player_last_channel), colorKey = ColorKey.Yellow) { vm.lastChannel() },
        RemoteOption(stringResource(if (favourite) R.string.live_fav_remove else R.string.live_fav_add), colorKey = ColorKey.Blue) { vm.toggleFavourite() },
        RemoteOption(stringResource(R.string.player_channels)) { listOpen = true },
        RemoteOption(stringResource(R.string.player_go_live_option), enabled = position.behindMs > BEHIND_LIVE_MS) { goLive() },
        RemoteOption(stringResource(R.string.player_tracks)) { openTracks(TracksTab.Audio) },
        RemoteOption(stringResource(R.string.player_quality)) { openTracks(TracksTab.Quality) },
        RemoteOption(stringResource(R.string.player_more)) { onNotReady() },
        RemoteOption(stringResource(R.string.player_full_guide)) { onGuide() },
        RemoteOption(stringResource(R.string.player_multiview)) { multiview() },
        matchGame?.let { RemoteOption(stringResource(R.string.ms_open_strip)) { openMatch(MatchView.STRIP) } },
        matchGame?.let { RemoteOption(stringResource(R.string.ms_open_centre)) { openMatch(MatchView.CENTRE) } },
        game?.let { RemoteOption(stringResource(R.string.game_hide_score)) { vm.hideScore() } },
    )
    val stripOptions = listOf(
        RemoteOption(stringResource(R.string.ms_open_centre)) { vm.showMatch(MatchView.CENTRE) },
        RemoteOption(stringResource(R.string.ms_hint_multiview), colorKey = ColorKey.Blue) { multiview() },
        RemoteOption(stringResource(R.string.ms_audio_quality)) { openTracks(TracksTab.Audio) },
        RemoteOption(stringResource(R.string.ms_hint_close)) { closeMatch() },
    )
    val centreOptions = listOf(
        RemoteOption(stringResource(R.string.ms_open_strip)) { vm.showMatch(MatchView.STRIP) },
        RemoteOption(stringResource(R.string.ms_audio_quality)) { openTracks(TracksTab.Audio) },
        RemoteOption(stringResource(R.string.ms_hint_close)) { closeMatch() },
    )
    val options = when {
        replay != null -> replayOptions
        matchOpen && matchView == MatchView.STRIP -> stripOptions
        matchOpen -> centreOptions
        else -> liveOptions
    }
    RemoteActions(options = options) { action ->
        touch()
        when (action) {
            is RemoteAction.Channel -> { zap(action.delta); true }
            is RemoteAction.Digit -> { vm.zap.type(action.value); true }
            is RemoteAction.Media -> {
                when (action.key) {
                    MediaKey.PlayPause -> togglePlay()
                    MediaKey.Play -> exo?.play()
                    MediaKey.Pause -> exo?.pause()
                    MediaKey.FastForward -> seek(SEEK_MS)
                    MediaKey.Rewind -> seek(-SEEK_MS)
                }
                true
            }
            RemoteAction.Info -> { osd = !osd; true }
            RemoteAction.Guide -> { onGuide(); true }
            RemoteAction.Search -> { onNotReady(); true }
            else -> false
        }
    }

    val takeover by vm.takeover.collectAsStateWithLifecycle()

    // Back: match strip / centre → number entry → channel list → strip → controls → leave.
    BackHandler {
        when {
            tracksOpen -> closeTracks()
            matchOpen -> closeMatch()
            digits.isNotEmpty() -> vm.zap.cancel()
            listOpen -> listOpen = false
            strip.visible -> vm.hideStrip()
            showOsd -> osd = false
            else -> onBack()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(ShashaColors.VideoBg)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // The GOAL takeover and the match strip / centre have the keys while they show.
                if (takeover != null || matchOpen || tracksOpen) return@onPreviewKeyEvent false
                touch()
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                when {
                    digits.isNotEmpty() && ok -> { vm.zap.commit(); true }
                    failed || listOpen -> false
                    strip.visible -> when (e.key) {
                        Key.DirectionLeft -> { vm.browseStrip(-right); true }
                        Key.DirectionRight -> { vm.browseStrip(right); true }
                        Key.DirectionUp -> { zap(1); true }
                        Key.DirectionDown -> { zap(-1); true }
                        else -> if (ok) { vm.watchStrip(); true } else false
                    }
                    !showOsd -> when (e.key) {
                        Key.DirectionUp -> { zap(1); true }
                        Key.DirectionDown -> { down(); true }
                        Key.DirectionLeft -> { seek(-right * SEEK_MS); true }
                        Key.DirectionRight -> { seek(right * SEEK_MS); true }
                        else -> if (ok) { osd = true; true } else false
                    }
                    else -> when (e.key) {
                        Key.DirectionUp -> { zap(1); true }
                        Key.DirectionDown -> { down(); true }
                        else -> false
                    }
                }
            },
    ) {
        Box(Modifier.fillMaxSize().focusRequester(root).focusable().semantics { contentDescription = playback.channel?.name.orEmpty() })
        // Match centre: the video shrinks into the space beside the panel, 16:9 and centred. One node either
        // way, so the video surface is kept and only resized.
        val centre = matchOpen && matchView == MatchView.CENTRE
        Box(Modifier.fillMaxSize().padding(end = if (centre) CentrePanelWidth else 0.dp), contentAlignment = Alignment.Center) {
            Box(if (centre) Modifier.fillMaxWidth().aspectRatio(16f / 9f) else Modifier.fillMaxSize()) { Video(vm.player, playback) }
        }

        val channel = playback.channel
        if (failed && channel != null) {
            StreamError(vm.player, playback, channel, onNow[channel.key], onOtherChannels = onBack)
        }
        if (showOsd && channel != null) {
            TopBar(channel, playback, onNow[channel.key], clock, onBack)
            BottomPanel(
                position, onNow[channel.key], upcoming, now, time, playButton, replay,
                onZap = ::zap, onSeek = ::seek, onTogglePlay = ::togglePlay, onGoLive = ::goLive,
                onChannels = { listOpen = true }, onWatchLive = vm::watchLive, onNotReady = onNotReady, onMultiview = ::multiview,
                onTracks = { openTracks(TracksTab.Audio) }, onQuality = { openTracks(TracksTab.Quality) },
            )
        }
        if (listOpen) {
            MiniList(
                title = vm.listGroup?.let { groupName(it) }.orEmpty(),
                list = list, current = channel?.key, onNow = onNow,
                onLoad = vm::loadOnNow,
                onPick = { listOpen = false; vm.play(it) },
                onClose = { listOpen = false },
            )
        }
        if (strip.visible && list.isNotEmpty()) {
            QuickZapStrip(list, strip.index, onNow, upcoming.takeIf { list.getOrNull(strip.index)?.key == channel?.key }, now, time)
        }
        if (digits.isNotEmpty()) ZapDigits(digits, matches, Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 48.dp))
        // Top-start: the score of the game chosen on Home (below the top bar while it shows), then "Starting…".
        val bug = game?.takeIf { replay == null && !listOpen && !matchOpen }
        val starting = !showOsd && !failed && playback.status == PlayStatus.LOADING
        val mdBanner by vm.matchDayBanner.collectAsStateWithLifecycle()
        app.shasha.tv.ui.screens.matchday.MatchDayBannerView(mdBanner.takeIf { replay == null && !listOpen }, Modifier.align(Alignment.TopCenter).padding(top = if (showOsd) 78.dp else 27.dp))
        if (bug != null || starting) {
            Column(
                Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = if (showOsd) 78.dp else 27.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                bug?.let { ScoreBug(it, time(it.kickoffMs)) }
                if (starting) Text(
                    stringResource(R.string.live_starting), color = ShashaColors.TextRail, style = body(9.sp),
                    modifier = Modifier.background(ShashaColors.VideoChip, RoundedCornerShape(5.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        if (matchOpen && matchGame != null && channel != null) {
            val quality = playback.info?.let { qualityChip(it) }
            val line = listOfNotNull("${channel.number}", channel.name, quality).joinToString(" · ")
            if (matchView == MatchView.STRIP) {
                MatchStrip(
                    matchGame, otherGames.filter { it.id != matchGame.id }, matchTable, line, vm.canJump, time,
                    onTable = vm::loadTable, onJump = vm::jumpTo, onPlayPause = ::togglePlay, onClose = ::closeMatch,
                )
            } else {
                MatchCentre(matchGame, line, vm.canJump, onJump = vm::jumpTo, onClose = ::closeMatch)
            }
        }
        // The stream's own subtitles, in the chosen size and style.
        if (cues.isNotEmpty() && subs.selected != null && !failed) {
            SubtitleLines(cues, settings?.subtitleSize ?: 1, settings?.subtitleStyle ?: 0, raised = showOsd, panelOpen = tracksOpen)
        }
        tracks?.let { tab ->
            TracksPanel(vm, tab, subs, settings, onTab = { tracks = it }, onClose = ::closeTracks)
        }
        // GOAL takeover (10.6): over everything for 3 s; focus comes back to the player after it.
        takeover?.let { t ->
            GoalTakeover(
                t,
                onReplay = { vm.replayGoal(t); runCatching { root.requestFocus() } },
                onClose = { vm.closeTakeover(); osd = false; runCatching { root.requestFocus() } },
            )
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun ExoPlayer.livePosition(replay: Boolean = false): LivePosition {
    if (replay) {
        // A replay is a recording: position and length of the programme.
        val known = duration != C.TIME_UNSET && duration > 0
        return LivePosition(
            seekable = isCurrentMediaItemSeekable,
            windowMs = if (known) duration else 0,
            positionMs = currentPosition.coerceAtLeast(0),
            playing = playWhenReady,
        )
    }
    val dynamic = isCurrentMediaItemDynamic && isCurrentMediaItemSeekable && duration != C.TIME_UNSET
    val offset = currentLiveOffset.takeIf { it != C.TIME_UNSET } ?: 0L
    return LivePosition(
        seekable = dynamic,
        behindMs = if (dynamic) offset else 0,
        windowMs = if (dynamic) duration else 0,
        positionMs = if (dynamic) currentPosition else 0,
        playing = playWhenReady,
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun Video(controller: PlayerController, playback: PlaybackState) {
    val player by controller.player.collectAsStateWithLifecycle()
    val p = player ?: return
    if (playback.status == PlayStatus.PLAYING || playback.status == PlayStatus.LOADING) {
        ContentFrame(p, Modifier.fillMaxSize(), keepContentOnReset = true)
    }
}

// ---- 05-01 controls

@Composable
private fun TopBar(c: LiveChannel, playback: PlaybackState, now: OnNow?, clock: app.shasha.tv.platform.ClockFormat, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(70.dp).background(ShashaColors.OsdTop).padding(horizontal = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(stringResource(R.string.player_back), 28.dp, onBack) { Text("‹", color = it, style = TextStyle(fontFamily = BodyFamily, fontSize = 18.sp)) }
        ChannelLogo(c, 36.dp, 7.dp, 10.sp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val source = playback.current?.sourceName
            Text(listOfNotNull("${c.number}", c.name, source).joinToString(" · "), color = ShashaColors.TextFaint, maxLines = 1, style = body(9.sp))
            Text(playback.replay?.title ?: now?.title ?: c.name, color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.sp))
        }
        playback.info?.let { info ->
            qualityChip(info)?.let { OsdChip(it) }
            audioChip(info)?.let { OsdChip(it) }
        }
        ClockText(clock, Modifier.padding(start = 6.dp))
    }
}

@Composable
internal fun qualityChip(info: StreamInfo): String? {
    val parts = listOfNotNull(
        info.height?.let { "${it}p" },
        info.bitrate?.takeIf { it > 0 }?.let { stringResource(R.string.player_mbps, it / 1_000_000f) },
    )
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
internal fun audioChip(info: StreamInfo): String? {
    val channels = when (val n = info.audioChannels) {
        null -> null
        1 -> stringResource(R.string.player_mono)
        2 -> stringResource(R.string.player_stereo)
        else -> stringResource(R.string.player_surround, n - 1)
    }
    val parts = listOfNotNull(channels, info.audioLanguage?.takeIf { it.isNotBlank() && it != "und" }?.uppercase(Locale.ROOT))
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
internal fun OsdChip(text: String) {
    Text(text, color = ShashaColors.TextRail, style = body(8.sp), modifier = Modifier.background(ShashaColors.SurfaceControl, RoundedCornerShape(4.dp)).padding(horizontal = 7.dp, vertical = 4.dp))
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.BottomPanel(
    position: LivePosition,
    onNow: OnNow?,
    upcoming: List<ProgrammeEntity>,
    now: Long,
    time: (Long) -> String,
    playButton: FocusRequester,
    replay: Replay?,
    onZap: (Int) -> Unit,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onGoLive: () -> Unit,
    onChannels: () -> Unit,
    onWatchLive: () -> Unit,
    onNotReady: () -> Unit,
    onTracks: () -> Unit,
    onQuality: () -> Unit,
    onMultiview: () -> Unit,
) {
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(150.dp).background(ShashaColors.OsdBottom)
            .padding(start = 48.dp, end = 48.dp, top = 18.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        // Seek bar: the programme when the guide knows it, else the server's timeshift window.
        val playedAt = now - position.behindMs
        val (start, end, available, played) = when {
            replay != null -> {
                val len = position.windowMs.takeIf { it > 0 } ?: (replay.stopMs - replay.startMs).coerceAtLeast(1)
                SeekWindow(replay.startMs, replay.stopMs, 1f, position.positionMs / len.toFloat())
            }
            onNow != null -> {
                val len = (onNow.stopMs - onNow.startMs).coerceAtLeast(1).toFloat()
                SeekWindow(onNow.startMs, onNow.stopMs, (now - onNow.startMs) / len, (playedAt - onNow.startMs) / len)
            }
            position.seekable && position.windowMs > 0 -> SeekWindow(now - position.windowMs, now, 1f, position.positionMs / position.windowMs.toFloat())
            else -> SeekWindow(null, null, 1f, 1f)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Text(start?.let(time).orEmpty(), color = ShashaColors.TextOnVideo, style = body(9.sp), modifier = Modifier.width(30.dp))
            SeekBar(available.coerceIn(0f, 1f), played.coerceIn(0f, 1f), Modifier.weight(1f))
            Text(end?.let(time).orEmpty(), color = ShashaColors.TextOnVideo, style = body(9.sp), modifier = Modifier.width(30.dp))
            val behind = position.behindMs > BEHIND_LIVE_MS
            Text(
                when {
                    replay != null -> stringResource(R.string.player_replay)
                    behind -> stringResource(R.string.player_go_live, "−" + minutesSeconds(position.behindMs))
                    else -> stringResource(R.string.player_live)
                },
                color = if (replay != null) ShashaColors.Bg else ShashaColors.OnLive,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp),
                modifier = Modifier.background(if (replay != null) ShashaColors.Replay else ShashaColors.Live, RoundedCornerShape(3.dp)).padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (replay == null) RoundButton(stringResource(R.string.player_prev), 36.dp, { onZap(-1) }) { Text("⏮", color = it, style = body(13.sp)) }
            RoundButton(stringResource(R.string.player_rewind), 36.dp, { onSeek(-SEEK_MS) }, enabled = position.seekable) { Text("−10", color = it, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 8.5.sp)) }
            RoundButton(
                stringResource(if (position.playing) R.string.player_pause else R.string.player_play), 48.dp, onTogglePlay,
                modifier = Modifier.focusRequester(playButton), light = true,
            ) { Text(if (position.playing) "❚❚" else "▶", color = it, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)) }
            RoundButton(stringResource(R.string.player_forward), 36.dp, { onSeek(SEEK_MS) }, enabled = position.seekable && (replay != null || position.behindMs > BEHIND_LIVE_MS)) { Text("+10", color = it, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 8.5.sp)) }
            if (replay == null) RoundButton(stringResource(R.string.player_next_channel), 36.dp, { onZap(1) }) { Text("⏭", color = it, style = body(13.sp)) }
            Spacer(Modifier.weight(1f))
            if (replay != null) PanelButton(stringResource(R.string.player_watch_live), onWatchLive)
            if (replay == null && position.behindMs > BEHIND_LIVE_MS) PanelButton(stringResource(R.string.player_go_live_option), onGoLive)
            if (replay == null) PanelButton(stringResource(R.string.player_channels), onChannels)
            PanelButton(stringResource(R.string.player_tracks), onTracks)
            PanelButton(stringResource(R.string.player_quality), onQuality)
            PanelButton(stringResource(R.string.player_more), onNotReady)
            PanelButton(stringResource(R.string.player_multiview), onMultiview)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val next = upcoming.firstOrNull { it.startMs > now }.takeIf { replay == null }
            if (next != null) Text(stringResource(R.string.player_next_programme, next.title, time(next.startMs)), color = ShashaColors.TextOnVideo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.sp), modifier = Modifier.widthIn(max = 220.dp))
            for (h in listOfNotNull(R.string.player_hint_zap.takeIf { replay == null }, R.string.player_hint_seek, R.string.player_hint_back, R.string.player_hint_hold)) {
                Text(stringResource(h), color = ShashaColors.TextOnVideo, maxLines = 1, style = body(8.sp))
            }
        }
    }
}

private data class SeekWindow(val start: Long?, val end: Long?, val available: Float, val played: Float)

private fun minutesSeconds(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(Locale.ROOT, s / 60, s % 60)
}

@Composable
internal fun SeekBar(available: Float, played: Float, modifier: Modifier) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.height(12.dp), contentAlignment = Alignment.CenterStart) {
        val shape = RoundedCornerShape(2.5.dp)
        Box(Modifier.fillMaxWidth().height(5.dp).background(ShashaColors.Track, shape))
        Box(Modifier.fillMaxWidth(available).height(5.dp).background(ShashaColors.SeekAvailable, shape))
        Box(Modifier.fillMaxWidth(played).height(5.dp).background(ShashaColors.Accent, shape))
        Box(Modifier.offset(x = maxWidth * played - 6.dp).size(12.dp).background(ShashaColors.TextRail, CircleShape))
    }
}

@Composable
internal fun RoundButton(
    label: String,
    size: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    light: Boolean = false,
    content: @Composable (Color) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val fg = when {
        light -> ShashaColors.Bg
        enabled -> ShashaColors.TextRail
        else -> ShashaColors.TextFaint
    }
    Box(
        modifier
            .size(size)
            .focusRing(interaction, size / 2)
            .background(if (light) ShashaColors.TextRail else ShashaColors.SurfaceControl, CircleShape)
            .clickable(interaction, indication = null, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content(fg) }
}

@Composable
internal fun PanelButton(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        Modifier
            .height(30.dp)
            .focusRing(interaction, 7.dp)
            .background(if (focused) ShashaColors.SurfaceSelected else ShashaColors.SurfaceControl, RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = ShashaColors.TextRail, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
    }
}

// ---- channel list

@Composable
internal fun MiniList(
    title: String,
    list: List<LiveChannel>,
    current: String?,
    onNow: Map<String, OnNow>,
    onLoad: (List<LiveChannel>) -> Unit,
    onPick: (LiveChannel) -> Unit,
    onClose: () -> Unit,
) {
    val start = list.indexOfFirst { it.key == current }.coerceAtLeast(0)
    val state = rememberLazyListState((start - 2).coerceAtLeast(0))
    val currentFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        onLoad(list)
        delay(16)
        runCatching { currentFocus.requestFocus() }
    }
    Column(
        Modifier.fillMaxHeight().width(280.dp).background(ShashaColors.OsdBottom).padding(horizontal = 16.dp, vertical = 27.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp), modifier = Modifier.weight(1f))
            ShashaButton(stringResource(R.string.player_close), onClose, padding = PaddingValues(horizontal = 8.dp, vertical = 4.dp), fontSize = 8f, radius = 5.dp)
        }
        LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(2.dp)) {
            itemsIndexed(list, key = { _, c -> c.key }) { i, c ->
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(if (i == start) Modifier.focusRequester(currentFocus) else Modifier)
                        .focusRing(interaction, 7.dp)
                        .background(if (focused) ShashaColors.SurfaceSelected else Color.Transparent, RoundedCornerShape(7.dp))
                        .clickable(interaction, indication = null) { onPick(c) }
                        .semantics(mergeDescendants = true) {}
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(c.number.toString(), color = ShashaColors.TextFaint, maxLines = 1, softWrap = false, style = body(8.sp), modifier = Modifier.widthIn(min = 18.dp))
                    ChannelLogo(c, 24.dp, 5.dp, 7.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(c.name, color = if (c.key == current) ShashaColors.Accent else ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp))
                        onNow[c.key]?.let { Text(it.title, color = ShashaColors.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(7.5.sp)) }
                    }
                }
            }
        }
    }
}

// ---- 05-04 quick zap strip

@Composable
private fun androidx.compose.foundation.layout.BoxScope.QuickZapStrip(
    list: List<LiveChannel>,
    index: Int,
    onNow: Map<String, OnNow>,
    upcoming: List<ProgrammeEntity>?,
    now: Long,
    time: (Long) -> String,
) {
    val offsets = if (list.size >= 5) (-2..2).toList() else list.indices.map { it - index }
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 48.dp, end = 48.dp, bottom = 27.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            for (o in offsets) {
                val c = list[Math.floorMod(index + o, list.size)]
                val cur = o == 0
                val program = onNow[c.key]
                Row(
                    Modifier
                        .weight(if (cur) 2.4f else 1f)
                        .alpha(if (cur) 1f else if (kotlin.math.abs(o) == 1) .95f else .7f)
                        .background(if (cur) ShashaColors.ZapPanel else ShashaColors.ChannelPanel, RoundedCornerShape(9.dp))
                        .then(if (cur) Modifier.border(ShashaFocus.RingWidth, ShashaFocus.RingColor, RoundedCornerShape(9.dp)) else Modifier)
                        .padding(horizontal = 11.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChannelLogo(c, if (cur) 42.dp else 28.dp, 7.dp, 7.5.sp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${c.number} · ${c.name}", color = ShashaColors.TextOnVideo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(7.5.sp))
                        Text(program?.title ?: c.name, color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = if (cur) 13.sp else 9.sp))
                        if (cur && program != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(time(program.startMs), color = ShashaColors.TextOnVideo, style = body(7.5.sp))
                                ProgressLine(program.progress(now), 3.dp, Modifier.weight(1f))
                                Text(time(program.stopMs), color = ShashaColors.TextOnVideo, style = body(7.5.sp))
                            }
                            upcoming?.firstOrNull { it.startMs >= program.stopMs - 60_000 }?.let {
                                Text(stringResource(R.string.zap_next, it.title), color = ShashaColors.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(7.5.sp))
                            }
                        }
                    }
                }
            }
        }
        Text(stringResource(R.string.zap_hint), color = ShashaColors.TextRail, style = body(8.sp), modifier = Modifier.background(ShashaColors.ZapHint, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 4.dp))
    }
}

// ---- 06-03 stream error

@Composable
private fun StreamError(controller: PlayerController, playback: PlaybackState, channel: LiveChannel, onNow: OnNow?, onOtherChannels: () -> Unit) {
    val failure = playback.failure
    val noStreams = playback.status == PlayStatus.NO_STREAMS
    val others = playback.attempts.indices.filter { it != playback.index }.take(4)
    var selected by remember(playback.index, playback.attempts.size) { mutableIntStateOf(others.firstOrNull() ?: -1) }
    var tech by remember { mutableStateOf(false) }
    val firstRow = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(playback.switchAtMs) {
        while (playback.switchAtMs != null) { tick = System.currentTimeMillis(); delay(200) }
    }
    LaunchedEffect(playback.index, playback.status) {
        delay(16)
        runCatching { if (others.isNotEmpty()) firstRow.requestFocus() else playFocus.requestFocus() }
    }

    Box(Modifier.fillMaxSize().background(ShashaColors.PinBg), contentAlignment = Alignment.Center) {
        Backdrop(PlaceholderArt.backdropFor(channel.key), Modifier.alpha(.35f).blur(3.dp))
        Row(
            Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 27.dp).alpha(.6f),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelLogo(channel, 28.dp, 6.dp, 7.5.sp)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(listOfNotNull("${channel.number}", channel.name, playback.current?.sourceName).joinToString(" · "), color = ShashaColors.TextFaint, style = body(8.sp))
                Text(onNow?.title ?: channel.name, color = ShashaColors.TextRail, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp))
            }
        }
        Column(
            Modifier.width(490.dp)
                .background(ShashaColors.ErrorDialog, RoundedCornerShape(14.dp))
                .padding(horizontal = 24.dp, vertical = 22.dp)
                .semantics { liveRegion = LiveRegionMode.Assertive },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val cause = failure?.cause
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(36.dp).background(ShashaColors.ErrorIconBg, CircleShape), contentAlignment = Alignment.Center) {
                    Text("!", color = ShashaColors.Warning, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(if (noStreams) R.string.err_title_no_streams else errTitle(cause, playback.replay != null)), color = ShashaColors.TextRail, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp))
                    Text(stringResource(if (noStreams) R.string.err_body_no_streams else errBody(cause, playback.replay != null)), color = ShashaColors.TextOnVideo, style = body(9.5.sp).copy(lineHeight = 14.sp))
                }
            }
            val switchAt = playback.switchAtMs
            if (switchAt != null) {
                val left = (switchAt - tick).coerceAtLeast(0)
                Column(Modifier.fillMaxWidth().background(ShashaColors.ErrorAutoBg, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.err_trying), color = ShashaColors.TextRail, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp), modifier = Modifier.weight(1f))
                        Text(stringResource(R.string.err_in, ((left + 999) / 1000).toInt()), color = ShashaColors.Accent, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp))
                    }
                    ProgressLine(1f - left / PlayerController.SWITCH_DELAY_MS.toFloat(), 3.dp, Modifier.fillMaxWidth(), track = ShashaColors.SurfaceControl)
                }
            }
            if (!noStreams) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.err_others), color = ShashaColors.TextFaint, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.7.sp))
                    if (others.isEmpty()) Text(stringResource(R.string.err_no_others), color = ShashaColors.TextOnVideo, style = body(9.sp))
                    others.forEachIndexed { n, i ->
                        AlternativeRow(
                            playback.attempts[i], playback.current, channel, playback.probes[i] ?: ProbeState.Untested, i == selected,
                            Modifier.then(if (n == 0) Modifier.focusRequester(firstRow) else Modifier),
                            onFocus = { selected = i },
                            onClick = { controller.tryAttempt(i) },
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val pad = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                if (selected >= 0) ShashaButton(stringResource(R.string.err_play_selected), { controller.tryAttempt(selected) }, Modifier.focusRequester(playFocus), kind = ButtonKind.Primary, padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), fontSize = 9f, radius = 6.dp)
                if (switchAt != null) ShashaButton(stringResource(R.string.err_stop_auto), { controller.setAutoSwitch(false) }, padding = pad, fontSize = 9f, radius = 6.dp)
                else ShashaButton(stringResource(R.string.err_retry), { controller.retry() }, if (selected < 0) Modifier.focusRequester(playFocus) else Modifier, padding = pad, fontSize = 9f, radius = 6.dp)
                ShashaButton(stringResource(R.string.err_other_channels), onOtherChannels, padding = pad, fontSize = 9f, radius = 6.dp)
                Spacer(Modifier.weight(1f))
                if (failure != null) ShashaButton(stringResource(if (tech) R.string.err_tech_hide else R.string.err_tech), { tech = !tech }, kind = ButtonKind.Ghost, padding = PaddingValues(horizontal = 4.dp, vertical = 8.dp), fontSize = 8.5f, radius = 6.dp)
            }
            if (tech && failure != null) {
                val lines = failure.details
                // Technical lines (hosts, formats, codes) read left to right in every language.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(Modifier.fillMaxWidth().background(ShashaColors.Bg, RoundedCornerShape(7.dp)).padding(horizontal = 11.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    lines.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            pair.forEach { Text(it, color = ShashaColors.TextOnVideo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 7.5.sp), modifier = Modifier.weight(1f)) }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun AlternativeRow(
    a: PlayAttempt,
    current: PlayAttempt?,
    channel: LiveChannel,
    probe: ProbeState,
    selected: Boolean,
    modifier: Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocus() }
    val c = a.candidate
    val sameSource = current != null && current.candidate.sourceId == c.sourceId
    val otherFormat = sameSource && current?.candidate?.format != c.format
    val formatName = if (c.format == StreamFormat.MPEG_TS) "MPEG-TS" else formatShort(c.format) ?: PlayerController.formatLabel(c.format, c.url)
    val title = if (otherFormat) stringResource(R.string.err_format_row, a.sourceName, formatName)
    else stringResource(R.string.err_source_row, a.sourceName, c.label.ifBlank { channel.name })
    val (status, statusColor) = when (probe) {
        ProbeState.Untested -> stringResource(R.string.err_untested) to ShashaColors.TextFaint
        ProbeState.Checking -> stringResource(R.string.err_checking) to ShashaColors.TextFaint
        is ProbeState.Working -> stringResource(R.string.err_working) to ShashaColors.Success
        ProbeState.Failed -> stringResource(R.string.err_not_responding) to ShashaColors.Warning
    }
    val info = when {
        probe is ProbeState.Working -> stringResource(R.string.err_checked, "%.1f".format(Locale.ROOT, probe.ms / 1000f))
        otherFormat -> stringResource(R.string.err_other_format, if (c.format == StreamFormat.MPEG_TS) ".ts" else ".m3u8")
        sameSource -> stringResource(R.string.err_same_provider)
        else -> formatShort(c.format).orEmpty()
    }
    Row(
        modifier
            .fillMaxWidth()
            .focusRing(interaction, 7.dp)
            .background(if (selected || focused) ShashaColors.PinKeyFocused else ShashaColors.Row, RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            c.quality.label.ifEmpty { "—" }, color = ShashaColors.TextRail, textAlign = TextAlign.Center,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp),
            modifier = Modifier.width(36.dp).background(ShashaColors.KeyCap, RoundedCornerShape(3.5.dp)).padding(vertical = 2.5.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Text(title, color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
            if (info.isNotEmpty()) Text(info, color = ShashaColors.TextFaint, maxLines = 1, style = body(7.sp))
        }
        Text(status, color = statusColor, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.sp))
    }
}

/** A replay whose recording is missing gets its own copy (the channel itself may be fine). */
internal fun errTitle(cause: FailureCause?, replay: Boolean): Int = when (cause) {
    FailureCause.NOT_FOUND if replay -> R.string.err_title_replay_not_found
    FailureCause.TIMEOUT -> R.string.err_title_timeout
    FailureCause.NOT_ALLOWED -> R.string.err_title_not_allowed
    FailureCause.NOT_FOUND -> R.string.err_title_not_found
    FailureCause.SERVER -> R.string.err_title_server
    FailureCause.NETWORK -> R.string.err_title_network
    FailureCause.FORMAT -> R.string.err_title_format
    FailureCause.DECODER -> R.string.err_title_decoder
    FailureCause.UNKNOWN, null -> R.string.err_title_unknown
}

internal fun errBody(cause: FailureCause?, replay: Boolean): Int = when (cause) {
    FailureCause.NOT_FOUND if replay -> R.string.err_body_replay_not_found
    FailureCause.TIMEOUT -> R.string.err_body_timeout
    FailureCause.NOT_ALLOWED -> R.string.err_body_not_allowed
    FailureCause.NOT_FOUND -> R.string.err_body_not_found
    FailureCause.SERVER -> R.string.err_body_server
    FailureCause.NETWORK -> R.string.err_body_network
    FailureCause.FORMAT -> R.string.err_body_format
    FailureCause.DECODER -> R.string.err_body_decoder
    FailureCause.UNKNOWN, null -> R.string.err_body_unknown
}

internal fun body(size: TextUnit) = TextStyle(fontFamily = BodyFamily, fontSize = size)
