package app.shasha.tv.ui.screens.guide

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.Text
import app.shasha.core.service.CatchupRules
import app.shasha.core.service.GuideGrid
import app.shasha.tv.R
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.ProgrammeKey
import app.shasha.tv.data.db.ProgrammeEntity
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.platform.RemoteAction
import app.shasha.tv.playback.PlayStatus
import app.shasha.tv.playback.PlaybackState
import app.shasha.tv.playback.PlayerController
import app.shasha.tv.ui.components.Backdrop
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.MenuShell
import app.shasha.tv.ui.components.PlaceholderArt
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.screens.live.ChannelLogo
import app.shasha.tv.ui.screens.live.groupName
import app.shasha.tv.ui.screens.live.rememberTimeFormat
import app.shasha.tv.ui.screens.live.timeRange
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaFocus
import app.shasha.tv.ui.theme.Tokens
import kotlinx.coroutines.delay

/** Design: 30 minutes = 272 px, rows 78 px, channel column 280 px. */
private val SLOT_WIDTH = 136.dp
private val ROW_HEIGHT = 39.dp
private val CHANNEL_COLUMN = 140.dp
private val HEADER_HEIGHT = 22.dp

/**
 * 04-02 TV guide: the focused channel's muted preview and the focused programme's details on top, the
 * grid below. The grid is one focusable item; [GuideViewModel] keeps the focused row and time.
 */
@Composable
fun GuideScreen(
    vm: GuideViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onOpenLive: (String) -> Unit,
    onOpenReplay: (String, Long) -> Unit,
    onOpenCatchup: (String) -> Unit,
    onSources: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val clock by vm.clock.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val time = rememberTimeFormat(clock)
    val context = LocalContext.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val right = if (ltr) 1 else -1
    val grid = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is GuideEvent.Message -> android.widget.Toast.makeText(context, e.text, android.widget.Toast.LENGTH_SHORT).show()
                is GuideEvent.OpenLive -> onOpenLive(e.key)
                is GuideEvent.OpenReplay -> onOpenReplay(e.key, e.startMs)
                is GuideEvent.OpenCatchup -> onOpenCatchup(e.key)
            }
        }
    }
    LifecycleResumeEffect(Unit) {
        vm.resume()
        onPauseOrDispose { }
    }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val hasGrid = state.channels.isNotEmpty()
    LaunchedEffect(hasGrid) {
        if (!hasGrid) return@LaunchedEffect
        delay(16)
        runCatching { grid.requestFocus() }
    }

    val selection = vm.selection(state)
    val selected = selection?.block?.item
    val reminderOn = selected != null && ProgrammeKey(selection.channel.key, selected.startMs) in reminders
    val future = selected != null && selected.startMs > now
    val replayable = selected != null && selected.stopMs <= now &&
        CatchupRules.canReplay(selected.startMs, now, selection.channel.catchupDays, selected.hasArchive)

    val labels = GuideLabels(
        watch = stringResource(if (replayable) R.string.guide_play_from_start else R.string.guide_watch),
        remind = stringResource(if (reminderOn) R.string.guide_reminder_on else R.string.guide_remind_me),
        now = stringResource(R.string.guide_hint_now),
        nextDay = stringResource(R.string.guide_next_day),
        prevDay = stringResource(R.string.guide_prev_day),
        nextGroup = stringResource(R.string.guide_next_group),
        prevGroup = stringResource(R.string.guide_prev_group),
        catchup = stringResource(R.string.live_catchup),
    )
    val gridOptions = listOf(
        RemoteOption(labels.watch) { vm.activate() },
        RemoteOption(labels.remind, colorKey = ColorKey.Blue, enabled = future) { vm.toggleReminder() },
        RemoteOption(labels.now, colorKey = ColorKey.Yellow) { vm.jumpToNow() },
        RemoteOption(labels.nextDay) { vm.day(1) },
        RemoteOption(labels.prevDay) { vm.day(-1) },
        RemoteOption(labels.nextGroup, enabled = state.groups.size > 1) { vm.changeGroup(1) },
        RemoteOption(labels.prevGroup, enabled = state.groups.size > 1) { vm.changeGroup(-1) },
        RemoteOption(labels.catchup, enabled = (selection?.channel?.catchupDays ?: 0) > 0) { vm.openCatchup() },
    )
    RemoteActions(
        options = listOf(
            RemoteOption(labels.remind, colorKey = ColorKey.Blue) { vm.toggleReminder() },
            RemoteOption(labels.now, colorKey = ColorKey.Yellow) { vm.jumpToNow() },
        ),
        onAction = { action ->
            when (action) {
                is RemoteAction.Channel -> { vm.day(action.delta); true }
                is RemoteAction.Tab -> { vm.changeGroup(action.delta); true }
                RemoteAction.Guide -> true
                else -> false
            }
        },
    )

    MenuShell(
        active = RailDest.Guide,
        backdrop = PlaceholderArt.backdropFor("guide"),
        hints = listOf(
            Hint(HintKey.Ok, stringResource(R.string.guide_hint_watch)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Colour(ColorKey.Blue), stringResource(R.string.guide_hint_remind)),
            Hint(HintKey.Colour(ColorKey.Yellow), stringResource(R.string.guide_hint_now)),
            Hint(HintKey.Pill("CH ±"), stringResource(R.string.guide_hint_day)),
            Hint(HintKey.Pill("◀ ▶"), stringResource(R.string.guide_hint_group)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        background = {
            Box(Modifier.fillMaxSize().background(ShashaColors.Bg))
            Backdrop(PlaceholderArt.backdropFor("guide"))
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(ShashaColors.GuideScrimStart, ShashaColors.GuideScrimEnd))))
        },
        contentStart = Tokens.Space.RailCollapsed + 28.dp,
    ) {
        Column(Modifier.fillMaxSize().padding(top = 27.dp, end = 48.dp)) {
            when {
                state.loading -> Message(stringResource(R.string.live_loading))
                state.error -> Message(stringResource(R.string.live_error), stringResource(R.string.live_retry), { vm.retry() })
                state.sourceCount == 0 -> Message(stringResource(R.string.live_empty_body), stringResource(R.string.live_add_source), onSources, stringResource(R.string.live_empty_title))
                !hasGrid -> Message(stringResource(R.string.live_group_empty))
                else -> {
                    TopSection(
                        vm.player, playback, selection, now, time,
                        watch = labels.watch, remind = labels.remind, showRemind = future,
                        showCatchup = !future && (selection?.channel?.catchupDays ?: 0) > 0,
                        onWatch = { vm.activate() }, onRemind = { vm.toggleReminder() }, onCatchup = { vm.openCatchup() },
                    )
                    Spacer(Modifier.height(12.dp))
                    Grid(
                        vm, state, selection, reminders, now, time, right, grid,
                        Modifier.remoteOptions(gridOptions),
                    )
                }
            }
        }
    }
}

private data class GuideLabels(
    val watch: String, val remind: String, val now: String, val nextDay: String, val prevDay: String,
    val nextGroup: String, val prevGroup: String, val catchup: String,
)

// ---- top: preview and details

@Composable
private fun TopSection(
    controller: PlayerController,
    playback: PlaybackState,
    selection: GuideSelection?,
    now: Long,
    time: (Long) -> String,
    watch: String,
    remind: String,
    showRemind: Boolean,
    showCatchup: Boolean,
    onWatch: () -> Unit,
    onRemind: () -> Unit,
    onCatchup: () -> Unit,
) {
    val c = selection?.channel
    val p = selection?.block?.item
    Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Preview(controller, playback, c)
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)) {
            if (c != null) {
                val range = p?.let { timeRange(time(it.startMs), time(it.stopMs)) }
                Text(listOfNotNull(c.number.toString(), c.name, range).joinToString(" · "), color = ShashaColors.TextFaint, maxLines = 1, style = body(8.5.sp))
                Text(
                    p?.title ?: stringResource(R.string.guide_no_info), color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
                )
                val desc = listOfNotNull(p?.subTitle?.takeIf { it.isNotBlank() }, p?.description?.takeIf { it.isNotBlank() }).joinToString(" · ")
                if (desc.isNotEmpty()) {
                    Text(desc, color = ShashaColors.TextOnVideo, maxLines = 2, overflow = TextOverflow.Ellipsis, style = body(9.sp), modifier = Modifier.widthIn(max = 410.dp))
                }
                Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    p?.categories?.split('|')?.filter { it.isNotBlank() }?.take(2)?.forEach { Chip(it) }
                    p?.let { episodeLabel(it) }?.let { Chip(it) }
                    playback.info?.height?.takeIf { playback.channel?.key == c.key && it >= 720 }?.let { Chip(if (it >= 2160) "4K" else "HD") }
                    if (c.catchupDays > 0) Chip(pluralStringResource(R.plurals.guide_catchup_days, c.catchupDays, c.catchupDays))
                }
            }
        }
        // Both buttons as wide as the wider label (Arabic "Catch-up" is longer than 76 dp).
        Column(Modifier.fillMaxHeight().width(IntrinsicSize.Max), verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
            val pad = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
            ShashaButton(watch, onWatch, Modifier.widthIn(min = 76.dp).fillMaxWidth(), kind = ButtonKind.Primary, padding = pad, fontSize = 9f, radius = 6.dp)
            if (showRemind) ShashaButton(remind, onRemind, Modifier.widthIn(min = 76.dp).fillMaxWidth(), padding = pad, fontSize = 9f, radius = 6.dp)
            else if (showCatchup) ShashaButton(stringResource(R.string.live_catchup), onCatchup, Modifier.widthIn(min = 76.dp).fillMaxWidth(), padding = pad, fontSize = 9f, radius = 6.dp)
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun Preview(controller: PlayerController, playback: PlaybackState, channel: LiveChannel?) {
    val player by controller.player.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(9.dp)
    Box(Modifier.width(213.5.dp).fillMaxHeight().clip(shape).background(ShashaColors.SurfaceControl)) {
        Image(
            painterResource(PlaceholderArt.backdropFor(channel?.key ?: "guide")), null,
            Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
        )
        val p = player
        if (p != null && channel != null && playback.channel?.key == channel.key && playback.replay == null && playback.status == PlayStatus.PLAYING) {
            ContentFrame(p, Modifier.fillMaxSize().background(ShashaColors.VideoBg), contentScale = ContentScale.Crop)
        }
        Text(
            stringResource(R.string.player_live), color = ShashaColors.OnLive,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp),
            modifier = Modifier.padding(7.dp).background(ShashaColors.Live, RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun Chip(text: String) {
    Text(
        text, color = ShashaColors.TextRail, maxLines = 1, style = body(7.5.sp),
        modifier = Modifier.background(ShashaColors.GuideChip, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 3.dp),
    )
}

@Composable
private fun episodeLabel(p: ProgrammeEntity): String? {
    val s = p.season
    val e = p.episode
    return when {
        s != null && e != null -> stringResource(R.string.guide_season_episode, s, e)
        e != null -> stringResource(R.string.guide_episode, e)
        else -> null
    }
}

// ---- grid

@Composable
private fun Grid(
    vm: GuideViewModel,
    state: GuideUiState,
    selection: GuideSelection?,
    reminders: Set<ProgrammeKey>,
    now: Long,
    time: (Long) -> String,
    right: Int,
    focus: FocusRequester,
    modifier: Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val gridFocused by interaction.collectIsFocusedAsState()
    val header = remember { MutableInteractionSource() }
    val headerFocused by header.collectIsFocusedAsState()
    val f = state.focus

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val timeline = maxWidth - CHANNEL_COLUMN
        val visibleMs = (timeline.value / SLOT_WIDTH.value * GuideGrid.SLOT_MS).toLong()
        LaunchedEffect(visibleMs) { vm.setVisibleMs(visibleMs) }
        val viewStart = f.viewStartMs
        val viewEnd = viewStart + visibleMs
        fun x(t: Long): Dp = SLOT_WIDTH * ((t - viewStart).toFloat() / GuideGrid.SLOT_MS)

        Column(Modifier.fillMaxWidth()) {
            // Header: the day (◀▶ change group when focused) and the half-hour slots.
            Row(Modifier.fillMaxWidth().height(HEADER_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
                val group = state.group?.let { groupName(it) }.orEmpty()
                Box(
                    Modifier.width(CHANNEL_COLUMN).fillMaxHeight()
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.DirectionLeft -> vm.changeGroup(-right, wrap = false)
                                Key.DirectionRight -> { vm.changeGroup(right, wrap = false); true }
                                Key.DirectionDown -> { runCatching { focus.requestFocus() }; true }
                                else -> false
                            }
                        }
                        .clickable(header, indication = null) { runCatching { focus.requestFocus() } }
                        .semantics { contentDescription = group },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (headerFocused) {
                        Text(
                            "\u2066◀  \u2068$group\u2069  ▶\u2069", color = ShashaColors.Bg, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp),
                            modifier = Modifier.padding(end = 8.dp).background(ShashaColors.TextRail, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    } else {
                        Column {
                            Text(dayLabel(f.anchorMs, now), color = ShashaColors.TextRail, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(0.dp))) {
                    for (slot in GuideGrid.slots(viewStart, viewEnd)) {
                        Text(time(slot), color = ShashaColors.TextFaint, style = body(8.5.sp), modifier = Modifier.align(Alignment.CenterStart).offset(x = x(slot)))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(ShashaColors.GuideHeaderLine))

            // Rows
            Box(
                modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionLeft -> vm.horizontal(-right)
                            Key.DirectionRight -> { vm.horizontal(right); true }
                            Key.DirectionUp -> vm.vertical(-1)
                            Key.DirectionDown -> { vm.vertical(1); true }
                            Key.PageUp -> { vm.page(-1); true }
                            Key.PageDown -> { vm.page(1); true }
                            else -> false
                        }
                    }
                    .clickable(interaction, indication = null) { vm.activate() }
                    .focusable(interactionSource = interaction)
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = selection?.let { s ->
                            listOfNotNull(s.channel.name, s.block.item?.title, timeRange(time(s.block.startMs), time(s.block.stopMs))).joinToString(", ")
                        }.orEmpty()
                    },
            ) {
                Column {
                    val last = minOf(state.firstRow + GuideViewModel.ROWS, state.channels.size)
                    for (r in state.firstRow until last) {
                        val c = state.channels[r]
                        val blocks = vm.rowBlocks(c, state.programmes, viewStart, viewEnd)
                        GuideRow(
                            c, blocks, focusedRow = r == f.row, anchor = f.anchorMs, gridFocused = gridFocused,
                            reminders = reminders, now = now, time = time, x = ::x,
                        )
                    }
                }
                // Now line.
                if (now in viewStart until viewEnd) {
                    Box(
                        Modifier.offset(x = CHANNEL_COLUMN + x(now) - 0.75.dp).width(1.5.dp)
                            .height(ROW_HEIGHT * (minOf(GuideViewModel.ROWS, state.channels.size - state.firstRow)))
                            .background(ShashaColors.NowLine, RoundedCornerShape(1.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun GuideRow(
    c: LiveChannel,
    blocks: List<GuideGrid.Block<ProgrammeEntity>>,
    focusedRow: Boolean,
    anchor: Long,
    gridFocused: Boolean,
    reminders: Set<ProgrammeKey>,
    now: Long,
    time: (Long) -> String,
    x: (Long) -> Dp,
) {
    Column {
        Row(Modifier.fillMaxWidth().height(ROW_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.width(CHANNEL_COLUMN).padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(c.number.toString(), color = ShashaColors.TextFaint, maxLines = 1, softWrap = false, style = body(8.sp), modifier = Modifier.widthIn(min = 18.dp))
                ChannelLogo(c, 24.dp, 5.dp, 7.sp)
                Text(c.name, color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
            }
            Box(Modifier.weight(1f).fillMaxHeight().padding(vertical = 3.dp).clip(RoundedCornerShape(0.dp))) {
                for (b in blocks) {
                    val selected = focusedRow && b.contains(anchor)
                    val p = b.item
                    val live = p != null && p.startMs <= now && now < p.stopMs
                    val bg = when {
                        selected -> ShashaColors.GuideFocusBlock
                        live -> ShashaColors.GuideLiveBlock
                        else -> ShashaColors.GuideBlock
                    }
                    val width = x(b.stopMs) - x(b.startMs) - 2.dp
                    if (width <= 0.dp) continue
                    val shape = RoundedCornerShape(5.dp)
                    Box(
                        Modifier.offset(x = x(b.startMs)).width(width).fillMaxHeight()
                            .background(bg, shape)
                            .then(if (selected && gridFocused) Modifier.border(ShashaFocus.RingWidth, ShashaFocus.RingColor, shape) else Modifier)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (width > 24.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (p != null && ProgrammeKey(c.key, p.startMs) in reminders) {
                                        Box(Modifier.size(5.dp).background(ShashaColors.Warning, RoundedCornerShape(2.5.dp)))
                                    }
                                    Text(
                                        p?.title ?: stringResource(R.string.guide_no_info), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        color = if (p == null) ShashaColors.TextFaint else ShashaColors.TextRail,
                                        style = TextStyle(fontFamily = BodyFamily, fontWeight = if (p == null) FontWeight.Normal else FontWeight.SemiBold, fontSize = 8.5.sp),
                                    )
                                }
                                if (p != null) Text(timeRange(time(p.startMs), time(p.stopMs)), color = ShashaColors.TextFaint, maxLines = 1, style = body(7.sp))
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(ShashaColors.GuideRowLine))
    }
}

/** "Today, Wed 25 Nov" for the day of [t]. */
@Composable
private fun dayLabel(t: Long, now: Long): String {
    val locale = androidx.compose.ui.text.intl.Locale.current.platformLocale
    val zone = java.time.ZoneId.systemDefault()
    val day = java.time.Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
    val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEdMMM")
    val date = java.time.format.DateTimeFormatter.ofPattern(pattern, locale).format(day)
    val rel = when (java.time.temporal.ChronoUnit.DAYS.between(today, day)) {
        0L -> R.string.guide_today
        1L -> R.string.guide_tomorrow
        -1L -> R.string.guide_yesterday
        else -> null
    }
    return rel?.let { stringResource(R.string.guide_day, stringResource(it), date) } ?: date
}

/** Loading, empty and error states: one sentence and at most one action. */
@Composable
private fun Message(text: String, action: String? = null, onAction: () -> Unit = {}, title: String? = null) {
    val focus = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth().padding(top = 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        title?.let { Text(it, color = ShashaColors.TextRail, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)) }
        Text(text, color = ShashaColors.TextOnVideo, style = body(9.sp))
        if (action != null) {
            ShashaButton(action, onAction, Modifier.focusRequester(focus), kind = ButtonKind.Primary, fontSize = 9f, radius = 6.dp)
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        }
    }
}

private fun body(size: TextUnit) = TextStyle(fontFamily = BodyFamily, fontSize = size)
