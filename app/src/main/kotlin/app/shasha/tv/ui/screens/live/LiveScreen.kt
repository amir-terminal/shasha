package app.shasha.tv.ui.screens.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveGroup
import app.shasha.tv.data.LiveGroupInfo
import app.shasha.tv.data.LiveSort
import app.shasha.tv.data.OnNow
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
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.screens.profiles.ClockText
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PAGE = 7
private const val GROUP_FOLLOW_MS = 300L

/**
 * 04-01 Live TV: groups (90 % glass), channels (72 % glass) and the focused channel playing muted full
 * screen behind them, with now/next/later and actions bottom right.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LiveScreen(
    vm: LiveViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onOpenPlayer: (String) -> Unit,
    onSources: () -> Unit,
    onGuide: () -> Unit,
    onCatchup: (String) -> Unit,
    onNotReady: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val focused by vm.focused.collectAsStateWithLifecycle()
    val favourites by vm.favourites.collectAsStateWithLifecycle()
    val onNow by vm.onNow.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val upcoming by vm.upcoming.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val clock by vm.clock.collectAsStateWithLifecycle()
    val online by vm.online.collectAsStateWithLifecycle()
    val digits by vm.zap.digits.collectAsStateWithLifecycle()
    val matches by vm.zap.matches.collectAsStateWithLifecycle()
    val time = rememberTimeFormat(clock)
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { vm.events.collect { if (it is LiveEvent.OpenPlayer) onOpenPlayer(it.key) } }
    LifecycleResumeEffect(Unit) {
        vm.resume()
        onPauseOrDispose { }
    }
    // The TV must not dim while the preview plays.
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val listState = rememberLazyListState()
    val rowFocus = remember { mutableStateMapOf<String, FocusRequester>() }
    val groupFocus = remember { mutableStateMapOf<LiveGroup, FocusRequester>() }
    var focusChannels by remember { mutableStateOf(true) }
    var pendingGroup by remember { mutableStateOf<LiveGroup?>(null) }

    // Move focus into the list after the first load, an OK on a group, or a sort change.
    LaunchedEffect(state.listVersion) {
        if (!focusChannels) return@LaunchedEffect
        val key = focused?.key?.takeIf { k -> state.channels.any { it.key == k } } ?: state.focusKey ?: return@LaunchedEffect
        val index = state.channels.indexOfFirst { it.key == key }
        if (index >= 0) listState.scrollToItem((index - 2).coerceAtLeast(0))
        delay(16)
        if (runCatching { rowFocus[key]?.requestFocus() }.isSuccess) focusChannels = false
    }
    LaunchedEffect(pendingGroup) {
        val g = pendingGroup ?: return@LaunchedEffect
        delay(GROUP_FOLLOW_MS)
        vm.selectGroup(g)
    }

    fun page(delta: Int) {
        val list = state.channels
        val cur = list.indexOfFirst { it.key == focused?.key }.coerceAtLeast(0)
        val target = list.getOrNull((cur + delta * PAGE).coerceIn(0, (list.size - 1).coerceAtLeast(0))) ?: return
        scope.launch {
            listState.scrollToItem((list.indexOf(target) - 2).coerceAtLeast(0))
            delay(16)
            runCatching { rowFocus[target.key]?.requestFocus() }
        }
    }

    RemoteActions(
        onAction = { action ->
            when (action) {
                is RemoteAction.Channel -> { page(-action.delta); true }
                is RemoteAction.Digit -> { vm.zap.type(action.value); true }
                RemoteAction.Search -> { onNotReady(); true }
                RemoteAction.Guide -> { onGuide(); true }
                else -> false
            }
        },
    )
    BackHandler(enabled = digits.isNotEmpty()) { vm.zap.cancel() }

    val sortLabel = stringResource(state.sort.label())
    MenuShell(
        active = RailDest.Live,
        backdrop = PlaceholderArt.backdropFor("live"),
        hints = listOf(
            Hint(HintKey.Ok, stringResource(R.string.live_full_screen)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Colour(ColorKey.Blue), stringResource(R.string.live_hint_favorite)),
            Hint(HintKey.Mic, stringResource(R.string.live_hint_search)),
            Hint(HintKey.Pill("CH ±"), stringResource(R.string.live_hint_page)),
            Hint(HintKey.Pill("Hold OK"), stringResource(R.string.live_hint_sort)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        background = { LiveBackground(vm.player, playback, focused) },
        contentStart = Tokens.Space.RailCollapsed,
        contentBottom = 0.dp,
        solidHints = false,
    ) {
        Row(
            Modifier.fillMaxSize().onPreviewKeyEvent { e ->
                // OK while typing a number opens it at once.
                if (digits.isNotEmpty() && e.type == KeyEventType.KeyDown && (e.key == Key.DirectionCenter || e.key == Key.Enter)) { vm.zap.commit(); true } else false
            },
        ) {
            // Groups
            Column(
                Modifier.width(160.dp).fillMaxHeight().background(ShashaColors.GlassStrong)
                    .padding(start = 14.dp, end = 10.dp, top = 27.dp),
            ) {
                Text(stringResource(R.string.live_title), color = ShashaColors.TextRail, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp))
                Spacer(Modifier.height(3.dp))
                Text(pluralStringResource(R.plurals.live_sources, state.sourceCount, state.sourceCount), color = ShashaColors.TextFaint, style = body(8.sp))
                Spacer(Modifier.height(12.dp))
                val selected = state.group
                LazyColumn(
                    Modifier.weight(1f).focusRestorer(selected?.let { groupFocus[it] } ?: FocusRequester.Default),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    contentPadding = PaddingValues(top = 3.dp, bottom = 45.dp),
                ) {
                    items(state.groups, key = { it.group.toString() }) { g ->
                        val requester = remember(g.group) { FocusRequester() }
                        DisposableEffect(g.group) { groupFocus[g.group] = requester; onDispose { groupFocus.remove(g.group) } }
                        GroupRow(
                            g, g.group == selected, Modifier.focusRequester(requester),
                            onFocus = { pendingGroup = g.group },
                            onClick = { pendingGroup = null; focusChannels = true; vm.selectGroup(g.group); if (g.group == selected) scope.launch { focused?.key?.let { rowFocus[it] }?.let { runCatching { it.requestFocus() } } } },
                        )
                    }
                }
            }
            // Channels
            Column(Modifier.width(280.dp).fillMaxHeight().background(ShashaColors.ChannelPanel).padding(start = 12.dp, end = 12.dp, top = 27.dp)) {
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(state.group?.let { groupName(it) }.orEmpty(), color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp), modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.live_sort_label, sortLabel), color = ShashaColors.TextOnVideo, style = body(8.sp))
                }
                when {
                    state.loading -> Message(stringResource(R.string.live_loading))
                    state.error -> Message(stringResource(R.string.live_error), stringResource(R.string.live_retry), onAction = { vm.retry() })
                    state.sourceCount == 0 -> Message(stringResource(R.string.live_empty_body), stringResource(R.string.live_add_source), onSources, title = stringResource(R.string.live_empty_title))
                    state.channels.isEmpty() -> Message(stringResource(if (state.group == LiveGroup.Favourites) R.string.live_fav_empty else R.string.live_group_empty))
                    else -> LazyColumn(
                        Modifier.weight(1f).focusRestorer(focused?.key?.let { rowFocus[it] } ?: FocusRequester.Default),
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        contentPadding = PaddingValues(top = 3.dp, bottom = 45.dp, start = 2.dp, end = 2.dp),
                    ) {
                        items(state.channels, key = { it.key }) { c ->
                            val requester = remember(c.key) { FocusRequester() }
                            DisposableEffect(c.key) { rowFocus[c.key] = requester; onDispose { rowFocus.remove(c.key) } }
                            val fav = c.key in favourites
                            ChannelRow(
                                c, onNow[c.key], now, fav,
                                Modifier.focusRequester(requester).remoteOptions(channelOptions(vm, c, fav, state.sort, onNotReady)),
                                onFocus = { vm.focus(c) },
                                onClick = { vm.open(c) },
                            )
                        }
                    }
                }
            }
            // Preview info
            Column(Modifier.weight(1f).fillMaxHeight().padding(start = 24.dp, end = 48.dp, top = 27.dp, bottom = 50.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    PreviewChips(playback, focused)
                    ClockText(clock, Modifier.padding(start = 4.dp))
                }
                if (!online) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.offline_banner), color = ShashaColors.Warning, style = body(8.sp), modifier = Modifier.align(Alignment.End).background(ShashaColors.VideoChip, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 4.dp))
                }
                Spacer(Modifier.weight(1f))
                focused?.takeIf { state.channels.isNotEmpty() }?.let { c ->
                    InfoPanel(c, upcoming, now, time, onFull = { vm.open(c) }, onGuide = onGuide, onCatchup = { onCatchup(c.key) }, onNotReady = onNotReady)
                }
            }
        }
        if (digits.isNotEmpty()) ZapDigits(digits, matches, Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 48.dp))
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun BoxScope.LiveBackground(controller: PlayerController, playback: PlaybackState, focused: LiveChannel?) {
    val player by controller.player.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(ShashaColors.Bg))
    Backdrop(PlaceholderArt.backdropFor(focused?.key ?: "live"))
    val p = player
    if (p != null && focused != null && playback.channel?.key == focused.key && playback.status == PlayStatus.PLAYING) {
        ContentFrame(p, Modifier.fillMaxSize().background(ShashaColors.VideoBg), contentScale = ContentScale.Crop)
    }
    Box(
        Modifier.fillMaxSize().background(
            Brush.horizontalGradient(0f to Color(0x8C05070A), 0.5f to Color(0x3305070A), 1f to Color.Transparent),
        ),
    )
}

@Composable
private fun PreviewChips(playback: PlaybackState, focused: LiveChannel?) {
    if (focused == null || playback.channel?.key != focused.key) return
    when (playback.status) {
        PlayStatus.PLAYING -> {
            Chip(stringResource(R.string.live_preview), ShashaColors.Live, ShashaColors.OnLive, bold = true)
            val info = playback.info
            val parts = listOfNotNull(
                info?.height?.let { "${it}p" },
                info?.format?.let { formatShort(it) },
                stringResource(R.string.live_muted),
            )
            Chip(parts.joinToString(" · "), ShashaColors.VideoChip, ShashaColors.TextRail)
        }
        PlayStatus.LOADING -> Chip(stringResource(R.string.live_starting), ShashaColors.VideoChip, ShashaColors.TextRail)
        PlayStatus.FAILED, PlayStatus.NO_STREAMS -> Chip(stringResource(R.string.live_unavailable), ShashaColors.VideoChip, ShashaColors.Warning)
        PlayStatus.IDLE -> Unit
    }
}

fun formatShort(f: app.shasha.core.model.StreamFormat): String? = when (f) {
    app.shasha.core.model.StreamFormat.HLS -> "HLS"
    app.shasha.core.model.StreamFormat.DASH -> "DASH"
    app.shasha.core.model.StreamFormat.MPEG_TS -> "TS"
    else -> null
}

@Composable
private fun Chip(text: String, bg: Color, fg: Color, bold: Boolean = false) {
    Text(
        text, color = fg,
        style = TextStyle(fontFamily = BodyFamily, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, fontSize = 7.sp),
        modifier = Modifier.background(bg, RoundedCornerShape(3.dp)).padding(horizontal = 6.dp, vertical = 3.dp),
    )
}

@Composable
private fun GroupRow(g: LiveGroupInfo, selected: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val name = groupName(g.group)
    Row(
        modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.isFocused) onFocus() }
            .focusRing(interaction, 7.dp)
            .background(if (selected || isFocused) ShashaColors.SurfaceSelected else Color.Transparent, RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$name, ${g.count}" }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name, color = if (selected) ShashaColors.Accent else ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, fontSize = 9.5.sp),
            modifier = Modifier.weight(1f),
        )
        Text(g.count.toString(), color = ShashaColors.TextFaint, style = body(7.5.sp))
    }
}

@Composable
private fun ChannelRow(c: LiveChannel, onNow: OnNow?, now: Long, favourite: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    Row(
        modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.isFocused) onFocus() }
            .focusRing(interaction, 8.dp)
            .background(if (isFocused) ShashaColors.SurfaceSelected else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(interaction, indication = null, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 9.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(c.number.toString(), color = ShashaColors.TextOnVideo, maxLines = 1, softWrap = false, style = body(8.5.sp), modifier = Modifier.widthIn(min = 20.dp))
        ChannelLogo(c, 28.dp, 6.dp, 7.5.sp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(c.name, color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp))
            if (onNow != null) {
                Text(onNow.title, color = ShashaColors.TextOnVideo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.sp))
                ProgressLine(onNow.progress(now), 2.dp, Modifier.fillMaxWidth(0.9f))
            }
        }
        if (favourite) {
            Image(painterResource(R.drawable.ic_star), stringResource(R.string.live_favorite), Modifier.size(11.dp), colorFilter = ColorFilter.tint(ShashaColors.Warning))
        }
    }
}

@Composable
private fun InfoPanel(
    c: LiveChannel,
    upcoming: List<ProgrammeEntity>,
    now: Long,
    time: (Long) -> String,
    onFull: () -> Unit,
    onGuide: () -> Unit,
    onCatchup: () -> Unit,
    onNotReady: () -> Unit,
) {
    val current = upcoming.firstOrNull()?.takeIf { it.startMs <= now }
    val later = if (current != null) upcoming.drop(1) else upcoming
    Column(
        Modifier.fillMaxWidth().background(ShashaColors.Glass, RoundedCornerShape(10.dp)).padding(horizontal = 15.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${c.number} · ${c.name}", color = ShashaColors.TextOnVideo, style = body(8.sp))
            Text(current?.title ?: c.name, color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.sp))
            val desc = if (current != null) listOfNotNull(timeRange(time(current.startMs), time(current.stopMs)), current.description?.takeIf { it.isNotBlank() }).joinToString(" · ")
            else stringResource(R.string.live_no_guide)
            Text(desc, color = ShashaColors.TextOnVideo, maxLines = 2, overflow = TextOverflow.Ellipsis, style = body(9.sp))
        }
        if (later.isNotEmpty()) {
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(ShashaColors.Track))
                later.take(2).forEachIndexed { i, p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            stringResource(if (i == 0) R.string.live_next else R.string.live_later),
                            color = if (i == 0) ShashaColors.Accent else ShashaColors.TextOnVideo,
                            style = TextStyle(fontFamily = BodyFamily, fontWeight = if (i == 0) FontWeight.SemiBold else FontWeight.Normal, fontSize = 9.sp),
                            modifier = Modifier.width(32.dp),
                        )
                        Text(time(p.startMs), color = ShashaColors.TextOnVideo, style = body(9.sp), modifier = Modifier.width(32.dp))
                        Text(p.title, color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(9.sp))
                    }
                    if (i == 0 && later.size > 1) Box(Modifier.fillMaxWidth().height(0.5.dp).background(ShashaColors.Track))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            val pad = PaddingValues(horizontal = 13.dp, vertical = 8.dp)
            ShashaButton(stringResource(R.string.live_full_screen), onFull, kind = ButtonKind.Primary, padding = PaddingValues(horizontal = 15.dp, vertical = 8.dp), fontSize = 9f, radius = 6.dp)
            ShashaButton(stringResource(R.string.live_full_guide), onGuide, padding = pad, fontSize = 9f, radius = 6.dp)
            ShashaButton(stringResource(R.string.live_edit_list), onNotReady, padding = pad, fontSize = 9f, radius = 6.dp)
            if (c.catchupDays > 0) ShashaButton(stringResource(R.string.live_catchup), onCatchup, padding = pad, fontSize = 9f, radius = 6.dp)
        }
    }
}

/** Empty, loading and error states inside the channel panel: one sentence and at most one action. */
@Composable
private fun Message(text: String, action: String? = null, onAction: () -> Unit = {}, title: String? = null) {
    val focus = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        title?.let { Text(it, color = ShashaColors.TextRail, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)) }
        Text(text, color = ShashaColors.TextOnVideo, style = body(9.sp))
        if (action != null) {
            ShashaButton(action, onAction, Modifier.focusRequester(focus), kind = ButtonKind.Primary, fontSize = 9f, radius = 6.dp)
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        }
    }
}

@Composable
fun groupName(g: LiveGroup): String = when (g) {
    LiveGroup.Favourites -> stringResource(R.string.live_favorites)
    is LiveGroup.Named -> g.name.ifEmpty { stringResource(R.string.live_ungrouped) }
}

fun LiveSort.label(): Int = when (this) {
    LiveSort.NUMBER -> R.string.live_sort_number
    LiveSort.NAME -> R.string.live_sort_name
    LiveSort.SOURCE -> R.string.live_sort_source
}

@Composable
private fun channelOptions(vm: LiveViewModel, c: LiveChannel, favourite: Boolean, sort: LiveSort, onNotReady: () -> Unit): List<RemoteOption> {
    val fav = stringResource(if (favourite) R.string.live_fav_remove else R.string.live_fav_add)
    val sorts = LiveSort.entries.map { s -> s to stringResource(R.string.live_sort_by, stringResource(s.label())) }
    val search = stringResource(R.string.live_hint_search)
    return listOf(RemoteOption(fav, colorKey = ColorKey.Blue) { vm.toggleFavourite(c) }) +
        sorts.map { (s, label) -> RemoteOption(label, enabled = s != sort) { vm.setSort(s) } } +
        RemoteOption(search) { onNotReady() }
}

private fun body(size: TextUnit) = TextStyle(fontFamily = BodyFamily, fontSize = size)
