package app.shasha.tv.ui.screens.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.model.VodType
import app.shasha.core.service.ChannelGenre
import app.shasha.core.service.ChannelGenres
import app.shasha.core.service.HeroKind
import app.shasha.core.service.HomeChapter
import app.shasha.core.service.HomeContext
import app.shasha.core.service.HomeOrderer
import app.shasha.core.service.Interest
import app.shasha.core.service.LibraryFilter
import app.shasha.core.service.LibrarySort
import app.shasha.core.sports.ChannelConfidence
import app.shasha.core.sports.ChannelForGame
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameChannelRanker
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.GuideSlot
import app.shasha.core.sports.SportsFeed
import app.shasha.tv.data.ChannelIndexer
import app.shasha.tv.data.ContinueItem
import app.shasha.tv.data.LibraryItem
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveGroup
import app.shasha.tv.data.LiveRepository
import app.shasha.tv.data.LiveSort
import app.shasha.tv.data.OnNow
import app.shasha.tv.data.ProfileRepository
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.TitleDetails
import app.shasha.tv.data.TitleRef
import app.shasha.tv.data.VodRepository
import app.shasha.tv.data.WatchRepository
import app.shasha.tv.data.db.FollowedTeamEntity
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.platform.SettingsRepo
import app.shasha.tv.playback.PlayMode
import app.shasha.tv.playback.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalTime
import javax.inject.Inject

/** A channel that may show a game, most confident first. */
data class GameChannel(val channel: LiveChannel, val confidence: ChannelConfidence)

/** A game card: the game, its ranked channels, and whether the profile follows one of the teams. */
data class GameItem(val game: Game, val channels: List<GameChannel>, val followed: Boolean, val starred: Set<String> = emptySet()) {
    val best: GameChannel? get() = channels.firstOrNull()
}

/** A live channel with what's on now and what's next (news cards, live sports channels, favourites). */
data class ChannelNow(val channel: LiveChannel, val now: OnNow?, val next: String? = null, val description: String? = null)

/** What Home shows (03-01), in chapters ordered for the profile by [HomeOrderer]. */
data class HomeUiState(
    val loading: Boolean = true,
    val hasSources: Boolean = true,
    val chapters: List<HomeChapter> = emptyList(),
    val heroKind: HeroKind = HeroKind.TITLE,
    val cont: List<ContinueItem> = emptyList(),
    /** Recently added movies: the hero when nothing is in progress, and the Movies chapter. */
    val newest: List<LibraryItem> = emptyList(),
    val topRated: List<LibraryItem> = emptyList(),
    val series: List<LibraryItem> = emptyList(),
    val docs: List<LibraryItem> = emptyList(),
    val games: List<GameItem> = emptyList(),
    val heroGame: GameItem? = null,
    /** Games the hero turns through (followed and live or soon first, then live ones when Sports leads). */
    val heroGames: List<GameItem> = emptyList(),
    val sportsChannels: List<ChannelNow> = emptyList(),
    val news: List<ChannelNow> = emptyList(),
    val live: List<ChannelNow> = emptyList(),
    val newestLoading: Boolean = false,
    val nowMs: Long = System.currentTimeMillis(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val vod: VodRepository,
    private val watch: WatchRepository,
    private val live: LiveRepository,
    private val db: ShashaDatabase,
    private val feed: SportsFeed,
    private val indexer: ChannelIndexer,
    val player: PlayerController,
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

    private val _details = MutableStateFlow<Map<String, TitleDetails>>(emptyMap())
    val details: StateFlow<Map<String, TitleDetails>> = _details.asStateFlow()
    private var detailJob: Job? = null
    private var loadJob: Job? = null

    /** What the live parts were last built from, so the minute tick can rebuild just those. */
    private data class Inputs(val p: ProfileEntity?, val favs: List<String>, val teams: Set<String>, val version: Int)
    private var inputs: Inputs? = null

    init {
        // Continue watching changes every few seconds while something plays: it only updates its own row.
        viewModelScope.launch {
            profile.flatMapLatest { p -> watch.continueWatching(p?.id) }.collect { cont -> _state.update { it.copy(cont = cont) } }
        }
        // The rest is rebuilt only when the profile, its favourites, its teams or the channel list change.
        viewModelScope.launch {
            profile.flatMapLatest<ProfileEntity?, Inputs> { p ->
                val teams: Flow<List<FollowedTeamEntity>> = p?.let { db.teams().observe(it.id) } ?: flowOf(emptyList())
                combine(live.favouriteKeys(p?.id), teams, indexer.version) { favs, t, v -> Inputs(p, favs, t.map { it.teamId }.toSet(), v) }
            }.distinctUntilChanged().collect { i ->
                inputs = i
                loadJob?.cancel()
                loadJob = launch { load(i, full = true) }
            }
        }
        // Clocks, scores and what's on move on: refresh the live parts every minute, only while Home is shown.
        viewModelScope.launch {
            while (true) {
                delay(60_000)
                val i = inputs ?: continue
                if (_state.subscriptionCount.value == 0 || loadJob?.isActive == true) continue
                loadJob = launch { load(i, full = false) }
            }
        }
    }

    /**
     * [full]: chapters, hero and library rows too. The minute refresh keeps the chapter order and only updates
     * games, what's on and the hero game, so nothing moves under the user's focus.
     */
    private suspend fun load(i: Inputs, full: Boolean) = coroutineScope {
        val (p, favs, teamIds) = i
        val now = System.currentTimeMillis()
        val genres = runCatching { channelsByGenre(p, i.version) }.getOrDefault(emptyMap())
        val gamesJob = async { runCatching { games(p, teamIds, genres, now) }.getOrDefault(emptyList()) }
        val liveRow = async { runCatching { withNow(liveRow(p, favs), now) }.getOrDefault(emptyList()) }
        val hasSources = if (full) live.sourceCount() > 0 else _state.value.hasSources

        val games = gamesJob.await()
        val followedLive = games.any { it.followed && soon(it.game, now) }
        val chapters = if (full) {
            val ctx = HomeContext(Interest.decode(p?.interests), kids = p?.kids == true, followsTeams = teamIds.isNotEmpty(), followedLive = followedLive, hour = LocalTime.now().hour)
            HomeOrderer.chapters(ctx)
        } else _state.value.chapters
        val sportsFirst = chapters.firstOrNull() == HomeChapter.SPORTS
        val heroGames = (games.filter { it.followed && soon(it.game, now) } + games.filter { sportsFirst && it.game.status == GameStatus.LIVE })
            .distinctBy { it.game.id }.take(4)
        val heroGame = heroGames.firstOrNull()
        val news = async { if (HomeChapter.NEWS in chapters) withNow(genres[ChannelGenre.NEWS].orEmpty().take(12), now, next = true) else emptyList() }
        val sportsCh = async { if (HomeChapter.SPORTS in chapters) withNow(genres[ChannelGenre.SPORTS].orEmpty().take(12), now) else emptyList() }
        val newsList = news.await()
        // The hero kind is chosen once per load; the minute refresh never swaps it under the user.
        val heroKind = if (full) HomeOrderer.hero(chapters, hasGame = heroGame != null, hasNews = newsList.isNotEmpty()) else _state.value.heroKind
        _state.update {
            it.copy(
                loading = false, hasSources = hasSources, chapters = chapters, heroKind = heroKind,
                games = games, heroGame = if (full) heroGame else games.firstOrNull { g -> g.game.id == it.heroGame?.game?.id } ?: it.heroGame, // same game, new score
                heroGames = if (full || heroKind != HeroKind.GAME) heroGames else heroGames.ifEmpty { it.heroGames },
                news = newsList, live = liveRow.await(), sportsChannels = sportsCh.await(), nowMs = now,
            )
        }
        if (!full) return@coroutineScope
        // Library rows can wait for the index; they fill in as they arrive.
        if (_state.value.newest.isEmpty()) _state.update { it.copy(newestLoading = true) }
        val movies = async { runCatching { vod.newest(VodType.MOVIE, p, 16) }.getOrDefault(emptyList()) }
        val series = async { if (HomeChapter.SERIES in chapters || HomeChapter.KIDS in chapters) runCatching { vod.newest(VodType.SERIES, p, 16) }.getOrDefault(emptyList()) else emptyList() }
        val top = async {
            if (HomeChapter.POPULAR in chapters) runCatching { vod.page(vod.limited(LibraryFilter(VodType.MOVIE, sort = LibrarySort.RATING), p), 0, 10) }.getOrDefault(emptyList()) else emptyList()
        }
        val docs = async {
            if (HomeChapter.DOCUMENTARIES in chapters) runCatching { vod.page(vod.limited(LibraryFilter(VodType.MOVIE, genre = DOC_GENRE), p), 0, 16) }.getOrDefault(emptyList()) else emptyList()
        }
        _state.update { it.copy(newest = movies.await(), newestLoading = false) }
        _state.update { it.copy(series = series.await(), topRated = top.await(), docs = docs.await()) }
    }

    /** Live now or kicking off within 30 minutes. */
    private fun soon(g: Game, now: Long) = g.status == GameStatus.LIVE || (g.status == GameStatus.SCHEDULED && g.kickoffMs - now in 0..30 * 60_000L)

    /** Today's games: followed live first, then live, upcoming, finished; each with its ranked channels. */
    private suspend fun games(p: ProfileEntity?, teamIds: Set<String>, genres: Map<ChannelGenre, List<LiveChannel>>, now: Long): List<GameItem> {
        if (p?.kids == true) return emptyList()
        val games = feed.games(now - 12 * HOUR, now + 18 * HOUR)
        if (games.isEmpty()) return emptyList()
        val sports = genres[ChannelGenre.SPORTS].orEmpty().take(80)
        val from = games.minOf { it.kickoffMs } - HOUR
        val to = games.maxOf { it.kickoffMs } + HOUR
        val guide = live.programmes(sports.mapNotNull { it.epgId }, from, to)
        val candidates = sports.map { c ->
            ChannelForGame(c.key, c.name, c.group, guide[c.epgId].orEmpty().map { GuideSlot(it.title, it.startMs, it.stopMs) })
        }
        val byKey = sports.associateBy { it.key }
        return games.map { g ->
            GameItem(g, GameChannelRanker.rank(g, candidates).mapNotNull { r -> byKey[r.key]?.let { GameChannel(it, r.confidence) } }, g.involves(teamIds), setOf(g.home.id, g.away.id).intersect(teamIds))
        }.sortedWith(
            compareBy<GameItem>(
                { !(it.followed && it.game.status == GameStatus.LIVE) },
                { when (it.game.status) { GameStatus.LIVE -> 0; GameStatus.SCHEDULED -> 1; GameStatus.FINISHED -> 2 } },
                { !it.followed },
                { it.game.kickoffMs },
            ),
        ).take(10)
    }

    private var genreCache: Triple<Long?, Int, Map<ChannelGenre, List<LiveChannel>>>? = null

    /** News, sports and documentary channels, from groups whose names say so (several languages). Rebuilt after a sync. */
    private suspend fun channelsByGenre(p: ProfileEntity?, version: Int): Map<ChannelGenre, List<LiveChannel>> {
        genreCache?.takeIf { it.first == p?.id && it.second == version }?.let { return it.third }
        val out = HashMap<ChannelGenre, MutableList<LiveChannel>>()
        live.groups(p).mapNotNull { (it.group as? LiveGroup.Named)?.name }.forEach { name ->
            val g = ChannelGenres.of(name, "") ?: return@forEach
            val list = out.getOrPut(g) { ArrayList() }
            if (list.size < 120) list += live.channels(LiveGroup.Named(name), p, LiveSort.NUMBER).take(120 - list.size)
        }
        return out.also { genreCache = Triple(p?.id, version, it) }
    }

    private suspend fun withNow(channels: List<LiveChannel>, now: Long, next: Boolean = false): List<ChannelNow> = coroutineScope {
        if (channels.isEmpty()) return@coroutineScope emptyList()
        val on = live.onNow(channels, now)
        if (!next) return@coroutineScope channels.map { c -> ChannelNow(c, on[c.key]) }
        // Next programme and description: one small query per channel, run side by side.
        channels.map { c ->
            async {
                val up = runCatching { live.upcoming(c, now) }.getOrDefault(emptyList())
                val cur = up.firstOrNull { it.startMs <= now }
                ChannelNow(c, on[c.key], up.firstOrNull { it.startMs > now }?.title, cur?.description)
            }
        }.awaitAll()
    }

    /** Live now: the profile's favourite channels, then the ones it watched last. */
    private suspend fun liveRow(p: ProfileEntity?, favs: List<String>): List<LiveChannel> {
        val pid = p?.id ?: return emptyList()
        val fav = favs.take(10).mapNotNull { live.channel(it) }
        val recent = live.recent(pid, 10)
        return (fav + recent).distinctBy { it.key }.take(10)
    }

    /** The news hero plays its channel muted, as Live TV's preview does. */
    fun preview(channel: LiveChannel) {
        val s = player.state.value
        if (s.mode == PlayMode.PREVIEW && s.channel?.key == channel.key) return // already playing: no restart
        player.play(channel, PlayMode.PREVIEW)
    }

    /** Leaving Home stops the muted preview, unless the player took it over full screen. */
    fun stopPreview() {
        val s = player.state.value
        if (s.mode == PlayMode.PREVIEW && s.channel != null && s.replay == null && s.vod == null) player.stop()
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

    private companion object {
        const val HOUR = 60 * 60_000L
        const val DOC_GENRE = "Documentary"
    }
}
