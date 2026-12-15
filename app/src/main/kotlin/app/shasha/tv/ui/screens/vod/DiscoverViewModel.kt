package app.shasha.tv.ui.screens.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.model.StremioMetaPreview
import app.shasha.core.model.VodType
import app.shasha.core.service.CatalogPaging
import app.shasha.core.service.TitleKeys
import app.shasha.tv.data.CatalogRef
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.StremioRepository
import app.shasha.tv.data.TitleRef
import app.shasha.tv.data.VodRepository
import app.shasha.tv.data.WatchRepository
import app.shasha.tv.data.db.ProfileEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject

/** One catalog row: what is loaded so far and where the next page starts. */
data class CatalogRow(
    val items: List<StremioMetaPreview> = emptyList(),
    val loading: Boolean = true,
    val nextSkip: Int? = null,
    val failed: Boolean = false,
)

data class DiscoverUiState(
    val loading: Boolean = true,
    val catalogs: List<CatalogRef> = emptyList(),
    val selected: Int = 0,
    val rows: Map<String, CatalogRow> = emptyMap(),
)

/** A card on Discover: the catalog it came from and the title. */
data class DiscoverItem(val catalog: CatalogRef, val meta: StremioMetaPreview) {
    val type: VodType get() = catalog.vodType ?: VodType.MOVIE
    val year: Int? get() = meta.releaseInfo?.take(4)?.toIntOrNull()
    val ref: TitleRef get() {
        val imdb = meta.id.takeIf(TitleKeys::isImdb)
        return TitleRef(
            type.name, TitleKeys.mergeKey(type, imdb, null, meta.name, year), meta.name,
            sourceId = catalog.addon.sourceId, itemId = meta.id, stremioId = imdb ?: meta.id,
        )
    }
}

/** 03-02 Discover: the Stremio addons' catalogs, cached first pages shown at once, then refreshed and paged. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val stremio: StremioRepository,
    private val vod: VodRepository,
    private val watch: WatchRepository,
    profiles: ProfileRepository,
    profileSession: ProfileSession,
) : ViewModel() {
    val profile: StateFlow<ProfileEntity?> = profileSession.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _state = MutableStateFlow(DiscoverUiState())
    val state: StateFlow<DiscoverUiState> = _state.asStateFlow()

    val listKeys: StateFlow<Set<String>> = profile.flatMapLatest { watch.listKeys(it?.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** "N streams found", per title key, counted when the hero settles on a title. */
    private val _streamCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val streamCounts: StateFlow<Map<String, Int>> = _streamCounts.asStateFlow()
    private var countJob: Job? = null
    private val fetches = Semaphore(3)

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val catalogs = runCatching { stremio.catalogs() }.getOrDefault(emptyList())
            val cached = catalogs.associate { c -> c.id to CatalogRow(items = runCatching { stremio.cachedPage(c) }.getOrDefault(emptyList())) }
            _state.update { s -> s.copy(loading = false, catalogs = catalogs, selected = s.selected.coerceIn(0, (catalogs.size - 1).coerceAtLeast(0)), rows = cached) }
            catalogs.forEach { c -> launch { fetchFirst(c) } }
        }
    }

    private suspend fun fetchFirst(c: CatalogRef) = fetches.withPermit {
        val page = runCatching { stremio.fetchPage(c, 0) }.getOrNull()
        _state.update { s ->
            val old = s.rows[c.id] ?: CatalogRow()
            val row = when {
                page == null || page.isEmpty() -> old.copy(loading = false, failed = page == null && old.items.isEmpty())
                else -> CatalogRow(items = page, loading = false, nextSkip = CatalogPaging.nextSkip(c.catalog, page.size, page.size))
            }
            s.copy(rows = s.rows + (c.id to row))
        }
    }

    /** Back from Stremio sign-in or Sources: reloads when the installed catalogs changed. */
    fun refreshIfChanged() {
        if (_state.value.loading) return
        viewModelScope.launch {
            val ids = runCatching { stremio.catalogs() }.getOrNull()?.map { it.id } ?: return@launch
            if (ids != _state.value.catalogs.map { it.id }) load()
        }
    }

    /** The next page of [c] when focus nears the end of its row. */
    fun loadMore(c: CatalogRef) {
        val row = _state.value.rows[c.id] ?: return
        val skip = row.nextSkip ?: return
        if (row.loading) return
        _state.update { s -> s.copy(rows = s.rows + (c.id to row.copy(loading = true))) }
        viewModelScope.launch {
            val page = fetches.withPermit { runCatching { stremio.fetchPage(c, skip) }.getOrDefault(emptyList()) }
            _state.update { s ->
                val cur = s.rows[c.id] ?: CatalogRow()
                val items = CatalogPaging.append(cur.items, page)
                s.copy(rows = s.rows + (c.id to cur.copy(items = items, loading = false, nextSkip = CatalogPaging.nextSkip(c.catalog, items.size, items.size - cur.items.size))))
            }
        }
    }

    fun select(index: Int) {
        val n = _state.value.catalogs.size
        if (n == 0) return
        _state.update { it.copy(selected = Math.floorMod(index, n)) }
    }

    /** Counts the hero title's streams across addons and sources a moment after focus settles. */
    fun focus(item: DiscoverItem) {
        // Series streams belong to an episode; the count would always read 0 here.
        if (item.type == VodType.SERIES) return
        val key = item.ref.key
        if (_streamCounts.value.containsKey(key)) return
        countJob?.cancel()
        countJob = viewModelScope.launch {
            delay(400)
            val n = runCatching { vod.streamCount(item.ref) }.getOrNull() ?: return@launch
            _streamCounts.update { it + (key to n) }
        }
    }

    fun toggleList(item: DiscoverItem) {
        val pid = profile.value?.id ?: return
        val ref = item.ref
        val on = ref.key !in listKeys.value
        viewModelScope.launch { watch.setInList(pid, ref, item.meta.poster, on) }
    }
}
