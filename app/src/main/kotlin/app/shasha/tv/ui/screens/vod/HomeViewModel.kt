package app.shasha.tv.ui.screens.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.model.VodType
import app.shasha.tv.data.ContinueItem
import app.shasha.tv.data.LibraryItem
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveRepository
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.TitleDetails
import app.shasha.tv.data.TitleRef
import app.shasha.tv.data.VodRepository
import app.shasha.tv.data.WatchRepository
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.platform.SettingsRepo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What Home shows (03-01). [loading] until the first rows are in. */
data class HomeUiState(
    val loading: Boolean = true,
    val hasSources: Boolean = true,
    val cont: List<ContinueItem> = emptyList(),
    /** Recently added movies: the hero and second row when nothing is in progress. */
    val newest: List<LibraryItem> = emptyList(),
    val live: List<LiveChannel> = emptyList(),
    val newestLoading: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val vod: VodRepository,
    private val watch: WatchRepository,
    private val live: LiveRepository,
    profiles: ProfileRepository,
    profileSession: ProfileSession,
    settingsRepo: SettingsRepo,
) : ViewModel() {
    val profile: StateFlow<ProfileEntity?> = profileSession.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val settings = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    val listKeys: StateFlow<Set<String>> = profile.flatMapLatest { watch.listKeys(it?.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Details of the titles the hero has shown, fetched when a card is focused. */
    private val _details = MutableStateFlow<Map<String, TitleDetails>>(emptyMap())
    val details: StateFlow<Map<String, TitleDetails>> = _details.asStateFlow()
    private var detailJob: Job? = null

    init {
        viewModelScope.launch {
            profile.flatMapLatest { p ->
                combine(watch.continueWatching(p?.id), live.favouriteKeys(p?.id)) { cont, favs -> Triple(p, cont, favs) }
            }.collect { (p, cont, favs) ->
                val channels = liveRow(p, favs)
                val hasSources = live.sourceCount() > 0
                _state.update { it.copy(loading = false, hasSources = hasSources, cont = cont, live = channels) }
                // Recently added fills the hero only when nothing is in progress; it may wait for the library index.
                if (cont.isEmpty() && _state.value.newest.isEmpty() && !_state.value.newestLoading) {
                    _state.update { it.copy(newestLoading = true) }
                    launch {
                        val list = runCatching { vod.newest(VodType.MOVIE, p, 12) }.getOrDefault(emptyList())
                        _state.update { s -> s.copy(newest = list, newestLoading = false) }
                    }
                }
            }
        }
    }

    /** Live now: the profile's favourite channels, then the ones it watched last. */
    private suspend fun liveRow(p: ProfileEntity?, favs: List<String>): List<LiveChannel> {
        val pid = p?.id ?: return emptyList()
        val fav = favs.take(10).mapNotNull { live.channel(it) }
        val recent = live.recent(pid, 10)
        return (fav + recent).distinctBy { it.key }.take(10)
    }

    /** Loads the hero's year, genre, length and synopsis for [ref] a moment after focus settles. */
    fun focus(ref: TitleRef) {
        if (_details.value.containsKey(ref.key)) return
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            delay(250)
            val d = runCatching { vod.details(ref) }.getOrNull() ?: return@launch
            _details.update { (it + (ref.key to d)).let { m -> if (m.size > 30) m.entries.drop(m.size - 30).associate { e -> e.key to e.value } else m } }
        }
    }

    fun toggleList(ref: TitleRef, poster: String?) {
        val pid = profile.value?.id ?: return
        val on = ref.key !in listKeys.value
        viewModelScope.launch { watch.setInList(pid, ref, poster, on) }
    }
}
