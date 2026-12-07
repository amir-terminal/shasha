package app.shasha.tv.ui.screens.mylist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.model.SourceKind
import app.shasha.core.service.DisplayNames
import app.shasha.tv.R
import app.shasha.tv.data.ContinueItem
import app.shasha.tv.data.TitleRef
import app.shasha.tv.data.db.FavouriteListRow
import app.shasha.tv.data.db.ReminderEntity
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.platform.RemoteAction
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.ConfirmDialog
import app.shasha.tv.ui.components.DialogFrame
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.MenuShell
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.screens.live.ChannelLogo
import app.shasha.tv.ui.screens.live.rememberTimeFormat
import app.shasha.tv.ui.screens.onboarding.TvTextField
import app.shasha.tv.ui.screens.vod.LandscapeCard
import app.shasha.tv.ui.screens.vod.PageMessage
import app.shasha.tv.ui.screens.vod.PosterCard
import app.shasha.tv.ui.screens.vod.leftLabel
import app.shasha.tv.ui.screens.vod.sourceKindLabel
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.Tokens
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 03-06 My list: tabs for Continue watching, Watchlist, Favorite channels (with named lists and their
 * order), Reminders and History, all per profile. ◀ ▶ on the tab row or L1 / R1 switch tabs; Blue removes
 * the focused item, Yellow clears the tab after a confirmation; both are also in Hold OK.
 */
@Composable
fun MyListScreen(
    vm: MyListViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onChannel: (String) -> Unit,
    onPlay: (TitleRef, Int, Int) -> Unit,
    onDetails: (TitleRef) -> Unit,
    onReplay: (String, Long) -> Unit,
) {
    val tab by vm.tab.collectAsStateWithLifecycle()
    val cont by vm.continueItems.collectAsStateWithLifecycle()
    val watch by vm.watchlist.collectAsStateWithLifecycle()
    val channels by vm.channels.collectAsStateWithLifecycle()
    val favCount by vm.favouriteCount.collectAsStateWithLifecycle()
    val lists by vm.lists.collectAsStateWithLifecycle()
    val list by vm.list.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val moving by vm.moving.collectAsStateWithLifecycle()
    val clock by vm.clock.collectAsStateWithLifecycle()
    val time = rememberTimeFormat(clock, withPeriod = true)

    val tabFocus = remember { FocusRequester() }
    val firstItem = remember { FocusRequester() }
    val chipFocus = remember { FocusRequester() }
    val itemFocus = remember { HashMap<String, FocusRequester>() }
    val focusFor: (String) -> FocusRequester = { k -> itemFocus.getOrPut(k) { FocusRequester() } }
    var confirmClear by remember { mutableStateOf(false) }
    var newList by remember { mutableStateOf(false) }

    // Back from what was opened focuses it again; otherwise the first item (the ring in the design), or the tabs.
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(64)
        val back = vm.opened
        if (back != null && runCatching { focusFor(back).requestFocus() }.isSuccess) return@LaunchedEffect
        if (runCatching { firstItem.requestFocus() }.isFailure) runCatching { tabFocus.requestFocus() }
    }
    // Moving a channel keeps the focus on it as it changes place.
    LaunchedEffect(moving, channels) { moving?.let { runCatching { focusFor("f:$it").requestFocus() } } }

    val count = when (tab) {
        MyTab.CONTINUE -> cont?.size
        MyTab.WATCHLIST -> watch?.size
        MyTab.CHANNELS -> channels?.size
        MyTab.REMINDERS -> reminders?.size
        MyTab.HISTORY -> history?.size
    } ?: 0
    val clearLabel = stringResource(R.string.ml_hint_clear)
    RemoteActions(
        options = listOf(RemoteOption(clearLabel, ColorKey.Yellow, enabled = count > 0 && moving == null) { confirmClear = true }),
        onAction = { a -> if (a is RemoteAction.Tab && moving == null) { vm.moveTab(a.delta); true } else false },
    )
    BackHandler(enabled = moving != null) { vm.drop() }

    MenuShell(
        active = RailDest.MyList,
        backdrop = R.drawable.backdrop_neon,
        dim = .9f,
        hints = listOf(
            Hint(HintKey.Ok, stringResource(if (tab == MyTab.WATCHLIST) R.string.ml_hint_open else R.string.ml_hint_play)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Colour(ColorKey.Blue), stringResource(R.string.ml_remove)),
            Hint(HintKey.Colour(ColorKey.Yellow), clearLabel),
            Hint(HintKey.Pill("◀ ▶"), stringResource(R.string.ml_hint_tab)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        contentStart = Tokens.Space.RailCollapsed,
        solidHints = false,
    ) {
        Column(Modifier.fillMaxSize().padding(start = 28.dp, end = 48.dp, top = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Header(
                tab, cont?.size, watch?.size, favCount, reminders?.size, tabFocus, chipFocus.takeIf { tab == MyTab.CHANNELS },
                onTab = { if (moving == null) vm.setTab(it) },
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    MyTab.CONTINUE -> ContinueTab(cont, firstItem, focusFor, onOpen = { c ->
                        vm.opened = "k:" + c.progress.itemKey
                        onPlay(c.ref, c.progress.season ?: -1, c.progress.episode ?: -1)
                    }, onRemove = vm::removeContinue)
                    MyTab.WATCHLIST -> WatchlistTab(watch, firstItem, focusFor, onOpen = { e ->
                        vm.opened = e.key
                        when (e) {
                            is ListEntry.Title -> onDetails(e.ref)
                            is ListEntry.Programme -> onReplay(e.row.channelKey, e.row.startMs)
                        }
                    }, onRemove = vm::removeFromWatchlist)
                    MyTab.CHANNELS -> ChannelsTab(
                        vm, channels, lists, list, favCount, moving, firstItem, chipFocus, focusFor,
                        onOpen = { c -> vm.opened = "f:" + c.channel.key; onChannel(c.channel.key) },
                        onNewList = { newList = true },
                    )
                    MyTab.REMINDERS -> RemindersTab(reminders, time, firstItem, focusFor, onOpen = { r ->
                        vm.opened = "r:" + r.channelKey + r.startMs
                        onChannel(r.channelKey)
                    }, onRemove = vm::removeReminder)
                    MyTab.HISTORY -> HistoryTab(history, time, firstItem, focusFor, onOpen = { h ->
                        vm.opened = h.key
                        when (val o = h.open) {
                            is HistoryOpen.Channel -> onChannel(o.key)
                            is HistoryOpen.Title -> if (h.finished) onDetails(o.ref) else onPlay(o.ref, o.season, o.episode)
                            is HistoryOpen.Replay -> onReplay(o.key, o.startMs)
                        }
                    }, onRemove = vm::forget)
                }
            }
        }
    }

    if (confirmClear) {
        val listName = lists.firstOrNull { it.id == list }?.name
        val name = when (tab) {
            MyTab.CONTINUE -> stringResource(R.string.ml_tab_continue)
            MyTab.WATCHLIST -> stringResource(R.string.ml_tab_watchlist)
            MyTab.CHANNELS -> listName ?: stringResource(R.string.ml_tab_channels)
            MyTab.REMINDERS -> stringResource(R.string.ml_tab_reminders)
            MyTab.HISTORY -> stringResource(R.string.ml_tab_history)
        }
        val body = when (tab) {
            MyTab.CONTINUE -> R.string.ml_clear_continue
            MyTab.WATCHLIST -> R.string.ml_clear_watchlist
            MyTab.CHANNELS -> if (listName != null) R.string.ml_clear_list else R.string.ml_clear_channels
            MyTab.REMINDERS -> R.string.ml_clear_reminders
            MyTab.HISTORY -> R.string.ml_clear_history
        }
        ConfirmDialog(
            stringResource(R.string.ml_clear_title, name), stringResource(body),
            stringResource(R.string.ml_clear), stringResource(R.string.ml_cancel),
            onConfirm = { confirmClear = false; vm.clearTab(); runCatching { tabFocus.requestFocus() } },
            onDismiss = { confirmClear = false },
        )
    }
    if (newList) NewListDialog(onCreate = { vm.createList(it); newList = false }, onDismiss = { newList = false })
}

// ---- Header: title, tab pills, "Per profile"

@Composable
private fun Header(tab: MyTab, cont: Int?, watch: Int?, fav: Int, rem: Int?, tabFocus: FocusRequester, below: FocusRequester?, onTab: (MyTab) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.nav_mylist), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp))
        Row(
            Modifier.background(ShashaColors.White7, RoundedCornerShape(15.dp)).padding(3.dp).focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            MyTab.entries.forEach { t ->
                val label = stringResource(
                    when (t) {
                        MyTab.CONTINUE -> R.string.ml_tab_continue
                        MyTab.WATCHLIST -> R.string.ml_tab_watchlist
                        MyTab.CHANNELS -> R.string.ml_tab_channels
                        MyTab.REMINDERS -> R.string.ml_tab_reminders
                        MyTab.HISTORY -> R.string.ml_tab_history
                    },
                )
                val n = when (t) {
                    MyTab.CONTINUE -> cont
                    MyTab.WATCHLIST -> watch
                    MyTab.CHANNELS -> fav
                    MyTab.REMINDERS -> rem
                    MyTab.HISTORY -> null
                }
                TabPill(label, n, t == tab, if (t == tab) Modifier.focusRequester(tabFocus).focusProperties { below?.let { down = it } } else Modifier) { onTab(t) }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(stringResource(R.string.ml_per_profile), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
    }
}

@Composable
private fun TabPill(label: String, n: Int?, selected: Boolean, modifier: Modifier, onPick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val fg = if (selected) ShashaColors.Bg else ShashaColors.TextPrimary
    Row(
        modifier.focusRing(interaction, 12.dp)
            .background(if (selected) ShashaColors.TabSelected else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged { if (it.isFocused && !selected) onPick() }
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onPick)
            .semantics(mergeDescendants = true) { this.selected = selected }
            .padding(horizontal = 12.dp, vertical = 5.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, color = fg, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
        if (n != null) Text(n.toString(), color = fg.copy(alpha = .7f), style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.sp))
    }
}

// ---- Tabs

private val gridPadding = PaddingValues(top = 8.dp, bottom = Tokens.Space.HintBarHeight + 8.dp, start = 6.dp, end = 6.dp)

@Composable
private fun Loading(items: List<*>?, empty: Int, emptyBody: Int, content: @Composable () -> Unit) {
    when {
        items == null -> Box(Modifier.fillMaxSize()) // loading: Room answers within a frame or two
        items.isEmpty() -> Box(Modifier.fillMaxSize().padding(bottom = Tokens.Space.HintBarHeight)) { PageMessage(stringResource(empty), stringResource(emptyBody)) }
        else -> content()
    }
}

@Composable
private fun ContinueTab(items: List<ContinueItem>?, first: FocusRequester, focusFor: (String) -> FocusRequester, onOpen: (ContinueItem) -> Unit, onRemove: (ContinueItem) -> Unit) {
    Loading(items, R.string.ml_empty_continue, R.string.ml_empty_continue_body) {
        val remove = stringResource(R.string.ml_remove)
        LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), contentPadding = gridPadding, horizontalArrangement = Arrangement.spacedBy(13.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            items(items.orEmpty(), key = { it.progress.itemKey }) { c ->
                val p = c.progress
                val title = if (p.season != null) "${p.title} S${p.season}·E${p.episode ?: 0}" else p.title
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BoxWithWidth { w ->
                        LandscapeCard(
                            title = "", meta = null, image = p.backdrop ?: p.poster, key = p.titleKey, width = w, height = w * 9f / 16f,
                            onClick = { onOpen(c) },
                            modifier = (if (c == items!!.first()) Modifier.focusRequester(first) else Modifier)
                                .focusRequester(focusFor("k:" + p.itemKey))
                                .remoteOptions(listOf(RemoteOption(remove, ColorKey.Blue) { onRemove(c) })),
                            badge = sourceKindLabel(c.sourceKind).ifEmpty { null }, progress = c.share, radius = 8.dp,
                        )
                    }
                    Column(Modifier.padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp))
                        Text(leftLabel(c.remainingMs), color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
                    }
                }
            }
        }
    }
}

/** Gives a grid cell's width to its content (cards need a fixed size for artwork). */
@Composable
private fun BoxWithWidth(content: @Composable (androidx.compose.ui.unit.Dp) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) { content(maxWidth) }
}

@Composable
private fun WatchlistTab(items: List<ListEntry>?, first: FocusRequester, focusFor: (String) -> FocusRequester, onOpen: (ListEntry) -> Unit, onRemove: (ListEntry) -> Unit) {
    Loading(items, R.string.ml_empty_watchlist, R.string.ml_empty_watchlist_body) {
        val remove = stringResource(R.string.ml_remove)
        val series = stringResource(R.string.ml_series)
        val movie = stringResource(R.string.ml_movie)
        LazyVerticalGrid(GridCells.Fixed(8), Modifier.fillMaxSize(), contentPadding = gridPadding, horizontalArrangement = Arrangement.spacedBy(11.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            items(items.orEmpty(), key = { it.key }) { e ->
                val m = (if (e == items!!.first()) Modifier.focusRequester(first) else Modifier)
                    .focusRequester(focusFor(e.key))
                    .remoteOptions(listOf(RemoteOption(remove, ColorKey.Blue) { onRemove(e) }))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BoxWithWidth { w ->
                        when (e) {
                            is ListEntry.Title -> PosterCard(e.row.title, e.row.poster, e.row.titleKey, { onOpen(e) }, m.fillMaxWidth(), width = w)
                            is ListEntry.Programme -> ProgrammePoster(e, { onOpen(e) }, m)
                        }
                    }
                    val kind = when (e) {
                        is ListEntry.Title -> if (e.row.type == "SERIES") series else movie
                        is ListEntry.Programme -> stringResource(R.string.ml_saved_programme, DisplayNames.channel(e.row.channelName).text)
                    }
                    Text(kind, color = ShashaColors.TextCardMeta, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp))
                }
            }
        }
    }
}

/** A programme saved from Catch-up: no poster, so its title on a toned 2:3 card. */
@Composable
private fun ProgrammePoster(e: ListEntry.Programme, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.fillMaxWidth().aspectRatio(2f / 3f).focusRing(interaction, 7.dp, scale = 1.04f)
            .background(ShashaColors.White9, RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = e.row.title }
            .padding(7.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(e.row.title, color = ShashaColors.TextPrimary, maxLines = 4, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.5.sp, lineHeight = 9.5.sp))
    }
}

@Composable
private fun ChannelsTab(
    vm: MyListViewModel,
    items: List<FavouriteChannel>?,
    lists: List<FavouriteListRow>,
    list: Long?,
    favCount: Int,
    moving: String?,
    first: FocusRequester,
    chipFocus: FocusRequester,
    focusFor: (String) -> FocusRequester,
    onOpen: (FavouriteChannel) -> Unit,
    onNewList: () -> Unit,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(stringResource(R.string.ml_lists), color = ShashaColors.TextSecondary, modifier = Modifier.padding(end = 2.dp), style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp), contentPadding = PaddingValues(3.dp)) {
                item(key = "all") { ListChip(stringResource(R.string.ml_all_favourites, favCount), list == null, if (list == null) Modifier.focusRequester(chipFocus) else Modifier) { vm.pickList(null) } }
                items(lists, key = { it.id }) { l ->
                    val deleteLabel = stringResource(R.string.ml_delete_list, l.name)
                    ListChip(stringResource(R.string.ml_list_count, l.name, l.count), list == l.id, (if (list == l.id) Modifier.focusRequester(chipFocus) else Modifier).remoteOptions(listOf(RemoteOption(deleteLabel) { vm.deleteList(l.id) }))) { vm.pickList(l.id) }
                }
                item(key = "new") { ListChip(stringResource(R.string.ml_new_list), false, onClick = onNewList) }
            }
        }
        val emptyTitle = if (list == null) R.string.ml_empty_channels else R.string.ml_empty_list
        val emptyBody = if (list == null) R.string.ml_empty_channels_body else R.string.ml_empty_list_body
        Box(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            Loading(items, emptyTitle, emptyBody) {
                val removeLabel = stringResource(R.string.ml_remove)
                val moveLabel = stringResource(R.string.ml_move)
                LazyVerticalGrid(
                    GridCells.Fixed(4),
                    Modifier.fillMaxWidth().onPreviewKeyEvent { ev ->
                        if (moving == null || ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val delta = when (ev.key) {
                            Key.DirectionLeft -> if (rtl) 1 else -1
                            Key.DirectionRight -> if (rtl) -1 else 1
                            Key.DirectionUp -> -4
                            Key.DirectionDown -> 4
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { vm.drop(); return@onPreviewKeyEvent true }
                            else -> return@onPreviewKeyEvent false
                        }
                        vm.moveBy(delta); true
                    },
                    contentPadding = PaddingValues(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    items(items.orEmpty(), key = { it.channel.key }) { c ->
                        val inLists by remember(c.channel.key) { vm.listsOf(c.channel.key) }.collectAsStateWithLifecycle(emptyList())
                        val listOptions = lists.map { l ->
                            val on = l.id in inLists
                            RemoteOption(stringResourceFor(on, l.name)) { vm.toggleInList(l.id, c.channel.key, !on) }
                        }
                        val options = listOf(
                            RemoteOption(moveLabel) { vm.startMove(c.channel.key) },
                            RemoteOption(removeLabel, ColorKey.Blue) { vm.removeChannel(c.channel.key) },
                        ) + listOptions
                        val position = items!!.indexOf(c) + 1
                        ChannelCard(
                            c, position, moving == c.channel.key,
                            onClick = { onOpen(c) },
                            modifier = (if (position == 1) Modifier.focusRequester(first) else Modifier)
                                .focusRequester(focusFor("f:" + c.channel.key))
                                .focusProperties { if (position <= 4) up = chipFocus }
                                .then(if (moving == null) Modifier.remoteOptions(options) else Modifier),
                        )
                    }
                }
            }
        }
        val help = moving?.let { key -> items?.firstOrNull { it.channel.key == key }?.channel?.name }
            ?.let { stringResource(R.string.ml_moving, DisplayNames.channel(it).text) }
            ?: stringResource(R.string.ml_move_help)
        if (!items.isNullOrEmpty()) Text(help, color = if (moving != null) ShashaColors.Accent else ShashaColors.TextMuted, modifier = Modifier.padding(bottom = Tokens.Space.HintBarHeight), style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
    }
}

@Composable
private fun stringResourceFor(inList: Boolean, name: String) =
    if (inList) stringResource(R.string.ml_remove_from, name) else stringResource(R.string.ml_add_to, name)

@Composable
private fun ListChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.focusRing(interaction, 10.dp)
            .background(if (selected) ShashaColors.ListChipSelected else ShashaColors.White10, RoundedCornerShape(10.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 9.dp, vertical = 4.5.dp),
    ) {
        Text(text, color = if (selected) ShashaColors.Bg else ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold, fontSize = 7.5.sp))
    }
}

@Composable
private fun ChannelCard(c: FavouriteChannel, position: Int, lifted: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val name = remember(c.channel.name) { DisplayNames.channel(c.channel.name).text }
    Row(
        modifier.focusRing(interaction, 8.dp, scale = if (lifted) 1.06f else 1.02f)
            .background(if (lifted) ShashaColors.White14 else ShashaColors.White7, RoundedCornerShape(8.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = listOfNotNull("$position", name, c.onNow).joinToString(", ") }
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(position.toString(), color = ShashaColors.TextMuted, modifier = Modifier.width(15.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
        ChannelLogo(c.channel, 30.dp, 7.dp, 7.5.sp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp))
            c.onNow?.let { Text(it, color = ShashaColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp)) }
        }
    }
}

@Composable
private fun RemindersTab(items: List<ReminderEntity>?, time: (Long) -> String, first: FocusRequester, focusFor: (String) -> FocusRequester, onOpen: (ReminderEntity) -> Unit, onRemove: (ReminderEntity) -> Unit) {
    Loading(items, R.string.ml_empty_reminders, R.string.ml_empty_reminders_body) {
        val remove = stringResource(R.string.ml_remove)
        val today = LocalDate.now()
        LazyColumn(Modifier.widthIn(max = 650.dp).fillMaxSize(), contentPadding = gridPadding, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(items.orEmpty(), key = { it.channelKey + it.startMs }) { r ->
                val day = dayLabel(r.startMs, today, future = true)
                val channel = DisplayNames.channel(r.channelName).text
                val interaction = remember { MutableInteractionSource() }
                Row(
                    (if (r == items!!.first()) Modifier.focusRequester(first) else Modifier)
                        .focusRequester(focusFor("r:" + r.channelKey + r.startMs))
                        .remoteOptions(listOf(RemoteOption(remove, ColorKey.Blue) { onRemove(r) }))
                        .fillMaxWidth().focusRing(interaction, 8.dp)
                        .background(ShashaColors.White7, RoundedCornerShape(8.dp))
                        .clickable(interaction, indication = null, role = Role.Button) { onOpen(r) }
                        .semantics(mergeDescendants = true) { contentDescription = listOf(day, time(r.startMs), r.title, channel).joinToString(", ") }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.width(60.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(time(r.startMs), color = ShashaColors.Accent, maxLines = 1, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp))
                        Text(day, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(r.title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp))
                        Text(channel, color = ShashaColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
                    }
                    Text(stringResource(R.string.ml_notify_only), color = ShashaColors.TextPrimary, modifier = Modifier.background(ShashaColors.White14, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 3.5.dp), style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
                    ShashaButton(remove, { onRemove(r) }, kind = ButtonKind.Secondary, padding = PaddingValues(horizontal = 8.dp, vertical = 4.5.dp), fontSize = 7.5f, radius = 5.dp)
                }
            }
        }
    }
}

@Composable
private fun HistoryTab(items: List<HistoryEntry>?, time: (Long) -> String, first: FocusRequester, focusFor: (String) -> FocusRequester, onOpen: (HistoryEntry) -> Unit, onRemove: (HistoryEntry) -> Unit) {
    Loading(items, R.string.ml_empty_history, R.string.ml_empty_history_body) {
        val remove = stringResource(R.string.ml_remove)
        val today = LocalDate.now()
        val liveLabel = stringResource(R.string.ml_live_channel)
        val catchup = stringResource(R.string.ml_catchup)
        LazyColumn(Modifier.widthIn(max = 650.dp).fillMaxSize(), contentPadding = gridPadding, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(items.orEmpty(), key = { it.key }) { h ->
                val day = dayOf(h.atMs)
                val whenText = when (day) {
                    today -> stringResource(R.string.ml_today_at, time(h.atMs))
                    else -> dayLabel(h.atMs, today, future = false)
                }
                val dot = when (h.kind) {
                    HistoryKind.LIVE -> ShashaColors.Live
                    HistoryKind.VOD -> ShashaColors.Accent
                    HistoryKind.STREMIO -> ShashaColors.NewEpisode
                    HistoryKind.CATCHUP -> ShashaColors.Success
                }
                val source = when (h.sourceKind) {
                    SourceKind.XTREAM -> "Xtream VOD"
                    SourceKind.M3U -> "M3U VOD"
                    SourceKind.STREMIO_ADDON -> "Stremio"
                    else -> "VOD"
                }
                val detail = when (h.kind) {
                    HistoryKind.LIVE -> liveLabel
                    HistoryKind.CATCHUP -> catchup
                    else -> if (h.finished) stringResource(R.string.ml_finished, source) else stringResource(R.string.ml_percent, source, ((h.share ?: 0f) * 100).toInt())
                }
                val interaction = remember { MutableInteractionSource() }
                Row(
                    (if (h == items!!.first()) Modifier.focusRequester(first) else Modifier)
                        .focusRequester(focusFor(h.key))
                        .remoteOptions(listOf(RemoteOption(remove, ColorKey.Blue) { onRemove(h) }))
                        .fillMaxWidth().focusRing(interaction, 7.dp)
                        .background(ShashaColors.White7, RoundedCornerShape(7.dp))
                        .clickable(interaction, indication = null, role = Role.Button) { onOpen(h) }
                        .semantics(mergeDescendants = true) { contentDescription = listOf(whenText, h.title, detail).joinToString(", ") }
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Text(whenText, color = ShashaColors.TextMuted, modifier = Modifier.width(55.dp), maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
                    Box(Modifier.size(6.dp).background(dot, CircleShape))
                    Text(h.title, color = ShashaColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp))
                    Text(detail, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
                }
            }
        }
    }
}

@Composable
private fun NewListDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    DialogFrame(onDismiss, width = 280.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.ml_new_list_title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp))
            val field = remember { FocusRequester() }
            TvTextField(
                name, { name = it.take(30) }, stringResource(R.string.ml_new_list_label), Modifier.fillMaxWidth().focusRequester(field),
                placeholder = stringResource(R.string.ml_new_list_hint), keyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
            )
            LaunchedEffect(Unit) { kotlinx.coroutines.delay(32); runCatching { field.requestFocus() } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShashaButton(stringResource(R.string.ml_create), { onCreate(name) }, kind = ButtonKind.Primary, enabled = name.isNotBlank(), padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), fontSize = 8.5f, radius = 6.dp)
                ShashaButton(stringResource(R.string.ml_cancel), onDismiss, padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), fontSize = 8.5f, radius = 6.dp)
            }
        }
    }
}

// ---- Dates

private fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

/** "Today", "Tomorrow" / "Yesterday", or a short date ("Fri 27 Nov") in the app's language. */
@Composable
private fun dayLabel(ms: Long, today: LocalDate, future: Boolean): String {
    val d = dayOf(ms)
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    return when {
        d == today -> stringResource(R.string.ml_today)
        future && d == today.plusDays(1) -> stringResource(R.string.ml_tomorrow)
        !future && d == today.minusDays(1) -> stringResource(R.string.ml_yesterday)
        else -> remember(d, locale) { d.format(DateTimeFormatter.ofPattern("EEE d MMM", locale)) }
    }
}

