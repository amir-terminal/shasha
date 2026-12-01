package app.shasha.tv.ui.screens.vod

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.shasha.core.model.VodType
import app.shasha.core.service.Trailers
import app.shasha.core.service.WatchRules
import app.shasha.tv.data.EpisodeInfo
import app.shasha.tv.data.Playable
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.StreamOption
import app.shasha.tv.data.TitleDetails
import app.shasha.tv.data.TitleRef
import app.shasha.tv.data.VodRepository
import app.shasha.tv.data.WatchRepository
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.WatchProgressEntity
import app.shasha.tv.ui.navigation.DetailsRoute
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DetailsUiState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val details: TitleDetails? = null,
    val season: Int? = null,
    /** The episode the streams panel is for (series). */
    val episode: EpisodeInfo? = null,
    val streamsLoading: Boolean = true,
    val streams: List<StreamOption> = emptyList(),
)

/** 03-04 Details: one title merged from every source, its episodes and every stream, best first. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DetailsViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val vod: VodRepository,
    private val watch: WatchRepository,
    profiles: ProfileRepository,
    profileSession: ProfileSession,
) : ViewModel() {
    val ref: TitleRef = TitleRef.decode(handle.toRoute<DetailsRoute>().ref) ?: TitleRef("MOVIE", "", "")
    val series: Boolean get() = ref.vodType == VodType.SERIES

    val profile: StateFlow<ProfileEntity?> = profileSession.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _state = MutableStateFlow(DetailsUiState())
    val state: StateFlow<DetailsUiState> = _state.asStateFlow()

    /** Progress per movie or episode item key. */
    val progress: StateFlow<Map<String, WatchProgressEntity>> = profile.flatMapLatest { watch.observeTitle(it?.id, ref.key) }
        .map { list -> list.associateBy { it.itemKey } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val inList: StateFlow<Boolean> = profile.flatMapLatest { watch.listKeys(it?.id) }.map { ref.key in it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private var streamsJob: Job? = null

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = false) }
            val d = runCatching { vod.details(ref) }.getOrNull()
            if (d == null) { _state.update { it.copy(loading = false, error = true) }; return@launch }
            val start = if (series) startEpisode(d) else null
            _state.update { it.copy(loading = false, details = d, season = start?.season ?: d.seasons.firstOrNull(), episode = start) }
            loadStreams(start, immediate = true)
        }
    }

    /** The episode Play starts: the one in progress, else the one after the last watched, else the first. */
    fun startEpisode(d: TitleDetails = _state.value.details!!): EpisodeInfo? {
        val eps = d.episodes
        if (eps.isEmpty()) return null
        val prog = progress.value
        val latest = prog.values.filter { it.season != null }.maxByOrNull { it.updatedAtMs }
        if (latest != null) {
            val e = eps.firstOrNull { it.season == latest.season && it.episode == latest.episode }
            if (e != null) {
                if (!WatchRules.isWatched(latest.positionMs, latest.durationMs)) return e
                WatchRules.nextEpisode(eps, WatchRules.Episode(e.season, e.episode)) { WatchRules.Episode(it.season, it.episode) }?.let { return it }
            }
        }
        return eps.firstOrNull { it.season > 0 } ?: eps.first()
    }

    fun selectSeason(s: Int) {
        val d = _state.value.details ?: return
        if (s == _state.value.season) return
        val first = d.episodes.firstOrNull { it.season == s }
        _state.update { it.copy(season = s, episode = first) }
        loadStreams(first)
    }

    fun focusEpisode(e: EpisodeInfo) {
        if (_state.value.episode == e) return
        _state.update { it.copy(episode = e) }
        loadStreams(e)
    }

    private fun loadStreams(e: EpisodeInfo?, immediate: Boolean = false) {
        streamsJob?.cancel()
        _state.update { it.copy(streamsLoading = true) }
        streamsJob = viewModelScope.launch {
            if (!immediate) delay(350)
            val d = _state.value.details
            val list = runCatching { vod.streams(ref, d, e) }.getOrDefault(emptyList())
            _state.update { it.copy(streamsLoading = false, streams = list) }
        }
    }

    fun itemKey(e: EpisodeInfo?): String = ref.key + (e?.itemSuffix ?: "")

    fun share(e: EpisodeInfo?): Float? = progress.value[itemKey(e)]?.let { WatchRules.share(it.positionMs, it.durationMs) }

    fun isWatched(e: EpisodeInfo?): Boolean = progress.value[itemKey(e)]?.let { WatchRules.isWatched(it.positionMs, it.durationMs) } == true

    /** Blue: marks the focused episode (or the movie) watched, or clears it. */
    fun toggleWatched(e: EpisodeInfo?) {
        val pid = profile.value?.id ?: return
        val d = _state.value.details ?: return
        val item = Playable(ref, d.title, e, d.poster, d.backdrop)
        val watched = !isWatched(e)
        val duration = progress.value[item.itemKey]?.durationMs ?: ((e?.durationSec ?: d.runtimeMin?.times(60) ?: 0) * 1000L)
        viewModelScope.launch { watch.setWatched(pid, item, watched, duration) }
    }

    fun toggleList() {
        val pid = profile.value?.id ?: return
        val d = _state.value.details
        viewModelScope.launch { watch.setInList(pid, ref, d?.poster, !inList.value) }
    }

    val trailerId: String? get() = Trailers.youTubeId(_state.value.details?.trailer)
}
