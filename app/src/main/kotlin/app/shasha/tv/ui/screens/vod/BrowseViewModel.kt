package app.shasha.tv.ui.screens.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.model.VodType
import app.shasha.core.service.LibraryCategory
import app.shasha.core.service.LibraryFilter
import app.shasha.core.service.LibrarySort
import app.shasha.core.service.QualityFilter
import app.shasha.core.service.YearFilter
import app.shasha.tv.data.LibraryFacets
import app.shasha.tv.data.LibraryItem
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.VodRepository
import app.shasha.tv.data.WatchRepository
import app.shasha.tv.data.db.ProfileEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A category row: label (null = fixed entry, use [category]), count. */
data class CategoryEntry(val category: LibraryCategory, val count: Int)

data class BrowseUiState(
    val loading: Boolean = true,
    val filter: LibraryFilter = LibraryFilter(VodType.MOVIE),
    val total: Int = 0,
    val categories: List<CategoryEntry> = emptyList(),
    val facets: LibraryFacets = LibraryFacets(emptyList(), emptyList()),
    /** Bumped whenever the grid's query changes, so pages from an older query are dropped. */
    val generation: Int = 0,
    /** Loaded pages of [PAGE] titles by page index. */
    val pages: Map<Int, List<LibraryItem>> = emptyMap(),
)

const val PAGE = 70

/** 03-03 Movies & series: filters, categories and a grid paged from Room with LIMIT/OFFSET. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BrowseViewModel @Inject constructor(
    private val vod: VodRepository,
    private val watch: WatchRepository,
    profiles: ProfileRepository,
    profileSession: ProfileSession,
) : ViewModel() {
    val profile: StateFlow<ProfileEntity?> = profileSession.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _state = MutableStateFlow(BrowseUiState())
    val state: StateFlow<BrowseUiState> = _state.asStateFlow()

    val listKeys: StateFlow<Set<String>> = profile.flatMapLatest { watch.listKeys(it?.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Progress bars on posters: titles in progress for this profile. */
    val progress: StateFlow<Map<String, Float>> = profile.flatMapLatest { p -> watch.continueWatching(p?.id, 200) }
        .map { list -> list.filter { it.progress.positionMs > 0 }.associate { it.ref.key to it.share } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private var started = false
    private val loading = HashSet<Int>()
    private var reloadJob: Job? = null

    fun start(type: VodType) {
        if (started) return
        started = true
        _state.update { it.copy(filter = it.filter.copy(type = type)) }
        viewModelScope.launch {
            _state.update { it.copy(facets = runCatching { vod.facets(type) }.getOrDefault(it.facets)) }
        }
        reload()
    }

    private suspend fun limited(f: LibraryFilter): LibraryFilter {
        // Kids limits must apply from the first page: wait briefly for the profile to load.
        val p = profile.value ?: kotlinx.coroutines.withTimeoutOrNull(2_000) { profile.first { it != null } }
        return vod.limited(f, p)
    }

    /** Counts, categories and the first page for the current filter. */
    private fun reload() {
        reloadJob?.cancel()
        loading.clear()
        val gen = _state.value.generation + 1
        _state.update { it.copy(loading = true, generation = gen, pages = emptyMap()) }
        reloadJob = viewModelScope.launch {
            val f = limited(_state.value.filter)
            val total = runCatching { vod.count(f) }.getOrDefault(0)
            val first = runCatching { vod.page(f, 0, PAGE) }.getOrDefault(emptyList())
            _state.update { if (it.generation != gen) it else it.copy(loading = false, total = total, pages = mapOf(0 to first)) }
            val fixed = runCatching { vod.fixedCounts(f) }.getOrDefault(emptyMap())
            val groups = runCatching { vod.groups(f) }.getOrDefault(emptyList())
            val cats = listOf(LibraryCategory.All, LibraryCategory.RecentlyAdded, LibraryCategory.UhdHdr).map { CategoryEntry(it, fixed[it] ?: 0) }
                .filter { it.category == LibraryCategory.All || it.count > 0 } +
                groups.map { CategoryEntry(LibraryCategory.Group(it.name), it.count) }
            _state.update { if (it.generation != gen) it else it.copy(categories = cats) }
        }
    }

    /** The title at [index], loading its page when needed (null until it arrives). */
    fun itemAt(index: Int): LibraryItem? {
        val page = index / PAGE
        val s = _state.value
        s.pages[page]?.let { return it.getOrNull(index % PAGE) }
        if (loading.add(page)) {
            val gen = s.generation
            viewModelScope.launch {
                val f = limited(_state.value.filter)
                val items = runCatching { vod.page(f, page * PAGE, PAGE) }.getOrDefault(emptyList())
                loading.remove(page)
                _state.update { st ->
                    if (st.generation != gen) return@update st
                    // Keep at most 6 pages (420 posters' data) around the one in view.
                    val kept = st.pages.filterKeys { kotlin.math.abs(it - page) <= 3 }
                    st.copy(pages = kept + (page to items))
                }
            }
        }
        return null
    }

    private fun setFilter(change: (LibraryFilter) -> LibraryFilter) {
        val next = change(_state.value.filter)
        if (next == _state.value.filter) return
        _state.update { it.copy(filter = next) }
        reload()
    }

    fun setCategory(c: LibraryCategory) = setFilter { it.copy(category = c) }
    fun setSource(id: String?) = setFilter { it.copy(sourceId = id) }
    fun setGenre(g: String?) = setFilter { it.copy(genre = g) }
    fun setYear(y: YearFilter) = setFilter { it.copy(year = y) }
    fun setQuality(q: QualityFilter) = setFilter { it.copy(quality = q) }
    fun setSort(s: LibrarySort) = setFilter { it.copy(sort = s) }

    fun toggleList(item: LibraryItem) {
        val pid = profile.value?.id ?: return
        val on = item.ref.key !in listKeys.value
        viewModelScope.launch { watch.setInList(pid, item.ref, item.poster, on) }
    }
}
