package app.shasha.tv.ui.screens.vod

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.model.VodType
import app.shasha.core.service.LibraryCategory
import app.shasha.core.service.LibraryQuery
import app.shasha.core.service.LibrarySort
import app.shasha.core.service.QualityFilter
import app.shasha.core.service.YearFilter
import app.shasha.tv.R
import app.shasha.tv.data.LibraryItem
import app.shasha.tv.data.TitleRef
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
import app.shasha.tv.ui.components.VodArt
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val COLUMNS = 7

private enum class Picker { Source, Genre, Year, Quality, Sort }

/** 03-03 Movies & series. [type] picks the tab; the other tab is the other rail destination. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BrowseScreen(
    vm: BrowseViewModel,
    type: VodType,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onPlay: (TitleRef) -> Unit,
    onDetails: (TitleRef) -> Unit,
    onSearch: () -> Unit,
) {
    LaunchedEffect(type) { vm.start(type) }
    val state by vm.state.collectAsStateWithLifecycle()
    val listKeys by vm.listKeys.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val f = state.filter
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    val cellFocus = remember { mutableStateMapOf<Int, FocusRequester>() }
    var focusedIndex by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    val selected = vm.itemAt(focusedIndex.coerceIn(0, (state.total - 1).coerceAtLeast(0))).takeIf { state.total > 0 }
    val dest = if (type == VodType.SERIES) RailDest.Series else RailDest.Movies

    fun page(delta: Int) {
        if (state.total == 0) return
        val target = (focusedIndex + delta * COLUMNS * 3).coerceIn(0, state.total - 1)
        scope.launch {
            grid.scrollToItem((target / COLUMNS) * COLUMNS)
            delay(32)
            runCatching { cellFocus[target]?.requestFocus() }
        }
    }

    // First focus: the grid's poster (03-03), or the one focused before Details.
    LaunchedEffect(state.total > 0) {
        if (state.total > 0) {
            val target = focusedIndex.coerceIn(0, state.total - 1)
            repeat(10) { if (runCatching { cellFocus[target]?.requestFocus() }.getOrNull() != null) return@LaunchedEffect; delay(50) }
        }
    }

    val addLabel = stringResource(R.string.vod_add_to_list)
    val removeLabel = stringResource(R.string.vod_remove_from_list)
    val searchLabel = stringResource(R.string.hint_search)
    val pickerLabels = mapOf(
        Picker.Source to stringResource(R.string.browse_source), Picker.Genre to stringResource(R.string.browse_genre),
        Picker.Year to stringResource(R.string.browse_year), Picker.Quality to stringResource(R.string.browse_quality),
        Picker.Sort to stringResource(R.string.browse_sort),
    )
    val filterOptions = Picker.entries.map { p -> RemoteOption(stringResource(R.string.browse_filter_by, pickerLabels.getValue(p))) { picker = p } }
    val detailsLabel = stringResource(R.string.vod_details)
    fun itemOptions(item: LibraryItem) = listOf(
        RemoteOption(if (item.ref.key in listKeys) removeLabel else addLabel, colorKey = ColorKey.Blue) { vm.toggleList(item) },
        RemoteOption(detailsLabel) { onDetails(item.ref) },
    ) + filterOptions
    RemoteActions(
        options = filterOptions + RemoteOption(searchLabel, colorKey = ColorKey.Yellow, onSelect = onSearch),
        onAction = { a ->
            when (a) {
                is RemoteAction.Channel -> { page(-a.delta); true }
                RemoteAction.Search -> { onSearch(); true }
                else -> false
            }
        },
    )

    MenuShell(
        active = dest,
        backdrop = PlaceholderArt.backdropFor(dest.name),
        hints = listOf(
            Hint(HintKey.Ok, stringResource(R.string.hint_open)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Colour(ColorKey.Blue), addLabel),
            Hint(HintKey.Mic, searchLabel),
            Hint(HintKey.Pill("Hold OK"), stringResource(R.string.browse_hint_filters)),
            Hint(HintKey.Pill("CH ±"), stringResource(R.string.browse_hint_page)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        background = {
            VodArt(selected?.backdrop, selected?.ref?.key ?: dest.name, poster = false, 960.dp, 540.dp, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to ShashaColors.LibraryScrim, 1f to ShashaColors.LibraryScrimEnd)))
        },
        contentStart = 76.dp,
        solidHints = false,
    ) {
        Column(Modifier.fillMaxSize().padding(top = 24.dp, end = 48.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            // Tabs, filter chips, count.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.background(ShashaColors.TabsBg, RoundedCornerShape(15.dp)).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    TabPill(stringResource(R.string.nav_movies), type == VodType.MOVIE) { if (type != VodType.MOVIE) onNavigate(RailDest.Movies) }
                    TabPill(stringResource(R.string.nav_series), type == VodType.SERIES) { if (type != VodType.SERIES) onNavigate(RailDest.Series) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    val any = stringResource(R.string.browse_any)
                    FilterChip(pickerLabels.getValue(Picker.Source), f.sourceId?.let { id -> state.facets.sources.firstOrNull { it.first == id }?.second } ?: stringResource(R.string.browse_all)) { picker = Picker.Source }
                    FilterChip(pickerLabels.getValue(Picker.Genre), f.genre ?: any) { picker = Picker.Genre }
                    FilterChip(pickerLabels.getValue(Picker.Year), yearLabel(f.year) ?: any) { picker = Picker.Year }
                    FilterChip(pickerLabels.getValue(Picker.Quality), qualityFilterLabel(f.quality) ?: any) { picker = Picker.Quality }
                    FilterChip(pickerLabels.getValue(Picker.Sort), sortLabel(f.sort)) { picker = Picker.Sort }
                }
                Spacer(Modifier.weight(1f))
                if (!state.loading) Text(androidx.compose.ui.res.pluralStringResource(R.plurals.browse_titles, state.total, state.total), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
            }
            PreviewStrip(selected, onPlay, onDetails)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                LazyColumn(Modifier.width(135.dp).fillMaxHeight().focusRestorer(), verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                    items(state.categories, key = { it.category.toString() }) { c ->
                        CategoryRow(categoryLabel(c.category, type), c.count, c.category == f.category) { vm.setCategory(c.category); focusedIndex = 0; scope.launch { grid.scrollToItem(0) } }
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when {
                        state.loading && state.pages.isEmpty() -> Text(stringResource(R.string.browse_loading), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp), modifier = Modifier.align(Alignment.Center))
                        state.total == 0 -> PageMessage(
                            stringResource(if (f == app.shasha.core.service.LibraryFilter(type)) R.string.browse_empty else R.string.browse_empty_filtered),
                            stringResource(if (f == app.shasha.core.service.LibraryFilter(type)) R.string.browse_empty_body else R.string.browse_empty_filtered_body),
                        )
                        else -> LazyVerticalGrid(
                            GridCells.Fixed(COLUMNS),
                            Modifier.fillMaxSize().focusRestorer(),
                            state = grid,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(11.dp),
                            contentPadding = PaddingValues(top = 2.dp, bottom = 20.dp),
                        ) {
                            items(state.total, key = { i -> "${state.generation}:$i" }) { i ->
                                val requester = remember { FocusRequester() }
                                DisposableEffect(i) { cellFocus[i] = requester; onDispose { cellFocus.remove(i) } }
                                val item = vm.itemAt(i)
                                if (item == null) {
                                    Box(Modifier.aspectRatio(2f / 3f).clip(RoundedCornerShape(7.dp)).background(ShashaColors.PosterLoading))
                                } else {
                                    PosterCard(
                                        item.title, item.poster, item.ref.key,
                                        onClick = { onDetails(item.ref) },
                                        modifier = Modifier.focusRequester(requester).remoteOptions(itemOptions(item)),
                                        badge = LibraryQuery.badge(item.quality, item.addedAt, System.currentTimeMillis()),
                                        progress = progress[item.ref.key],
                                        onFocused = { focusedIndex = i },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        picker?.let { p ->
            val (choices, current) = pickerChoices(p, state)
            ChoicePanel(pickerLabels.getValue(p), choices.map { it.first }, current, onPick = { i ->
                val v = choices[i].second
                when (p) {
                    Picker.Source -> vm.setSource(v as String?)
                    Picker.Genre -> vm.setGenre(v as String?)
                    Picker.Year -> vm.setYear(v as YearFilter)
                    Picker.Quality -> vm.setQuality(v as QualityFilter)
                    Picker.Sort -> vm.setSort(v as LibrarySort)
                }
                focusedIndex = 0
                scope.launch { grid.scrollToItem(0) }
                picker = null
            }, onClose = { picker = null })
        }
    }
}

private data class Choices(val list: List<Pair<String, Any?>>, val current: Int)

@Composable
private fun pickerChoices(p: Picker, state: BrowseUiState): Choices {
    val f = state.filter
    val any = stringResource(R.string.browse_any)
    return when (p) {
        Picker.Source -> {
            val list = listOf<Pair<String, Any?>>(stringResource(R.string.browse_all) to null) + state.facets.sources.map { it.second to it.first }
            Choices(list, list.indexOfFirst { it.second == f.sourceId }.coerceAtLeast(0))
        }
        Picker.Genre -> {
            val list = listOf<Pair<String, Any?>>(any to null) + state.facets.genres.map { it to it }
            Choices(list, list.indexOfFirst { it.second == f.genre }.coerceAtLeast(0))
        }
        Picker.Year -> {
            val list = YearFilter.entries.map { (yearLabel(it) ?: any) to it }
            Choices(list, YearFilter.entries.indexOf(f.year))
        }
        Picker.Quality -> {
            val list = QualityFilter.entries.map { (qualityFilterLabel(it) ?: any) to it }
            Choices(list, QualityFilter.entries.indexOf(f.quality))
        }
        Picker.Sort -> {
            val list = LibrarySort.entries.map { sortLabel(it) to it }
            Choices(list, LibrarySort.entries.indexOf(f.sort))
        }
    }
}

@Composable
private fun yearLabel(y: YearFilter): String? = when (y) {
    YearFilter.ANY -> null
    YearFilter.OLDER -> stringResource(R.string.browse_year_older)
    else -> "${y.from}s"
}

@Composable
private fun qualityFilterLabel(q: QualityFilter): String? = when (q) {
    QualityFilter.ANY -> null
    QualityFilter.UHD -> "4K"
    QualityFilter.FHD -> stringResource(R.string.browse_quality_1080)
    QualityFilter.HD -> stringResource(R.string.browse_quality_720)
}

@Composable
private fun sortLabel(s: LibrarySort): String = stringResource(
    when (s) {
        LibrarySort.RECENTLY_ADDED -> R.string.browse_sort_recent
        LibrarySort.TITLE -> R.string.browse_sort_title
        LibrarySort.YEAR -> R.string.browse_sort_year
        LibrarySort.RATING -> R.string.browse_sort_rating
    },
)

@Composable
private fun categoryLabel(c: LibraryCategory, type: VodType): String = when (c) {
    LibraryCategory.All -> stringResource(if (type == VodType.SERIES) R.string.browse_all_series else R.string.browse_all_movies)
    LibraryCategory.RecentlyAdded -> stringResource(if (type == VodType.SERIES) R.string.browse_new_episodes else R.string.browse_recently_added)
    LibraryCategory.UhdHdr -> stringResource(R.string.browse_4k_hdr)
    is LibraryCategory.Group -> c.name
}

@Composable
private fun TabPill(text: String, on: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Text(
        text, color = if (on) ShashaColors.ButtonPrimaryFg else ShashaColors.TextPrimary,
        style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
        modifier = Modifier.focusRing(interaction, 12.dp)
            .background(if (on) ShashaColors.ButtonPrimaryBg else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { selected = on }
            .padding(horizontal = 15.dp, vertical = 6.dp),
    )
}

@Composable
private fun FilterChip(key: String, value: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.focusRing(interaction, 6.dp).background(ShashaColors.TabsBg, RoundedCornerShape(6.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$key: $value" }
            .padding(horizontal = 9.dp, vertical = 5.5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(key, color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
        Text(value, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.sp))
        Text("⌄", color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
    }
}

@Composable
private fun CategoryRow(label: String, count: Int, on: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().focusRing(interaction, 5.5.dp)
            .background(if (on) ShashaColors.CategoryOn else Color.Transparent, RoundedCornerShape(5.5.dp))
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics(mergeDescendants = true) { selected = on }
            .padding(horizontal = 8.dp, vertical = 5.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label, color = if (on) ShashaColors.Accent else ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, fontSize = 8.5.sp),
            modifier = Modifier.weight(1f),
        )
        Text(count.toString(), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
    }
}

/** The 200 px strip above the grid: the focused title with Play and Details. */
@Composable
private fun PreviewStrip(item: LibraryItem?, onPlay: (TitleRef) -> Unit, onDetails: (TitleRef) -> Unit) {
    Box(Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(11.dp))) {
        VodArt(item?.backdrop ?: item?.poster, item?.ref?.key ?: "browse", poster = false, 836.dp, 100.dp, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to ShashaColors.HeroScrimLeft, 0.55f to ShashaColors.StripScrimMid, 1f to ShashaColors.HeroScrimFade)))
        if (item != null) {
            Row(Modifier.fillMaxSize().padding(horizontal = 15.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(listOfNotNull(item.group).joinToString(" · ").uppercase(), color = ShashaColors.TextSecondary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.7.sp))
                    Text(item.title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp))
                    MetaChips(listOfNotNull(item.year?.toString(), item.genres.firstOrNull(), qualityLabel(item.quality), item.rating?.takeIf { it.isNotBlank() && it != "0" }?.let { "★ $it" }), fontSize = 7.5.sp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    val pad = PaddingValues(vertical = 6.5.dp)
                    ShashaButton(stringResource(R.string.vod_play), { onPlay(item.ref) }, Modifier.width(60.dp), kind = ButtonKind.Primary, padding = pad, fontSize = 9f, radius = 6.dp)
                    ShashaButton(stringResource(R.string.vod_details), { onDetails(item.ref) }, Modifier.width(60.dp), kind = ButtonKind.Dark, padding = pad, fontSize = 9f, radius = 6.dp)
                }
            }
        }
    }
}

/** A right-hand list to pick one filter value. */
@Composable
private fun BoxScope.ChoicePanel(title: String, options: List<String>, current: Int, onPick: (Int) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val first = remember { FocusRequester() }
    Column(
        Modifier.align(Alignment.CenterEnd).width(230.dp).fillMaxHeight().background(ShashaColors.TracksPanel).padding(horizontal = 18.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            itemsIndexed(options) { i, o ->
                val interaction = remember { MutableInteractionSource() }
                val on = i == current
                Text(
                    o, color = if (on) ShashaColors.Accent else ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, fontSize = 9.sp),
                    modifier = Modifier.fillMaxWidth().then(if (on) Modifier.focusRequester(first) else Modifier).focusRing(interaction, 6.dp)
                        .background(if (on) ShashaColors.CategoryOn else ShashaColors.TrackRow, RoundedCornerShape(6.dp))
                        .clickable(interaction, indication = null, role = Role.RadioButton) { onPick(i) }
                        .semantics { selected = on }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }
        }
    }
    LaunchedEffect(Unit) { delay(32); runCatching { first.requestFocus() } }
}
