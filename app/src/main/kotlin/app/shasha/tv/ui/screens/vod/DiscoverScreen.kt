package app.shasha.tv.ui.screens.vod

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.model.VodType
import app.shasha.tv.R
import app.shasha.tv.data.CatalogRef
import app.shasha.tv.data.TitleRef
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.platform.RemoteAction
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.MenuShell
import app.shasha.tv.ui.components.PlaceholderArt
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.VodArt
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.Tokens

private const val FEATURED = 5

/** 03-02 Discover: addon catalogs as chips, a featured hero, then rows of 16:9 cards. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DiscoverScreen(
    vm: DiscoverViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onPlay: (TitleRef) -> Unit,
    onDetails: (TitleRef) -> Unit,
    onGetAddons: () -> Unit,
    onSearch: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { vm.refreshIfChanged(); onPauseOrDispose {} }
    val counts by vm.streamCounts.collectAsStateWithLifecycle()
    val listKeys by vm.listKeys.collectAsStateWithLifecycle()

    val selected = state.catalogs.getOrNull(state.selected)
    val featured = selected?.let { c -> state.rows[c.id]?.items.orEmpty().take(FEATURED).map { DiscoverItem(c, it) } }.orEmpty()
    // The selected catalog's row comes first.
    val ordered = selected?.let { s -> listOf(s) + state.catalogs.filter { it.id != s.id } }.orEmpty()
    var focusedId by rememberSaveable { mutableStateOf<String?>(null) }
    var focusedFromFeatured by rememberSaveable { mutableStateOf(true) }
    val all = remember(state.rows, state.catalogs) { state.catalogs.flatMap { c -> state.rows[c.id]?.items.orEmpty().map { DiscoverItem(c, it) } } }
    val hero = all.firstOrNull { "${it.catalog.id}|${it.meta.id}" == focusedId } ?: featured.firstOrNull()
    LaunchedEffect(hero?.ref?.key) { hero?.let(vm::focus) }
    val playButton = remember { FocusRequester() }
    // OK says "Play best stream" only while Play has focus.
    var playFocused by remember { mutableStateOf(false) }

    val addLabel = stringResource(R.string.vod_add_to_list)
    val removeLabel = stringResource(R.string.vod_remove_from_list)
    val searchLabel = stringResource(R.string.discover_hint_search)
    fun options(item: DiscoverItem) = listOf(
        RemoteOption(if (item.ref.key in listKeys) removeLabel else addLabel, colorKey = ColorKey.Blue) { vm.toggleList(item) },
    )
    RemoteActions(
        options = listOfNotNull(
            hero?.let { h -> RemoteOption(if (h.ref.key in listKeys) removeLabel else addLabel, colorKey = ColorKey.Blue) { vm.toggleList(h) } },
            RemoteOption(searchLabel, colorKey = ColorKey.Yellow, onSelect = onSearch),
            RemoteOption(stringResource(R.string.discover_next_catalog)) { vm.select(state.selected + 1); focusedId = null },
            RemoteOption(stringResource(R.string.discover_get_addons), onSelect = onGetAddons),
        ),
        onAction = { a ->
            when (a) {
                is RemoteAction.Tab -> { vm.select(state.selected + a.delta); focusedId = null; true }
                RemoteAction.Search -> { onSearch(); true }
                else -> false
            }
        },
    )

    MenuShell(
        active = RailDest.Discover,
        backdrop = PlaceholderArt.backdropFor("discover"),
        hints = listOf(
            Hint(HintKey.Ok, stringResource(if (playFocused) R.string.discover_hint_play else R.string.hint_select)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Colour(ColorKey.Blue), addLabel),
            Hint(HintKey.Mic, searchLabel),
            Hint(HintKey.Pill("◀ ▶"), stringResource(R.string.discover_hint_switch)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        background = {
            Crossfade(hero?.ref?.key, animationSpec = tween(Tokens.Motion.BackdropFadeMs), label = "discover-backdrop") { key ->
                val h = all.firstOrNull { it.ref.key == key }
                VodArt(h?.meta?.background, key ?: "discover", poster = false, 960.dp, 540.dp, Modifier.fillMaxSize())
            }
            HeroScrims()
        },
        solidHints = false,
    ) {
        when {
            state.loading -> Unit
            state.catalogs.isEmpty() -> PageMessage(
                stringResource(R.string.discover_empty), stringResource(R.string.discover_empty_body),
                stringResource(R.string.discover_connect), onGetAddons,
            )
            else -> Column(Modifier.fillMaxSize().padding(top = 24.dp).padding(end = 48.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Catalog chips (LB/RB switch).
                // Padded by the focus ring's reach (and shifted back) so the first and last chips' rings aren't clipped.
                LazyRow(
                    Modifier.offset(x = (-6).dp).focusRestorer(),
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    itemsIndexed(state.catalogs, key = { _, c -> c.id }) { i, c ->
                        CatalogChip("${c.addon.name} · ${catalogName(c, state.catalogs)}", i == state.selected) { vm.select(i); focusedId = null }
                    }
                    item(key = "more") { CatalogChip(stringResource(R.string.discover_get_addons), false, onGetAddons) }
                }
                Column(Modifier.padding(top = 4.dp).height(200.dp).fillMaxWidth(), verticalArrangement = Arrangement.Bottom) {
                    if (hero != null) DiscoverHero(hero, counts[hero.ref.key], hero.ref.key in listKeys, featured.any { it.meta.id == hero.meta.id } && focusedFromFeatured, selected?.let { "${it.addon.name} · ${catalogName(it, state.catalogs)}" }, playButton, { playFocused = it }, onPlay, onDetails) { vm.toggleList(hero) }
                    else if (state.rows[selected?.id]?.loading != false) Text(stringResource(R.string.discover_loading), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
                    else Text(stringResource(R.string.discover_catalog_failed), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    featured.forEachIndexed { i, f ->
                        Dot(i + 1, hero?.meta?.id == f.meta.id) { focusedId = "${f.catalog.id}|${f.meta.id}"; focusedFromFeatured = true }
                    }
                    Spacer(Modifier.width(280.dp))
                }
                LazyColumn(
                    Modifier.weight(1f).focusRestorer(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    ordered.forEach { c ->
                        val row = state.rows[c.id] ?: return@forEach
                        if (row.items.isEmpty() && !row.loading) return@forEach
                        item(key = c.id) {
                            CatalogRowView(c, catalogName(c, state.catalogs), row, onFocus = { item -> focusedId = "${item.catalog.id}|${item.meta.id}"; focusedFromFeatured = false }, onOpen = { onDetails(it.ref) }, options = ::options, onEnd = { vm.loadMore(c) })
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(hero != null) { if (hero != null) { kotlinx.coroutines.delay(48); runCatching { playButton.requestFocus() } } }
}

@Composable
private fun CatalogChip(text: String, on: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Text(
        text, color = if (on) ShashaColors.ButtonPrimaryFg else ShashaColors.TextPrimary, maxLines = 1,
        style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.sp),
        modifier = Modifier.focusRing(interaction, 12.dp)
            .background(if (on) ShashaColors.ButtonPrimaryBg else ShashaColors.CatalogChipOff, RoundedCornerShape(12.dp))
            .border(0.5.dp, ShashaColors.SearchPillBorder, RoundedCornerShape(12.dp))
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { selected = on }
            .padding(horizontal = 10.dp, vertical = 5.5.dp),
    )
}

@Composable
private fun Dot(n: Int, on: Boolean, onFocus: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocus() }
    val label = stringResource(R.string.discover_featured_n, n)
    Box(
        Modifier.padding(horizontal = 3.dp).size(if (on) 18.dp else 5.dp, 5.dp).focusRing(interaction, 2.5.dp)
            .background(if (on) ShashaColors.TextPrimary else ShashaColors.DotOff, RoundedCornerShape(2.5.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onFocus)
            .semantics { contentDescription = label },
    )
}

@Composable
private fun DiscoverHero(
    item: DiscoverItem,
    streams: Int?,
    inList: Boolean,
    featured: Boolean,
    catalog: String?,
    playButton: FocusRequester,
    onPlayFocus: (Boolean) -> Unit,
    onPlay: (TitleRef) -> Unit,
    onDetails: (TitleRef) -> Unit,
    onToggleList: () -> Unit,
) {
    Column(Modifier.width(450.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val kicker = if (featured && catalog != null) stringResource(R.string.discover_featured, catalog) else stringResource(R.string.discover_selected)
        Kicker(kicker, ShashaColors.TextPrimary, dot = false)
        HeroTitle(item.meta.name, size = 38.sp)
        MetaChips(
            listOfNotNull(
                item.year?.toString(), item.meta.genres.firstOrNull(),
                stringResource(if (item.type == VodType.SERIES) R.string.vod_series else R.string.vod_movie),
                streams?.let { androidx.compose.ui.res.pluralStringResource(R.plurals.discover_streams, it, it) },
            ),
        )
        Synopsis(item.meta.description, maxLines = 2, fontSize = 10.sp)
        // The count arrives after the hero: if it turns out to be none while Play has focus, move to Details.
        var playFocused by remember { mutableStateOf(false) }
        LaunchedEffect(item.ref.key, streams) { if (streams == 0 && playFocused) runCatching { playButton.requestFocus() } }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            app.shasha.tv.ui.components.ShashaButton(
                // With no stream found, Play only explains that; the screen starts on Details & streams instead.
                stringResource(R.string.vod_play), { onPlay(item.ref) },
                (if (streams == 0) Modifier else Modifier.focusRequester(playButton)).onFocusChanged { playFocused = it.isFocused; onPlayFocus(it.isFocused) },
                kind = app.shasha.tv.ui.components.ButtonKind.Primary, padding = PaddingValues(horizontal = 17.dp, vertical = 7.5.dp), fontSize = 9.5f, radius = 6.dp,
            )
            app.shasha.tv.ui.components.ShashaButton(
                stringResource(R.string.discover_details_streams), { onDetails(item.ref) }, if (streams == 0) Modifier.focusRequester(playButton) else Modifier,
                kind = app.shasha.tv.ui.components.ButtonKind.Dark, padding = PaddingValues(horizontal = 14.dp, vertical = 7.5.dp), fontSize = 9.5f, radius = 6.dp,
            )
            app.shasha.tv.ui.components.ShashaButton(
                stringResource(if (inList) R.string.discover_in_list else R.string.discover_add_list), onToggleList,
                kind = app.shasha.tv.ui.components.ButtonKind.Dark, padding = PaddingValues(horizontal = 12.dp, vertical = 7.5.dp), fontSize = 9.5f, radius = 6.dp,
            )
        }
    }
}

@Composable
private fun CatalogRowView(
    c: CatalogRef,
    title: String,
    row: CatalogRow,
    onFocus: (DiscoverItem) -> Unit,
    onOpen: (DiscoverItem) -> Unit,
    options: (DiscoverItem) -> List<RemoteOption>,
    onEnd: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp))
            Text(c.addon.name, color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
        }
        val list = rememberLazyListState()
        @OptIn(ExperimentalComposeUiApi::class)
        LazyRow(Modifier.focusRestorer(), state = list, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(row.items, key = { _, m -> m.id }) { i, m ->
                val item = DiscoverItem(c, m)
                LandscapeCard(
                    title = m.name,
                    meta = listOfNotNull(m.genres.firstOrNull(), item.year?.toString()).joinToString(" · ").ifEmpty { null },
                    image = m.background ?: m.poster,
                    key = item.ref.key,
                    width = 150.dp, height = 84.5.dp,
                    onClick = { onOpen(item) },
                    onFocused = { onFocus(item); if (i >= row.items.size - 6) onEnd() },
                    modifier = Modifier.remoteOptions(options(item)),
                )
            }
        }
    }
}

/** A catalog's name, with "Movies" or "Series" added when the addon has another catalog of that name (Cinemeta's two "Popular"). */
@Composable
private fun catalogName(c: CatalogRef, all: List<CatalogRef>): String {
    val twin = all.any { it.id != c.id && it.addon.sourceId == c.addon.sourceId && it.catalog.name.equals(c.catalog.name, ignoreCase = true) }
    if (!twin) return c.catalog.name
    val type = when (c.vodType) { VodType.SERIES -> stringResource(R.string.nav_series); VodType.MOVIE -> stringResource(R.string.nav_movies); null -> c.catalog.type }
    return "${c.catalog.name} · $type"
}
