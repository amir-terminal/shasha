package app.shasha.tv.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.model.SourceKind
import app.shasha.core.model.StremioMetaPreview
import app.shasha.core.service.SearchIndex
import app.shasha.core.service.TitleKeys
import app.shasha.tv.data.CatalogRef
import app.shasha.tv.data.FoundShow
import app.shasha.tv.data.LibraryItem
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveRepository
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.ProgrammeKey
import app.shasha.tv.data.ReplayRepository
import app.shasha.tv.data.StremioRepository
import app.shasha.tv.data.TitleRef
import app.shasha.tv.data.VodRepository
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.data.vodTypeOf
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.platform.SettingsRepo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where a title came from, for the line under its poster ("Xtream VOD", "Stremio · Cinemeta"). */
sealed interface TitleSource {
    data class Library(val kind: SourceKind?) : TitleSource
    data class Addon(val name: String) : TitleSource
}

data class SearchTitle(val ref: TitleRef, val title: String, val poster: String?, val source: TitleSource)

enum class AddonState { SEARCHING, DONE, FAILED }

data class AddonStatus(val name: String, val state: AddonState, val count: Int = 0)

data class SearchUiState(
    val query: String = "",
    /** The query the results below belong to (results stay while the next search runs). */
    val shownQuery: String = "",
    val searching: Boolean = false,
    val channels: List<LiveChannel> = emptyList(),
    val shows: List<FoundShow> = emptyList(),
    val titles: List<SearchTitle> = emptyList(),
    val addons: List<AddonStatus> = emptyList(),
    val nowMs: Long = System.currentTimeMillis(),
    /** No playlist, Xtream server or addon added yet. */
    val noSources: Boolean = false,
) {
    val hasResults: Boolean get() = channels.isNotEmpty() || shows.isNotEmpty() || titles.isNotEmpty()
}

/**
 * Search (03-05): one text, searched as it is typed (250 ms after the last key) in channel names, the
 * guide (on now and the next 24 h), movies and series from every source, and every Stremio addon catalog
 * that takes a search, each addon with its own status chip.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val live: LiveRepository,
    private val vod: VodRepository,
    private val stremio: StremioRepository,
    private val replay: ReplayRepository,
    settings: SettingsRepo,
    private val db: ShashaDatabase,
    profiles: ProfileRepository,
    session: ProfileSession,
) : ViewModel() {
    val profile: StateFlow<ProfileEntity?> = session.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val recent: StateFlow<List<String>> = session.activeId
        .flatMapLatest { id -> id?.let { db.search().recent(it, RECENT_SHOWN) } ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val clock: StateFlow<ClockFormat> = settings.settings.map { it.clock }.stateIn(viewModelScope, SharingStarted.Eagerly, ClockFormat.AUTO)

    /** Reminders of this profile: later shows found by Search show a dot when one is set. */
    val reminders: StateFlow<Set<ProgrammeKey>> = session.activeId.flatMapLatest { replay.reminders(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** OK on a later show: remind me (as in the TV guide). Returns true when the reminder is now on. */
    fun toggleReminder(show: FoundShow, onDone: (Boolean) -> Unit) {
        val id = profile.value?.id ?: return
        val on = ProgrammeKey(show.channel.key, show.startMs) !in reminders.value
        remember()
        viewModelScope.launch { onDone(replay.remind(id, show.channel, show.title, show.startMs, show.stopMs, on)) }
    }

    /** Addons searched, for "Searching all sources and N addons". */
    val addonCount: StateFlow<Int> = flowOf(Unit).map { runCatching { stremio.searchCatalogs().count { it.value.isNotEmpty() } }.getOrDefault(0) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var job: Job? = null
    private var kinds: Map<String, SourceKind> = emptyMap()

    init {
        viewModelScope.launch {
            val sources = db.sources().all()
            kinds = sources.associate { it.id to runCatching { SourceKind.valueOf(it.kind) }.getOrDefault(SourceKind.M3U) }
            _state.update { it.copy(noSources = sources.isEmpty()) }
        }
    }

    fun type(text: String) = setQuery(_state.value.query + text)
    fun delete() = setQuery(_state.value.query.dropLast(1))
    fun clear() = setQuery("")

    /** A recent search or a voice answer: searched straight away. */
    fun pick(text: String) = setQuery(text, now = true)

    fun setQuery(text: String, now: Boolean = false) {
        val t = text.take(MAX_LENGTH)
        if (t == _state.value.query && !now) return
        _state.update { it.copy(query = t) }
        job?.cancel()
        val q = SearchIndex.query(t)
        if (q == null) {
            _state.update { SearchUiState(query = t, noSources = it.noSources) }
            return
        }
        job = viewModelScope.launch {
            if (!now) delay(DEBOUNCE_MS)
            _state.update { it.copy(searching = true) }
            run(q)
        }
    }

    /** The result last opened (channel key, show key or title key): focused again on return. */
    var opened: String? = null

    /** Opening a result keeps the search in Recent. */
    fun remember() {
        val text = _state.value.query.trim().takeIf { it.isNotEmpty() } ?: return
        val id = profile.value?.id ?: return
        viewModelScope.launch { db.search().remember(id, text, System.currentTimeMillis(), RECENT_KEPT) }
    }

    private suspend fun run(q: SearchIndex.Query) = coroutineScope {
        val p = profile.value
        val now = System.currentTimeMillis()
        val catalogs = async { runCatching { stremio.searchCatalogs().filterValues { it.isNotEmpty() } }.getOrDefault(emptyMap()) }
        val channels = async { live.search(q, p) }
        val shows = async { live.searchGuide(q, p, now) }
        val titles = async { vod.search(q, p) }
        val addons = catalogs.await()
        val local = titles.await().map { it.toTitle() }
        _state.update {
            it.copy(
                shownQuery = q.text, searching = false, nowMs = now,
                channels = channels.await(), shows = shows.await(), titles = local,
                addons = addons.keys.map { a -> AddonStatus(a.name, AddonState.SEARCHING) },
            )
        }
        // Kids profiles see their allowed library groups only; addon catalogs can't be limited that way.
        if (p?.kids == true) {
            _state.update { s -> s.copy(addons = emptyList()) }
            return@coroutineScope
        }
        addons.forEach { (addon, refs) ->
            launch {
                val answers = refs.map { ref -> async { ref to stremio.search(ref, q.text) } }.map { it.await() }
                val failed = answers.all { it.second == null }
                val found = answers.flatMap { (ref, list) -> list.orEmpty().mapNotNull { m -> m.toTitle(ref) } }
                _state.update { s ->
                    val seen = s.titles.mapTo(HashSet()) { it.ref.key }
                    s.copy(
                        titles = s.titles + found.filter { seen.add(it.ref.key) },
                        addons = s.addons.map { st ->
                            if (st.name != addon.name) st
                            else st.copy(state = if (failed) AddonState.FAILED else AddonState.DONE, count = found.size)
                        },
                    )
                }
            }
        }
    }

    private fun LibraryItem.toTitle() = SearchTitle(ref, title, poster, TitleSource.Library(kinds[sourceId]))

    private fun StremioMetaPreview.toTitle(ref: CatalogRef): SearchTitle? {
        val type = vodTypeOf(type.ifBlank { ref.catalog.type }) ?: return null
        val year = releaseInfo?.take(4)?.toIntOrNull()
        val imdb = id.takeIf(TitleKeys::isImdb)
        val title = TitleRef(type.name, TitleKeys.mergeKey(type, imdb, null, name, year), name, ref.addon.sourceId, id, imdb ?: id)
        return SearchTitle(title, name, poster, TitleSource.Addon(ref.addon.name))
    }

    private companion object {
        const val DEBOUNCE_MS = 250L
        const val MAX_LENGTH = 60
        const val RECENT_SHOWN = 6
        const val RECENT_KEPT = 12
    }
}
