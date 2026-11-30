package app.shasha.tv.ui.screens.catchup

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.service.ReplayState
import app.shasha.tv.R
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.ProgrammeKey
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.platform.RemoteAction
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.MenuShell
import app.shasha.tv.ui.components.PlaceholderArt
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.screens.live.ChannelLogo
import app.shasha.tv.ui.screens.live.rememberTimeFormat
import app.shasha.tv.ui.screens.live.timeRange
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.Tokens
import kotlinx.coroutines.delay

/** 04-03 Catch-up. Hint glyphs follow the screenshot; L1/R1 and the day strip change the day. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CatchupScreen(
    vm: CatchupViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onOpenLive: (String) -> Unit,
    onOpenReplay: (String, Long) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val rows by vm.rows.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val clock by vm.clock.collectAsStateWithLifecycle()
    val time = rememberTimeFormat(clock)
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is CatchupEvent.Message -> android.widget.Toast.makeText(context, e.text, android.widget.Toast.LENGTH_SHORT).show()
                is CatchupEvent.OpenLive -> onOpenLive(e.key)
                is CatchupEvent.OpenReplay -> onOpenReplay(e.key, e.startMs)
            }
        }
    }

    val rowFocus = remember { mutableStateMapOf<Long, FocusRequester>() }
    val channelFocus = remember { mutableStateMapOf<String, FocusRequester>() }
    val listState = rememberLazyListState()
    var focusedStart by remember { mutableStateOf<Long?>(null) }
    var moveFocusToList by remember { mutableStateOf(true) }

    // After the first load, or OK on a channel: focus the chosen programme.
    LaunchedEffect(state.listVersion) {
        val target = state.focusStart ?: return@LaunchedEffect
        val i = state.programmes.indexOfFirst { it.startMs == target }
        if (i >= 0) listState.scrollToItem((i - 2).coerceAtLeast(0))
        focusedStart = target
        if (!moveFocusToList) return@LaunchedEffect
        delay(16)
        if (runCatching { rowFocus[target]?.requestFocus() }.isSuccess) moveFocusToList = false
    }

    val focusedRow = rows.firstOrNull { it.programme.startMs == focusedStart } ?: rows.firstOrNull { it.programme.startMs == state.focusStart }
    val channel = state.channel
    val prevDay = stringResource(R.string.guide_prev_day)
    val nextDay = stringResource(R.string.guide_next_day)
    val prevChannel = stringResource(R.string.catchup_prev_channel)
    val nextChannel = stringResource(R.string.catchup_next_channel)
    val addLabel = stringResource(R.string.catchup_add_to_list)
    val inListLabel = stringResource(R.string.catchup_in_list)
    val playLabel = stringResource(R.string.guide_play_from_start)
    val liveLabel = stringResource(R.string.catchup_watch_live)
    RemoteActions(
        options = listOf(
            RemoteOption(prevDay) { vm.stepDay(-1) },
            RemoteOption(nextDay) { vm.stepDay(1) },
            RemoteOption(prevChannel, enabled = state.channels.size > 1) { vm.changeChannel(-1) },
            RemoteOption(nextChannel, enabled = state.channels.size > 1) { vm.changeChannel(1) },
        ),
        onAction = { action ->
            when (action) {
                is RemoteAction.Channel -> { vm.changeChannel(-action.delta); true }
                is RemoteAction.Tab -> { vm.stepDay(action.delta); true }
                else -> false
            }
        },
    )

    MenuShell(
        active = RailDest.Live,
        backdrop = PlaceholderArt.backdropFor(channel?.key ?: "catchup"),
        hints = listOf(
            Hint(HintKey.Ok, stringResource(R.string.catchup_hint_play)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Colour(ColorKey.Blue), addLabel),
            Hint(HintKey.Pill("◀ ▶"), stringResource(R.string.catchup_hint_day)),
            Hint(HintKey.Pill("CH ±"), stringResource(R.string.catchup_hint_channel)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        dim = 0.55f,
        contentStart = Tokens.Space.RailCollapsed,
    ) {
        Row(Modifier.fillMaxSize()) {
            // Channels with an archive
            Column(Modifier.width(170.dp).fillMaxHeight().background(ShashaColors.CatchupPanel).padding(start = 12.dp, end = 8.dp, top = 24.dp)) {
                Text(stringResource(R.string.catchup_title), color = ShashaColors.TextRail, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp), modifier = Modifier.padding(start = 2.dp))
                Spacer(Modifier.height(3.dp))
                Text(stringResource(R.string.catchup_subtitle), color = ShashaColors.TextOnVideo, style = body(8.sp), modifier = Modifier.padding(start = 2.dp))
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    Modifier.weight(1f).focusRestorer(channel?.key?.let { channelFocus[it] } ?: FocusRequester.Default),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 40.dp, end = 2.dp, start = 2.dp),
                ) {
                    items(state.channels, key = { it.key }) { c ->
                        val requester = remember(c.key) { FocusRequester() }
                        DisposableEffect(c.key) { channelFocus[c.key] = requester; onDispose { channelFocus.remove(c.key) } }
                        ChannelRow(
                            c, c.key == channel?.key, Modifier.focusRequester(requester),
                            onFocus = { vm.focusChannel(c) },
                            onClick = { moveFocusToList = true; vm.focusChannel(c); state.focusStart?.let { rowFocus[it] }?.let { runCatching { it.requestFocus() } } },
                        )
                    }
                }
            }
            // Days and programmes
            Column(Modifier.weight(1f).fillMaxHeight().padding(start = 20.dp, end = 20.dp, top = 24.dp)) {
                when {
                    state.loading -> Text(stringResource(R.string.live_loading), color = ShashaColors.TextOnVideo, style = body(9.sp))
                    state.error -> Message(stringResource(R.string.live_error), stringResource(R.string.live_retry)) { vm.retry() }
                    state.channels.isEmpty() -> Message(stringResource(R.string.catchup_empty_body), title = stringResource(R.string.catchup_empty_title))
                    else -> {
                        DayStrip(state.days, state.day, now, onSelect = vm::selectDay)
                        Spacer(Modifier.height(11.dp))
                        if (rows.isEmpty()) {
                            Text(stringResource(R.string.catchup_no_guide), color = ShashaColors.TextOnVideo, style = body(9.sp), modifier = Modifier.padding(top = 8.dp))
                        } else {
                            LazyColumn(
                                Modifier.weight(1f).focusRestorer(focusedStart?.let { rowFocus[it] } ?: FocusRequester.Default),
                                state = listState,
                                verticalArrangement = Arrangement.spacedBy(4.5.dp),
                                contentPadding = PaddingValues(top = 2.dp, bottom = 40.dp, start = 2.dp, end = 2.dp),
                            ) {
                                items(rows, key = { it.programme.startMs }) { row ->
                                    val requester = remember(row.programme.startMs) { FocusRequester() }
                                    DisposableEffect(row.programme.startMs) { rowFocus[row.programme.startMs] = requester; onDispose { rowFocus.remove(row.programme.startMs) } }
                                    val isSaved = channel != null && ProgrammeKey(channel.key, row.programme.startMs) in saved
                                    val canSave = row.state in setOf(ReplayState.REPLAY, ReplayState.WATCHED, ReplayState.PARTLY_WATCHED)
                                    ProgrammeRow(
                                        row, time,
                                        Modifier.focusRequester(requester).remoteOptions(
                                            listOfNotNull(
                                                when (row.state) {
                                                    ReplayState.ON_NOW -> RemoteOption(liveLabel) { vm.play(row) }
                                                    ReplayState.LATER, ReplayState.NOT_AVAILABLE -> null
                                                    else -> RemoteOption(playLabel) { vm.play(row) }
                                                },
                                                RemoteOption(if (isSaved) inListLabel else addLabel, colorKey = ColorKey.Blue, enabled = canSave) { vm.toggleSaved(row) },
                                            ),
                                        ),
                                        onFocus = { focusedStart = row.programme.startMs },
                                        onClick = { vm.play(row) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // Selected programme
            Column(Modifier.width(210.dp).fillMaxHeight().padding(end = 48.dp, top = 24.dp)) {
                val row = focusedRow
                if (channel != null && row != null) {
                    Aside(
                        channel, row, state.days.getOrNull(state.day)?.startMs ?: now, now, time,
                        saved = ProgrammeKey(channel.key, row.programme.startMs) in saved,
                        onPlay = { vm.play(row) }, onFromStart = { vm.playFromStart(row) }, onSave = { vm.toggleSaved(row) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(c: LiveChannel, selected: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val days = pluralStringResource(R.plurals.catchup_days_back, c.catchupDays, c.catchupDays)
    Row(
        modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.isFocused) onFocus() }
            .focusRing(interaction, 8.dp)
            .background(if (focused || selected) ShashaColors.GuideFocusBlock else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(interaction, indication = null, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "${c.name}, $days" }
            .padding(horizontal = 9.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(c, 24.dp, 6.dp, 7.sp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(c.name, color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp))
            Text(days, color = ShashaColors.TextOnVideo, maxLines = 1, style = body(7.5.sp))
        }
    }
}

@Composable
private fun DayStrip(days: List<CatchupDay>, selected: Int, now: Long, onSelect: (Int) -> Unit) {
    val locale = androidx.compose.ui.text.intl.Locale.current.platformLocale
    val zone = java.time.ZoneId.systemDefault()
    val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val dow = remember(locale) { java.time.format.DateTimeFormatter.ofPattern("EEE", locale) }
    val todayLabel = stringResource(R.string.catchup_today)
    val requesters = remember { mutableStateMapOf<Int, FocusRequester>() }
    LazyRow(
        Modifier.focusRestorer(requesters[selected] ?: FocusRequester.Default),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        contentPadding = PaddingValues(2.dp),
    ) {
        itemsIndexed(days, key = { _, d -> d.startMs }) { i, d ->
            val requester = remember(i) { FocusRequester() }
            DisposableEffect(i) { requesters[i] = requester; onDispose { requesters.remove(i) } }
            val date = java.time.Instant.ofEpochMilli(d.startMs).atZone(zone).toLocalDate()
            val label = if (date == today) todayLabel else dow.format(date)
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val isSelected = i == selected
            val fg = when {
                !d.enabled -> ShashaColors.TextFaint
                isSelected -> ShashaColors.Bg
                else -> ShashaColors.TextRail
            }
            val description = if (d.enabled) "$label ${date.dayOfMonth}" else stringResource(R.string.catchup_day_beyond, "$label ${date.dayOfMonth}")
            Column(
                Modifier
                    .width(48.dp).height(37.dp)
                    .focusRequester(requester)
                    .onFocusChanged { if (it.isFocused) onSelect(i) }
                    .focusRing(interaction, 7.dp)
                    .background(
                        when {
                            !d.enabled -> ShashaColors.DayDisabled
                            isSelected -> ShashaColors.TextRail
                            focused -> ShashaColors.GuideFocusBlock
                            else -> ShashaColors.SurfaceSelected
                        },
                        RoundedCornerShape(7.dp),
                    )
                    .alpha(if (d.enabled) 1f else 0.6f)
                    .clickable(interaction, indication = null, enabled = d.enabled) { onSelect(i) }
                    .semantics(mergeDescendants = true) { contentDescription = description },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(label, color = if (isSelected) ShashaColors.Bg else ShashaColors.TextOnVideo.takeIf { d.enabled } ?: fg, maxLines = 1, style = body(7.sp))
                Text(
                    String.format(locale, "%d", date.dayOfMonth), color = fg,
                    style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                )
            }
        }
    }
}

@Composable
private fun ProgrammeRow(row: CatchupRow, time: (Long) -> String, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val p = row.programme
    val minutes = ((p.stopMs - p.startMs) / 60_000L).toInt()
    val (label, color) = stateLabel(row)
    val dim = row.state == ReplayState.LATER || row.state == ReplayState.NOT_AVAILABLE
    val range = timeRange(time(p.startMs), time(p.stopMs))
    val minutesLabel = stringResource(R.string.catchup_minutes, minutes)
    Row(
        modifier
            .fillMaxWidth()
            .height(35.dp)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .focusRing(interaction, 7.dp)
            .background(if (focused) ShashaColors.GuideFocusBlock else ShashaColors.CatchupRow, RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$range, ${p.title}, $minutesLabel, $label" }
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val a = if (dim && !focused) 0.55f else 1f
        Text(range, color = ShashaColors.TextOnVideo, maxLines = 1, style = body(9.sp), modifier = Modifier.width(60.dp).alpha(a))
        Column(Modifier.weight(1f).alpha(a), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(p.title, color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp))
            Text(minutesLabel, color = ShashaColors.TextFaint, maxLines = 1, style = body(7.sp))
        }
        Text(label, color = color, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.sp), modifier = Modifier.alpha(a))
    }
}

@Composable
private fun stateLabel(row: CatchupRow): Pair<String, Color> = when (row.state) {
    ReplayState.REPLAY -> stringResource(R.string.catchup_replay) to ShashaColors.Replay
    ReplayState.WATCHED -> stringResource(R.string.catchup_watched) to ShashaColors.Accent
    ReplayState.PARTLY_WATCHED -> stringResource(R.string.catchup_percent_watched, ((row.progress ?: 0f) * 100).toInt()) to ShashaColors.Accent
    ReplayState.ON_NOW -> stringResource(R.string.catchup_on_now) to ShashaColors.Live
    ReplayState.LATER -> stringResource(R.string.catchup_later) to ShashaColors.TextFaint
    ReplayState.NOT_AVAILABLE -> stringResource(R.string.catchup_not_available) to ShashaColors.TextFaint
}

@Composable
private fun Aside(
    c: LiveChannel,
    row: CatchupRow,
    dayStart: Long,
    now: Long,
    time: (Long) -> String,
    saved: Boolean,
    onPlay: () -> Unit,
    onFromStart: () -> Unit,
    onSave: () -> Unit,
) {
    val p = row.programme
    val locale = androidx.compose.ui.text.intl.Locale.current.platformLocale
    val zone = java.time.ZoneId.systemDefault()
    val day = java.time.Instant.ofEpochMilli(dayStart).atZone(zone).toLocalDate()
    val isToday = day == java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val dayText = if (isToday) stringResource(R.string.catchup_today) else java.time.format.DateTimeFormatter.ofPattern("EEE d", locale).format(day)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(9.dp)).background(ShashaColors.SurfaceControl)) {
            Image(painterResource(PlaceholderArt.backdropFor(c.key + p.startMs)), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            val replay = row.state != ReplayState.ON_NOW && row.state != ReplayState.LATER
            Text(
                stringResource(if (replay) R.string.catchup_badge else R.string.player_live),
                color = ShashaColors.Bg,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp),
                modifier = Modifier.padding(7.dp).background(if (replay) ShashaColors.Replay else ShashaColors.Live, RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }
        Text("${c.name} · $dayText · ${timeRange(time(p.startMs), time(p.stopMs))}", color = ShashaColors.TextOnVideo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.sp))
        Text(p.title, color = ShashaColors.TextRail, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp))
        p.description?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = ShashaColors.TextOnVideo, maxLines = 5, overflow = TextOverflow.Ellipsis, style = body(8.5.sp))
        }
        Spacer(Modifier.height(4.dp))
        val pad = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        when (row.state) {
            ReplayState.REPLAY, ReplayState.WATCHED, ReplayState.PARTLY_WATCHED -> {
                ShashaButton(stringResource(R.string.guide_play_from_start), onPlay, Modifier.fillMaxWidth(), kind = ButtonKind.Primary, padding = pad, fontSize = 9f, radius = 6.dp)
                ShashaButton(stringResource(if (saved) R.string.catchup_in_list else R.string.catchup_add_to_list), onSave, Modifier.fillMaxWidth(), padding = pad, fontSize = 9f, radius = 6.dp)
            }
            ReplayState.ON_NOW -> {
                ShashaButton(stringResource(R.string.catchup_watch_live), onPlay, Modifier.fillMaxWidth(), kind = ButtonKind.Primary, padding = pad, fontSize = 9f, radius = 6.dp)
                if (c.catchupDays > 0) ShashaButton(stringResource(R.string.guide_play_from_start), onFromStart, Modifier.fillMaxWidth(), padding = pad, fontSize = 9f, radius = 6.dp)
            }
            ReplayState.LATER, ReplayState.NOT_AVAILABLE -> Unit
        }
    }
}

@Composable
private fun Message(text: String, action: String? = null, title: String? = null, onAction: () -> Unit = {}) {
    val focus = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        title?.let { Text(it, color = ShashaColors.TextRail, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)) }
        Text(text, color = ShashaColors.TextOnVideo, style = body(9.sp))
        if (action != null) {
            ShashaButton(action, onAction, Modifier.focusRequester(focus), kind = ButtonKind.Primary, fontSize = 9f, radius = 6.dp)
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        }
    }
}

private fun body(size: TextUnit) = TextStyle(fontFamily = BodyFamily, fontSize = size)
