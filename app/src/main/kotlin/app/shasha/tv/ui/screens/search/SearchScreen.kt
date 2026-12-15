package app.shasha.tv.ui.screens.search

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.model.SourceKind
import app.shasha.core.service.DisplayNames
import app.shasha.tv.R
import app.shasha.tv.data.FoundShow
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.ProgrammeKey
import app.shasha.tv.data.TitleRef
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.platform.RemoteAction
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.MenuShell
import app.shasha.tv.ui.components.OnScreenKeyboard
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.screens.live.ChannelLogo
import app.shasha.tv.ui.screens.live.rememberTimeFormat
import app.shasha.tv.ui.screens.vod.PageMessage
import app.shasha.tv.ui.screens.vod.PosterCard
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.Tokens

/**
 * 03-05 Search: keyboard panel on the start side (field, 6 × 6 keys, voice hint, recent searches) and the
 * results beside it (channels, on TV now & later, movies & series, one status chip per addon).
 * Back deletes the last letter while the keyboard has focus (the design's hint bar); with nothing typed, or
 * from the results, it leaves.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    vm: SearchViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onChannel: (String) -> Unit,
    onDetails: (TitleRef) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val addonCount by vm.addonCount.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val clock by vm.clock.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val voice = rememberVoiceSearch { vm.pick(it) }
    val firstKey = remember { FocusRequester() }
    val firstResult = remember { FocusRequester() }
    var inKeyboard by remember { mutableStateOf(true) }
    var focused by rememberSaveable { mutableStateOf(false) }
    // Back from a result focuses that result again; the first visit starts on the keyboard.
    val itemFocus = remember { HashMap<String, FocusRequester>() }
    val focusFor: (String) -> FocusRequester = { k -> itemFocus.getOrPut(k) { FocusRequester() } }
    LaunchedEffect(Unit) {
        val back = vm.opened
        if (back != null) {
            kotlinx.coroutines.delay(64)
            if (runCatching { focusFor(back).requestFocus() }.isSuccess) return@LaunchedEffect
        }
        if (!focused || back != null) { focused = true; runCatching { firstKey.requestFocus() } }
    }
    LaunchedEffect(state.query) { voice.dismiss() }

    val toResults = { if (state.hasResults) runCatching { firstResult.requestFocus() } }
    val reminderLabel = stringResource(R.string.search_reminder)
    val removedLabel = stringResource(R.string.guide_reminder_removed)
    val openShow: (FoundShow) -> Unit = { show ->
        if (show.onAt(System.currentTimeMillis())) { vm.remember(); onChannel(show.channel.key) }
        else vm.toggleReminder(show) { on -> Toast.makeText(context, if (on) reminderLabel else removedLabel, Toast.LENGTH_SHORT).show() }
    }
    val spaceLabel = stringResource(R.string.search_space)
    val voiceLabel = stringResource(R.string.search_hint_voice)
    val jumpLabel = stringResource(R.string.search_hint_jump)
    val clearLabel = stringResource(R.string.search_clear)
    val keyboardLabel = stringResource(R.string.search_to_keyboard)
    RemoteActions(
        options = listOfNotNull(
            RemoteOption(spaceLabel, ColorKey.Blue) { vm.type(" ") },
            RemoteOption(voiceLabel, ColorKey.Yellow) { voice.start() },
            RemoteOption(jumpLabel, enabled = state.hasResults) { toResults() }.takeIf { inKeyboard },
            RemoteOption(keyboardLabel) { runCatching { firstKey.requestFocus() } }.takeIf { !inKeyboard },
            RemoteOption(clearLabel, enabled = state.query.isNotEmpty()) { vm.clear() },
        ),
        onAction = { a ->
            when {
                a is RemoteAction.Channel && a.delta > 0 -> { toResults(); true }
                a is RemoteAction.Channel && a.delta < 0 -> { runCatching { firstKey.requestFocus() }; true }
                a is RemoteAction.Search -> { voice.start(); true }
                else -> false
            }
        },
    )
    BackHandler(enabled = inKeyboard && state.query.isNotEmpty()) { vm.delete() }
    BackHandler(enabled = voice.state == VoiceState.LISTENING) { voice.stop() }

    MenuShell(
        active = RailDest.Search,
        backdrop = R.drawable.backdrop_city,
        dim = .85f,
        hints = listOf(
            Hint(HintKey.Ok, stringResource(R.string.search_hint_type)),
            Hint(HintKey.Back, stringResource(R.string.search_delete)),
            Hint(HintKey.Colour(ColorKey.Blue), spaceLabel),
            Hint(HintKey.Mic, voiceLabel),
            Hint(HintKey.Pill("CH +"), jumpLabel),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        contentStart = Tokens.Space.RailCollapsed,
        contentBottom = 0.dp,
    ) {
        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier.width(300.dp).fillMaxHeight().background(ShashaColors.Glass74)
                    .padding(start = 22.dp, end = 18.dp, top = 24.dp, bottom = 45.dp)
                    .onFocusChanged { inKeyboard = it.hasFocus }.focusGroup(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SearchField(if (voice.state == VoiceState.LISTENING && voice.partial.isNotEmpty()) voice.partial else state.query)
                OnScreenKeyboard(
                    onKey = vm::type, onSpace = { vm.type(" ") }, onDelete = vm::delete, onClear = vm::clear,
                    first = firstKey,
                )
                VoiceTile(voice)
                if (recent.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(stringResource(R.string.search_recent), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.7.sp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            recent.forEach { r -> Pill(r) { vm.pick(r) } }
                        }
                    }
                }
            }
            Results(
                state, addonCount, reminders, rememberTimeFormat(clock, withPeriod = true), firstResult,
                focusFor = focusFor,
                onChannel = { vm.opened = "c:" + it.key; vm.remember(); onChannel(it.key) },
                onShow = { vm.opened = "s:" + it.channel.key + it.startMs; openShow(it) },
                onTitle = { vm.opened = "t:" + it.key + it.sourceId + it.itemId; vm.remember(); onDetails(it) },
                onSources = { onNavigate(RailDest.Sources) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun SearchField(text: String) {
    Row(
        Modifier.fillMaxWidth().background(ShashaColors.White7, RoundedCornerShape(8.dp))
            .border(1.dp, ShashaColors.Accent, RoundedCornerShape(8.dp)).padding(horizontal = 11.dp, vertical = 9.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Image(painterResource(R.drawable.ic_rail_search), null, Modifier.size(12.dp), colorFilter = ColorFilter.tint(ShashaColors.TextMuted))
        Text(text, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp))
        Box(Modifier.width(1.5.dp).height(14.dp).background(ShashaColors.Accent))
        if (text.isEmpty()) Text(stringResource(R.string.search_placeholder), color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
    }
}

/** The mic tile: also a button, so voice works with OK alone. Says what voice search is doing. */
@Composable
private fun VoiceTile(voice: VoiceSearch) {
    val interaction = remember { MutableInteractionSource() }
    val text = when (voice.state) {
        VoiceState.IDLE -> stringResource(R.string.search_voice_hint)
        VoiceState.LISTENING -> stringResource(R.string.search_voice_listening)
        VoiceState.UNAVAILABLE -> stringResource(R.string.search_voice_unavailable)
        VoiceState.DENIED -> stringResource(R.string.search_voice_denied)
        VoiceState.NOT_HEARD -> stringResource(R.string.search_voice_not_heard)
    }
    Row(
        Modifier.fillMaxWidth().focusRing(interaction, 7.dp).background(ShashaColors.White7, RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, role = Role.Button) { voice.start() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(20.dp).background(if (voice.state == VoiceState.LISTENING) ShashaColors.Live else ShashaColors.MicBadge, CircleShape), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.ic_hint_mic), null, Modifier.size(10.dp), colorFilter = ColorFilter.tint(ShashaColors.MicGlyph))
        }
        Text(text, color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp, lineHeight = 10.sp))
    }
}

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.focusRing(interaction, 10.dp).background(ShashaColors.White9, RoundedCornerShape(10.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.5.dp),
    ) {
        Text(text, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
    }
}

@Composable
private fun Results(
    state: SearchUiState,
    addonCount: Int,
    reminders: Set<ProgrammeKey>,
    time: (Long) -> String,
    first: FocusRequester,
    focusFor: (String) -> FocusRequester,
    onChannel: (LiveChannel) -> Unit,
    onShow: (FoundShow) -> Unit,
    onTitle: (TitleRef) -> Unit,
    onSources: () -> Unit,
    modifier: Modifier,
) {
    Box(modifier.padding(start = 24.dp, end = 48.dp, top = 24.dp)) {
        val query = state.shownQuery.ifBlank { state.query.trim() }
        when {
            state.noSources -> Box(Modifier.fillMaxSize().padding(bottom = 45.dp)) {
                PageMessage(stringResource(R.string.search_no_sources), stringResource(R.string.search_no_sources_body), stringResource(R.string.search_add_source), onSources)
            }
            else -> LazyColumn(
                Modifier.fillMaxSize().focusGroup(),
                verticalArrangement = Arrangement.spacedBy(13.dp),
                contentPadding = PaddingValues(bottom = 45.dp),
            ) {
                item(key = "head") {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (state.query.isBlank()) stringResource(R.string.search_start) else stringResource(R.string.search_results, query),
                            color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
                        )
                        Text(
                            if (addonCount > 0) pluralStringResource(R.plurals.search_scope, addonCount, addonCount) else stringResource(R.string.search_scope_sources),
                            color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp),
                            modifier = Modifier.padding(bottom = 3.dp),
                        )
                    }
                }
                if (state.query.isBlank()) return@LazyColumn
                val searchingFirst = state.searching && !state.hasResults && state.addons.isEmpty()
                if (!state.hasResults && !searchingFirst && state.addons.none { it.state == AddonState.SEARCHING }) {
                    item(key = "none") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.search_nothing, query), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp))
                            Text(stringResource(R.string.search_nothing_body), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp))
                        }
                    }
                }
                if (!state.hasResults) {
                    if (state.addons.isNotEmpty()) item(key = "addons") { AddonChips(state.addons) }
                    return@LazyColumn
                }
                // The first result in reading order gets [first] (CH + / Jump to results).
                val firstSection = when {
                    state.channels.isNotEmpty() -> 0
                    state.shows.isNotEmpty() -> 1
                    else -> 2
                }
                fun takeFirst(section: Int): Modifier = if (section == firstSection) Modifier.focusRequester(first) else Modifier
                item(key = "channels") {
                    Section(stringResource(R.string.search_channels, state.channels.size)) {
                        if (state.channels.isEmpty()) Text(stringResource(R.string.search_no_channels), color = ShashaColors.TextMuted, modifier = Modifier.padding(vertical = 7.dp), style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp))
                        else {
                            val m = takeFirst(0)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
                                items(state.channels, key = { it.key }) { c ->
                                    ChannelCard(c, { onChannel(c) }, (if (c == state.channels.first()) m else Modifier).focusRequester(focusFor("c:" + c.key)))
                                }
                            }
                        }
                    }
                }
                if (state.shows.isNotEmpty()) {
                    val m = takeFirst(1)
                    item(key = "shows") {
                        Section(stringResource(R.string.search_shows, state.shows.size)) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                state.shows.take(SHOWS_SHOWN).forEachIndexed { i, s ->
                                    ShowRow(s, state.nowMs, ProgrammeKey(s.channel.key, s.startMs) in reminders, time, { onShow(s) }, (if (i == 0) m else Modifier).focusRequester(focusFor("s:" + s.channel.key + s.startMs)))
                                }
                            }
                        }
                    }
                }
                if (state.titles.isNotEmpty()) {
                    val m = takeFirst(2)
                    item(key = "titles") {
                        Section(stringResource(R.string.search_titles)) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
                                items(state.titles, key = { it.ref.key + it.ref.sourceId + it.ref.itemId }) { t ->
                                    TitleCard(t, { onTitle(t.ref) }, (if (t == state.titles.first()) m else Modifier).focusRequester(focusFor("t:" + t.ref.key + t.ref.sourceId + t.ref.itemId)))
                                }
                            }
                        }
                    }
                }
                if (state.addons.isNotEmpty()) item(key = "addons") { AddonChips(state.addons) }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp))
        content()
    }
}

@Composable
private fun ChannelCard(c: LiveChannel, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val live = stringResource(R.string.search_live, c.number.toString())
    val name = remember(c.name) { DisplayNames.channel(c.name).text }
    Row(
        modifier.width(125.dp).focusRing(interaction, 7.dp).background(ShashaColors.White7, RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$name, $live" }
            .padding(7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        ChannelLogo(c, 26.dp, 6.dp, 7.sp)
        Column(verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Text(name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
            Text(live, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
        }
    }
}

@Composable
private fun ShowRow(s: FoundShow, nowMs: Long, reminded: Boolean, time: (Long) -> String, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val on = s.onAt(nowMs)
    val whenText = if (on) stringResource(R.string.search_now) else time(s.startMs)
    val tomorrow = !on && remember(s.startMs, nowMs) { dayOf(s.startMs) != dayOf(nowMs) }
    val tomorrowText = stringResource(R.string.guide_tomorrow)
    val channel = "${s.channel.number} · " + remember(s.channel.name) { DisplayNames.channel(s.channel.name).text }
    Row(
        modifier.fillMaxWidth().focusRing(interaction, 6.dp).background(ShashaColors.White7, RoundedCornerShape(6.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(tomorrowText.takeIf { tomorrow }, whenText, s.title, channel).joinToString(", ") }
            .padding(horizontal = 9.dp, vertical = 6.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Column(Modifier.width(52.dp)) {
            Text(whenText, color = if (on) ShashaColors.Live else ShashaColors.Accent, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp))
            if (tomorrow) Text(tomorrowText, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 6.sp))
        }
        Text(s.title, color = ShashaColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
        if (reminded) Box(Modifier.size(5.dp).background(ShashaColors.Accent, CircleShape))
        Text(channel, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
    }
}

@Composable
private fun TitleCard(t: SearchTitle, onClick: () -> Unit, modifier: Modifier) {
    val source = when (val s = t.source) {
        is TitleSource.Addon -> stringResource(R.string.search_stremio, s.name)
        is TitleSource.Library -> if (s.kind == SourceKind.XTREAM) stringResource(R.string.search_xtream) else stringResource(R.string.search_m3u)
    }
    Column(Modifier.width(75.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        PosterCard(t.title, t.poster, t.ref.key, onClick, modifier.fillMaxWidth(), width = 75.dp)
        Text(source, color = ShashaColors.TextCardMeta, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddonChips(addons: List<AddonStatus>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        addons.forEach { a ->
            val (dot, text) = when (a.state) {
                AddonState.SEARCHING -> ShashaColors.Warning to stringResource(R.string.search_addon_searching, a.name)
                AddonState.FAILED -> ShashaColors.TextMuted to stringResource(R.string.search_addon_failed, a.name)
                AddonState.DONE -> (if (a.count > 0) ShashaColors.Success else ShashaColors.TextMuted) to pluralStringResource(R.plurals.search_addon_results, a.count, a.name, a.count)
            }
            Row(
                Modifier.background(ShashaColors.White7, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.size(4.dp).background(dot, CircleShape))
                Text(text, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
            }
        }
    }
}

private const val SHOWS_SHOWN = 3

private fun dayOf(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate()

