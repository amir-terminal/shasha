package app.shasha.tv.ui.screens.vodplayer

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.navigation.toRoute
import app.shasha.core.model.VodType
import app.shasha.core.service.Cue
import app.shasha.core.service.Languages
import app.shasha.core.service.SubtitleFile
import app.shasha.core.service.SubtitleOption
import app.shasha.core.service.SubtitleOrigin
import app.shasha.core.service.SubtitleRanker
import app.shasha.core.service.WatchRules
import app.shasha.tv.R
import app.shasha.tv.data.AddonSubtitle
import app.shasha.tv.data.EpisodeInfo
import app.shasha.tv.data.LibraryItem
import app.shasha.tv.data.Playable
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.StreamOption
import app.shasha.tv.data.StremioRepository
import app.shasha.tv.data.TitleDetails
import app.shasha.tv.data.TitleRef
import app.shasha.tv.data.VodRepository
import app.shasha.tv.data.WatchRepository
import app.shasha.tv.data.db.PlaybackPrefsEntity
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.platform.SettingsRepo
import app.shasha.tv.playback.PlayStatus
import app.shasha.tv.playback.PlayerController
import app.shasha.tv.playback.TrackChoice
import app.shasha.tv.ui.navigation.VodPlayerRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import javax.inject.Inject

/** Subtitle choice and look (05-03). [selected] = option id; null = Off. */
data class SubState(
    val options: List<SubtitleOption> = emptyList(),
    val selected: String? = null,
    val offsetMs: Long = 0,
    val searching: Boolean = false,
    val searched: Boolean = false,
    /** Lines of the addon file in use. */
    val cues: List<Cue> = emptyList(),
)

/** 06-02 Up next. */
data class UpNextState(
    val next: EpisodeInfo,
    val counting: Boolean = true,
    val startedAtMs: Long = System.currentTimeMillis(),
    val more: List<LibraryItem> = emptyList(),
)

data class VodUiState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val details: TitleDetails? = null,
    val episode: EpisodeInfo? = null,
    val options: List<StreamOption> = emptyList(),
    val upNext: UpNextState? = null,
    /** Up next was cancelled or credits chosen: don't show it again for this item. */
    val upNextDone: Boolean = false,
)

sealed interface VodEvent {
    data class Message(val text: Int) : VodEvent
    data object Finished : VodEvent
}

/** Movies and episodes full screen: resume, progress every 10 s, tracks, addon subtitles, Up next. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class VodPlayerViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val vod: VodRepository,
    private val stremio: StremioRepository,
    private val watch: WatchRepository,
    private val settingsRepo: SettingsRepo,
    profiles: ProfileRepository,
    profileSession: ProfileSession,
    val player: PlayerController,
    private val http: OkHttpClient,
) : ViewModel(), TracksHost {
    private val route = handle.toRoute<VodPlayerRoute>()
    private val ref: TitleRef = TitleRef.decode(route.ref) ?: TitleRef("MOVIE", "", "")

    val profile: StateFlow<ProfileEntity?> = profileSession.activeId
        .flatMapLatest { id -> id?.let(profiles::observe) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val settings = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val playback = player.state

    private val _state = MutableStateFlow(VodUiState())
    val state: StateFlow<VodUiState> = _state.asStateFlow()

    private val _subs = MutableStateFlow(SubState())
    val subs: StateFlow<SubState> = _subs.asStateFlow()

    /** Quality cap chosen in 05-03 (null = Auto). */
    private val _maxHeight = MutableStateFlow<Int?>(null)
    override val maxHeight: StateFlow<Int?> = _maxHeight.asStateFlow()

    private val _events = Channel<VodEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var prefs: PlaybackPrefsEntity? = null
    private var appliedPrefsFor: String? = null
    private var addonSubs: List<AddonSubtitle> = emptyList()
    private var lastPositionMs = 0L
    private var loadJob: Job? = null
    /** Up next: starts the next episode when the countdown runs out. */
    private var countdownJob: Job? = null

    init {
        viewModelScope.launch {
            profile.filterNotNull().first()
            start(route.season.takeIf { it >= 0 }, route.episode.takeIf { it >= 0 }, route.streamIndex, route.fromStart)
        }
        // Progress every 10 s while playing.
        viewModelScope.launch {
            while (true) {
                delay(PROGRESS_EVERY_MS)
                if (player.state.value.status == PlayStatus.PLAYING) saveProgress()
            }
        }
        // Up next, subtitles from the stream, the series' saved choices.
        viewModelScope.launch {
            while (true) {
                delay(1_000)
                checkUpNext()
            }
        }
        viewModelScope.launch {
            player.tracks.collect { refreshEmbedded(); applyPrefs() }
        }
        viewModelScope.launch {
            player.state.map { it.ended }.collect { ended -> if (ended) onEnded() }
        }
    }

    private fun playable(d: TitleDetails?, e: EpisodeInfo?) = Playable(ref, d?.title ?: ref.title, e, d?.poster, d?.backdrop)

    /** Loads the title, its streams and the saved position, then plays. */
    private fun start(season: Int?, episode: Int?, streamIndex: Int, fromStart: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = false, upNext = null, upNextDone = false) }
            val result = runCatching {
                val d = _state.value.details ?: vod.details(ref)
                val e = if (ref.vodType == VodType.SERIES) {
                    d.episodes.firstOrNull { it.season == season && it.episode == episode } ?: d.episodes.firstOrNull()
                } else null
                val options = vod.streams(ref, d, e)
                Triple(d, e, options)
            }.onFailure { Log.w(TAG, "Load failed: ${it.javaClass.simpleName}") }.getOrNull()
            if (result == null) { _state.update { it.copy(loading = false, error = true) }; return@launch }
            val (d, e, options) = result
            _state.update { it.copy(loading = false, details = d, episode = e, options = options) }
            val item = playable(d, e)
            val pid = profile.value?.id
            val saved = pid?.let { watch.get(it, item.itemKey) }
            val position = if (fromStart || saved == null) 0L else WatchRules.resumeAt(saved.positionMs, saved.durationMs)
            val playableOptions = options.filter { it.playable }
            val chosen = options.getOrNull(streamIndex)?.takeIf { it.playable }
            val first = chosen?.let { playableOptions.indexOf(it) }?.coerceAtLeast(0) ?: 0
            prefs = pid?.let { watch.prefs(it, ref.key) }
            appliedPrefsFor = null
            _subs.value = SubState(offsetMs = prefs?.subOffsetMs ?: 0)
            addonSubs = emptyList()
            lastPositionMs = position
            player.playVod(item, playableOptions.map { it.toAttempt() }, position, first)
            // Addon subtitles in the background: the profile's language may only exist there.
            launch { loadAddonSubtitles(auto = true) }
        }
    }

    fun retry() {
        val s = _state.value
        start(s.episode?.season, s.episode?.episode, -1, false)
    }

    // ---- progress

    /** Saves where the item got to (also when leaving the player). [finished]: moved on via Up next, counts as watched. */
    fun saveProgress(finished: Boolean = false) {
        val exo = player.player.value ?: return
        val s = player.state.value
        val v = s.vod ?: return
        val pid = profile.value?.id ?: return
        // Nothing played (still loading, or every stream failed): keep what was saved before.
        if (s.status == PlayStatus.FAILED || s.status == PlayStatus.NO_STREAMS) return
        val duration = exo.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: return
        val position = if (s.ended || finished) duration else exo.currentPosition.coerceAtLeast(0)
        if (position <= 0) return
        lastPositionMs = position
        val kind = s.current?.sourceKind
        val next = if (WatchRules.isWatched(position, duration)) nextEpisode() else null
        val details = _state.value.details
        watch.persist {
            save(pid, v.item, position, duration, kind)
            if (next != null) queueNext(pid, playable(details, next))
        }
    }

    private fun nextEpisode(): EpisodeInfo? {
        val s = _state.value
        val e = s.episode ?: return null
        val list = s.details?.episodes.orEmpty()
        return WatchRules.nextEpisode(list, WatchRules.Episode(e.season, e.episode)) { WatchRules.Episode(it.season, it.episode) }
    }

    /** Back from the background: the player was released in onStop. */
    fun resume() {
        val s = player.state.value
        if (s.vod != null && (s.status == PlayStatus.IDLE || player.player.value == null)) {
            player.playVod(s.vod.item, s.attempts, lastPositionMs, s.index)
        }
    }

    // ---- Up next (06-02)

    private suspend fun checkUpNext() {
        val s = _state.value
        if (s.upNext != null || s.upNextDone || ref.vodType != VodType.SERIES) return
        val exo = player.player.value ?: return
        if (player.state.value.status != PlayStatus.PLAYING) return
        val duration = exo.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: return
        val at = WatchRules.upNextAt(duration) ?: return
        if (exo.currentPosition < at) return
        val next = nextEpisode() ?: return
        val auto = settingsRepo.current().autoPlayNext
        saveProgress()
        val card = UpNextState(next, counting = auto)
        _state.update { it.copy(upNext = card) }
        if (auto) {
            countdownJob?.cancel()
            countdownJob = viewModelScope.launch {
                delay(WatchRules.UP_NEXT_COUNTDOWN_MS)
                // Still the same card and nobody pressed Cancel or Watch credits.
                if (_state.value.upNext?.let { it.counting && it.startedAtMs == card.startedAtMs } == true) { countdownJob = null; playNext() }
            }
        }
        val more = runCatching { vod.similar(ref) }.getOrDefault(emptyList())
        _state.update { st -> st.copy(upNext = st.upNext?.copy(more = more)) }
    }

    /** Countdown done, Play now, or Next episode from the menu (only the first two count the episode as watched). */
    fun playNext() {
        countdownJob?.cancel()
        val next = _state.value.upNext?.next ?: nextEpisode() ?: return
        saveProgress(finished = _state.value.upNext != null)
        start(next.season, next.episode, -1, true)
    }

    /** Cancel: the credits keep playing, auto-play stops. */
    fun cancelUpNext() {
        countdownJob?.cancel()
        _state.update { it.copy(upNext = it.upNext?.copy(counting = false)) }
    }

    /** Watch credits: the card goes away for this episode. */
    fun watchCredits() {
        countdownJob?.cancel()
        _state.update { it.copy(upNext = null, upNextDone = true) }
    }

    private fun onEnded() {
        saveProgress()
        val s = _state.value
        if (s.upNext?.counting == true) return playNext()
        if (s.upNext == null) viewModelScope.launch { _events.send(VodEvent.Finished) }
    }

    // ---- tracks and subtitles (05-03)

    override fun audioTracks(): List<TrackChoice> = player.audioTracks()
    override fun videoHeights(): List<Int> = player.videoTracks().mapNotNull { it.format.height.takeIf { h -> h > 0 } }.distinct().sortedDescending()

    override fun selectAudio(t: TrackChoice) {
        player.selectTrack(C.TRACK_TYPE_AUDIO, t)
        savePrefs { it.copy(audioLang = t.language) }
    }

    override fun setQuality(height: Int?) {
        _maxHeight.value = height
        player.setMaxHeight(height)
    }

    private fun refreshEmbedded() {
        val embedded = player.textTracks().mapIndexed { i, t ->
            SubtitleOption(
                id = "e$i", language = t.language, label = t.format.label ?: languageName(t.language) ?: "#${i + 1}",
                origin = SubtitleOrigin.EMBEDDED,
                special = (t.format.selectionFlags and C.SELECTION_FLAG_FORCED) != 0 || (t.format.roleFlags and C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND) != 0,
            )
        }
        _subs.update { s -> s.copy(options = ranked(embedded + s.options.filter { it.origin == SubtitleOrigin.ADDON })) }
    }

    private fun ranked(list: List<SubtitleOption>) = SubtitleRanker.rank(list, preferredLanguages())

    private fun preferredLanguages(): List<String> =
        listOfNotNull(profile.value?.language, Locale.getDefault().language) + settings.value?.contentLanguages.orEmpty()

    /** "Search more subtitles…": asks the subtitles addons. */
    override fun searchSubtitles() { viewModelScope.launch { loadAddonSubtitles(auto = false) } }
    override val canSearchSubtitles get() = true
    override val canSyncSubtitles get() = true
    override val rememberNote get() = if (ref.vodType == VodType.SERIES) R.string.vod_remember_series else R.string.vod_remember_movie
    override val qualityNote get() = R.string.vod_remember_source

    private suspend fun loadAddonSubtitles(auto: Boolean) {
        val s = _state.value
        val d = s.details ?: return
        val id = if (ref.vodType == VodType.SERIES) s.episode?.stremioId ?: d.imdbId?.let { i -> s.episode?.let { "$i:${it.season}:${it.episode}" } } else d.imdbId
        if (id == null) { _subs.update { it.copy(searched = true) }; return }
        _subs.update { it.copy(searching = true) }
        addonSubs = runCatching { stremio.subtitles(ref.vodType, id) }.getOrDefault(emptyList())
        val opts = addonSubs.mapIndexed { i, a ->
            SubtitleOption("a$i", a.subtitle.lang, languageName(a.subtitle.lang) ?: a.subtitle.lang, SubtitleOrigin.ADDON, addonOrder = a.order)
        }
        _subs.update { st -> st.copy(searching = false, searched = true, options = ranked(st.options.filter { it.origin == SubtitleOrigin.EMBEDDED } + opts)) }
        if (auto) applyPrefs(force = true)
    }

    /** Applies the series' saved audio and subtitle choice, or the profile language, once per item. */
    private suspend fun applyPrefs(force: Boolean = false) {
        val item = player.state.value.vod?.item?.itemKey ?: return
        if (!force && appliedPrefsFor == item) return
        if (player.textTracks().isEmpty() && player.audioTracks().isEmpty() && !force) return
        appliedPrefsFor = item
        val p = prefs
        p?.audioLang?.let { lang -> player.audioTracks().firstOrNull { Languages.normalize(it.language) == Languages.normalize(lang) }?.let { player.selectTrack(C.TRACK_TYPE_AUDIO, it) } }
        val audio = player.audioTracks().firstOrNull { it.selected }?.language
        val prefsLangs = preferredLanguages()
        // Subtitles turn on by themselves only when the sound isn't already in the viewer's language.
        val audioIsPreferred = Languages.normalize(audio)?.let { a -> prefsLangs.any { Languages.normalize(it) == a } } == true
        val autoOn = (settings.value?.subtitlesAuto ?: true) && !audioIsPreferred
        val pick = SubtitleRanker.pick(_subs.value.options, prefsLangs, autoOn, p?.subLang, p?.subOff == true)
        selectSubtitle(pick?.id, remember = false)
    }

    /** Picks a subtitle (null = Off). */
    override fun selectSubtitle(id: String?, remember: Boolean) {
        val opt = _subs.value.options.firstOrNull { it.id == id }
        _subs.update { it.copy(selected = opt?.id, cues = emptyList()) }
        when {
            opt == null -> player.disableText()
            opt.origin == SubtitleOrigin.EMBEDDED -> {
                player.disableText()
                player.textTracks().getOrNull(opt.id.drop(1).toInt())?.let { player.selectTrack(C.TRACK_TYPE_TEXT, it) }
            }
            else -> {
                player.disableText()
                val a = addonSubs.getOrNull(opt.id.drop(1).toInt()) ?: return
                viewModelScope.launch {
                    val cues = download(a)
                    if (cues == null) { _events.send(VodEvent.Message(R.string.vod_subs_failed)); return@launch }
                    if (_subs.value.selected == opt.id) _subs.update { it.copy(cues = cues) }
                }
            }
        }
        if (remember) savePrefs { it.copy(subLang = opt?.lang, subOff = opt == null) }
    }

    private suspend fun download(a: AddonSubtitle): List<Cue>? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(a.subtitle.url).build()).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val bytes = r.body.bytes()
                if (bytes.size > MAX_SUB_BYTES) return@use null
                SubtitleFile.parse(SubtitleFile.decode(bytes, a.subtitle.lang)).takeIf { it.isNotEmpty() }
            }
        }.onFailure { Log.w(TAG, "Subtitle download failed: ${it.javaClass.simpleName}") }.getOrNull()
    }

    override fun nudgeSync(deltaMs: Long) {
        val v = (_subs.value.offsetMs + deltaMs).coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)
        _subs.update { it.copy(offsetMs = v) }
        savePrefs { it.copy(subOffsetMs = v) }
    }

    override fun setSubtitleSize(i: Int) { viewModelScope.launch { settingsRepo.update { it.copy(subtitleSize = i) } } }
    override fun setSubtitleStyle(i: Int) { viewModelScope.launch { settingsRepo.update { it.copy(subtitleStyle = i) } } }

    private fun savePrefs(change: (PlaybackPrefsEntity) -> PlaybackPrefsEntity) {
        val pid = profile.value?.id ?: return
        val base = prefs ?: PlaybackPrefsEntity(pid, ref.key, null, null, false, 0)
        val next = change(base)
        prefs = next
        watch.persist { savePrefs(next) }
    }

    /** Stops playback when the player screen goes away (movies never keep playing behind other pages). */
    override fun onCleared() {
        player.stop()
    }

    val title: String get() = _state.value.details?.title ?: ref.title
    val titleRef: TitleRef get() = ref

    private companion object {
        const val TAG = "VodPlayer"
        const val PROGRESS_EVERY_MS = 10_000L
        const val MAX_SUB_BYTES = 3_000_000
        const val MAX_OFFSET_MS = 60_000L

        fun languageName(code: String?): String? {
            val c = Languages.normalize(code) ?: return null
            val l = Locale.forLanguageTag(c)
            return l.getDisplayLanguage(l).takeIf { it.isNotBlank() && it != c }?.replaceFirstChar { it.titlecase(l) }
        }
    }
}
