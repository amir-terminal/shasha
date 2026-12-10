package app.shasha.tv.ui.screens.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.model.VodType
import app.shasha.core.service.ChannelHabits
import app.shasha.core.service.DisplayNames
import app.shasha.core.service.NameNormalizer
import app.shasha.core.service.HeroKind
import app.shasha.core.sports.EventImportance
import app.shasha.core.sports.Follows
import app.shasha.core.sports.TonightSlide
import app.shasha.core.sports.EventSkin
import app.shasha.core.sports.HeroReason
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.RowFilter
import app.shasha.core.sports.RowFilters
import app.shasha.core.service.HomeChapter
import app.shasha.core.service.HomeContext
import app.shasha.core.service.HomeOrderer
import app.shasha.core.service.Interest
import app.shasha.core.service.LibraryFilter
import app.shasha.core.service.LibrarySort
import app.shasha.core.sports.ChannelConfidence
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.SportsFeed
import app.shasha.tv.ui.design.DesignData
import app.shasha.tv.data.ChannelIndexer
import app.shasha.tv.data.ContinueItem
import app.shasha.tv.data.LibraryItem
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.data.LiveGroup
import app.shasha.tv.data.LiveRepository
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
import app.shasha.tv.playback.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

/**
 * A channel that may show a game, most confident first. Every copy is listed (not merged) so the viewer can pick
 * the quality or source: [tags] are the quality tags pulled from the provider's name ("HD", "4K"), [source] the
 * source's name.
 */
data class GameChannel(val channel: LiveChannel, val confidence: ChannelConfidence, val tags: Set<String> = emptySet(), val source: String? = null)

/** A game card: the game, its ranked channels, and whether the profile follows one of the teams. */
data class GameItem(val game: Game, val channels: List<GameChannel>, val followed: Boolean, val starred: Set<String> = emptySet()) {
    val best: GameChannel? get() = channels.firstOrNull()
}

/** A live channel with what's on now and what's next (Most watched channels). */
data class ChannelNow(val channel: LiveChannel, val now: OnNow?, val next: String? = null, val description: String? = null)

/** The rating on a 10-point scale: some providers rate out of 100 ("63.3"). */
fun LibraryItem.score10(): Double? = rating?.toDoubleOrNull()?.takeIf { it > 0 }?.let { if (it > 10) it / 10 else it }

/** A perfect 10 (or a 0) with nothing to back it is a panel's placeholder, not a rating: left out of rankings. */
fun LibraryItem.trusted(): Boolean = score10().let { it != null && it > 0.0 && it < 10.0 }

/** "8.4" for a badge. */
fun LibraryItem.scoreLabel(): String? = score10()?.let { String.format(java.util.Locale.ROOT, "%.1f", it) }

/** A guide entry for On tonight: what, on which channel, when. */
data class GuideItem(val channel: LiveChannel, val title: String, val startMs: Long, val stopMs: Long, val image: String?) {
    fun onAt(t: Long) = startMs <= t && t < stopMs
}

/** A title the profile finished (Watch again). */
data class WatchedItem(val ref: TitleRef, val title: String, val image: String?, val series: Boolean, val sourceKind: app.shasha.core.model.SourceKind?)

/** The Spotlight banner: a title worth a whole slot, with its synopsis. */
data class Spotlight(val item: LibraryItem, val plot: String?, val runtimeMin: Int?)

/**
 * One hero slide (10.1): a game with its skin and why it leads; a clash (10.3) carries the other game as [partner].
 * [reason] is null for a live game shown only because Sports leads.
 */
data class HeroSlide(val item: GameItem, val skin: EventSkin, val reason: HeroReason?, val partner: GameItem? = null, val games: app.shasha.core.sports.GamesDay? = null) {
    val id get() = item.game.id

    companion object {
        /** The Games' green as the stand-in team's colour (ARGB). */
        private const val GAMES_TONE = 0xFF7FD49BL

        /** 10.4: the Games' slide. Its game stands in for the day (the slide tabs and the carousel key on it). */
        fun games(day: app.shasha.core.sports.GamesDay, nowMs: Long): HeroSlide {
            val country = app.shasha.core.sports.Team("games:${day.country}", day.country, day.country.take(3).uppercase(), GAMES_TONE)
            val next = app.shasha.core.sports.GamesPlan.yoursNext(day, nowMs, 1).firstOrNull()?.startMs ?: nowMs
            val g = Game("games:${day.name}:${day.day}", app.shasha.core.sports.SportKind.ATHLETICS, day.name, country, country, GameStatus.SCHEDULED, next)
            return HeroSlide(GameItem(g, emptyList(), followed = true), EventSkin.MATCH_NIGHT, null, games = day)
        }
    }
}

/** One sport's row on Home (10.1): its games in the row's order and the chips over it. */
data class SportRowUi(val sport: app.shasha.core.sports.SportKind, val games: List<GameItem>, val filters: List<RowFilter>)

/** What Home shows (03-01), in chapters ordered for the profile by [HomeOrderer]. */
data class HomeUiState(
    val loading: Boolean = true,
    val hasSources: Boolean = true,
    val chapters: List<HomeChapter> = emptyList(),
    /** 10.5: the rows Home shows, in the profile's Edit Home order (the Sports chapter is a row per sport). */
    val rows: List<app.shasha.core.service.HomeRowId> = emptyList(),
    val heroKind: HeroKind = HeroKind.TITLE,
    val cont: List<ContinueItem> = emptyList(),
    /** Recently added movies: the hero when nothing is in progress, and the Movies chapter. */
    val newest: List<LibraryItem> = emptyList(),
    val topRated: List<LibraryItem> = emptyList(),
    val series: List<LibraryItem> = emptyList(),
    val games: List<GameItem> = emptyList(),
    val heroGame: GameItem? = null,
    /** Slides the hero turns through: the importance score's slides, then live games when Sports leads. */
    val heroSlides: List<HeroSlide> = emptyList(),
    /** 10.2: card times, tale of the tape and photos for fight slides, by game id. */
    val fights: Map<String, FightNight> = emptyMap(),
    /** Football slides' details (head-to-head, fresher form and positions), by game id. */
    val matchFacts: Map<String, Game> = emptyMap(),
    /** The Sports chapter: one row per followed sport, the main one first (10.1). */
    val sportRows: List<SportRowUi> = emptyList(),
    /** The profile's follows, for the rows' "My teams" chip. */
    val follows: Follows = Follows(),
    /**
     * Most watched channels: only the ones the profile keeps coming back to ([app.shasha.core.service.ChannelHabits]);
     * empty until at least three qualify. One per channel (HD / 4K / RAW copies merged).
     */
    val live: List<ChannelNow> = emptyList(),
    /** On tonight: what's on the most watched channels from now to the end of tomorrow. */
    val tonight: List<GuideItem> = emptyList(),
    /** Midnight tonight (ms), so the day chips agree with the guide's day. */
    val midnightMs: Long = 0,
    val watchAgain: List<WatchedItem> = emptyList(),
    /** "Because you finished X": X and titles from the same group, none seen yet. */
    val becauseOf: String? = null,
    val because: List<LibraryItem> = emptyList(),
    /** Rated 8+ and not watched by this profile. */
    val rated: List<LibraryItem> = emptyList(),
    val spotlight: Spotlight? = null,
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
    private val gamesFeed: app.shasha.core.sports.GamesFeed,
    private val indexer: ChannelIndexer,
    private val liveSession: app.shasha.tv.data.LiveSession,
    private val gameWatch: app.shasha.tv.playback.GameWatch,
    private val gameChannels: app.shasha.tv.data.GameChannels,
    val player: PlayerController,
    profiles: ProfileRepository,
    profileSession: ProfileSession,
    settingsRepo: SettingsRepo,
    replays: app.shasha.tv.data.ReplayRepository,
) : ViewModel() {
    /** The profile's reminders (3.3: OK on a game that hasn't started sets one). */
    val reminders: StateFlow<Set<app.shasha.tv.data.ProgrammeKey>> = profileSession.activeId.flatMapLatest { replays.reminders(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    fun reminderKey(item: GameItem): app.shasha.tv.data.ProgrammeKey? = item.best?.let { app.shasha.tv.data.ProgrammeKey(it.channel.key, item.game.kickoffMs) }

    /** A reminder on the game's best channel a minute before kick-off (as in Sports week), or off again. */
    fun toggleReminder(item: GameItem) {
        val pid = profile.value?.id ?: return
        val best = item.best ?: return
        val g = item.game
        viewModelScope.launch {
            if (app.shasha.tv.data.ProgrammeKey(best.channel.key, g.kickoffMs) !in reminders.value)
                db.replay().putReminder(app.shasha.tv.data.db.ReminderEntity(pid, best.channel.key, g.kickoffMs, g.kickoffMs + (g.lengthMin + 30) * 60_000L,
                    "${g.home.name} – ${g.away.name}", best.channel.name))
            else db.replay().removeReminder(pid, best.channel.key, g.kickoffMs)
        }
    }

    private val fightsAsked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val factsAsked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** The match night hero's facts: each football slide still to come asks its details once (the last meetings are only there). */
    private fun matchFacts(slides: List<HeroSlide>) {
        slides.filter { it.games == null && it.item.game.sport == app.shasha.core.sports.SportKind.FOOTBALL && it.item.game.status == GameStatus.SCHEDULED }
            .map { it.item.game.id }.filter { factsAsked.add(it) }.forEach { id ->
                viewModelScope.launch {
                    val d = runCatching { feed.game(id) }.getOrNull() ?: return@launch
                    _state.update { it.copy(matchFacts = it.matchFacts + (id to d)) }
                }
            }
    }

    /**
     * 10.2: for each fight slide, the main card's start (the card's latest start: prelims come earlier), the main
     * event's walkout (about 25 min per main-card bout before it), then the full tale of the tape and both fighters'
     * photos and belts, asked once per bout.
     */
    private fun fightNights(slides: List<HeroSlide>, games: List<GameItem>) {
        slides.filter { it.skin == EventSkin.FIGHT_NIGHT }.forEach { s ->
            val g = s.item.game
            DesignData.demoFight(g)?.let { d -> _state.update { it.copy(fights = it.fights + (g.id to d)) }; return@forEach }
            val card = g.id.substringBeforeLast(':') + ":"
            val bouts = games.map { it.game }.filter { it.id.startsWith(card) }.ifEmpty { listOf(g) }
            val mainCard = bouts.maxOf { it.kickoffMs }.coerceAtLeast(g.kickoffMs)
            val onMain = bouts.count { it.kickoffMs == mainCard }
            val main = g.round?.contains("Main event", ignoreCase = true) == true
            val mainEvent = if (main && onMain > 1) mainCard + (onMain - 1) * 25 * 60_000L else null
            _state.update { st -> st.copy(fights = st.fights + (g.id to (st.fights[g.id] ?: FightNight(mainCard)).copy(mainCardMs = mainCard, mainEventMs = mainEvent))) }
            if (!fightsAsked.add(g.id)) return@forEach
            viewModelScope.launch {
                val tape = async { runCatching { feed.game(g.id)?.tape }.getOrNull() }
                val home = async { runCatching { feed.athlete(g.home.id) }.getOrNull() }
                val away = async { runCatching { feed.athlete(g.away.id) }.getOrNull() }
                val t = tape.await(); val h = home.await(); val a = away.await()
                _state.update { st ->
                    val f = st.fights[g.id] ?: FightNight(mainCard)
                    st.copy(fights = st.fights + (g.id to f.copy(tape = t ?: f.tape, homePhoto = h?.photoUrl, awayPhoto = a?.photoUrl,
                        homeChampion = h?.belts.orEmpty().isNotEmpty(), awayChampion = a?.belts.orEmpty().isNotEmpty())))
                }
            }
        }
    }

    /** 3.3 clash: pin [teamId] so it wins the hero when games clash, or unpin with null (one pin per profile). */
    fun pinTeam(teamId: String?) {
        val pid = profile.value?.id ?: return
        viewModelScope.launch { if (teamId == null) db.teams().unpinAll(pid) else db.teams().pinOnly(pid, teamId) }
    }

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
    private data class Inputs(val p: ProfileEntity?, val favs: List<String>, val follows: Follows, val version: Int)
    private var inputs: Inputs? = null

    /** A profile's follows for the importance score: teams (the pinned one too) and leagues with their modes. */
    private fun followsOf(teams: List<FollowedTeamEntity>, comps: List<app.shasha.tv.data.db.FollowedCompetitionEntity>) = Follows(
        teams = teams.mapTo(HashSet()) { it.teamId },
        competitions = comps.associate { it.competitionId to (runCatching { app.shasha.core.sports.FollowMode.valueOf(it.mode) }.getOrNull() ?: app.shasha.core.sports.FollowMode.ALL) },
        pinnedTeam = teams.firstOrNull { it.pinned }?.teamId,
    )

    init {
        // Continue watching changes every few seconds while something plays: it only updates its own row.
        viewModelScope.launch {
            profile.flatMapLatest { p -> watch.continueWatching(p?.id) }.collect { cont -> _state.update { it.copy(cont = cont) } }
        }
        // The rest is rebuilt only when the profile, its favourites, its teams or the channel list change.
        viewModelScope.launch {
            profile.flatMapLatest<ProfileEntity?, Inputs> { p ->
                val teams: Flow<List<FollowedTeamEntity>> = p?.let { db.teams().observe(it.id) } ?: flowOf(emptyList())
                val comps = p?.let { db.teams().observeCompetitions(it.id) } ?: flowOf(emptyList())
                combine(live.favouriteKeys(p?.id), teams, comps, indexer.version) { favs, t, c, v ->
                    Inputs(p, favs, followsOf(t, c), v)
                }
            }.distinctUntilChanged().collect { i ->
                inputs = i
                loadJob?.cancel()
                loadJob = launch(Dispatchers.Default) { load(i, full = true) }
            }
        }
        // Clocks, scores and what's on move on: refresh the live parts every minute, only while Home is shown.
        viewModelScope.launch {
            while (true) {
                delay(60_000)
                val i = inputs ?: continue
                if (_state.subscriptionCount.value == 0 || loadJob?.isActive == true) continue
                loadJob = launch(Dispatchers.Default) { load(i, full = false) }
            }
        }
    }

    /**
     * [full]: chapters, hero and library rows too. The minute refresh keeps the chapter order and only updates
     * games, what's on and the hero game, so nothing moves under the user's focus.
     */
    private suspend fun load(i: Inputs, full: Boolean) = coroutineScope {
        val (p, _, follows) = i
        val now = System.currentTimeMillis()
        val gamesJob = async { runCatching { games(p, follows, now) }.getOrDefault(emptyList()) }
        val mine = runCatching { mostWatched(p) }.getOrDefault(emptyList())
        val liveRow = async { runCatching { withNow(mine, now) }.getOrDefault(emptyList()) }
        val hasSources = if (full) live.sourceCount() > 0 else _state.value.hasSources

        val games = gamesJob.await()
        val followedLive = games.any { it.followed && soon(it.game, now) }
        val chapters = if (full) {
            val ctx = HomeContext(Interest.decode(p?.interests), kids = p?.kids == true, followsTeams = !follows.isEmpty, followedLive = followedLive)
            HomeOrderer.chapters(ctx)
        } else _state.value.chapters
        val sportsFirst = chapters.firstOrNull() == HomeChapter.SPORTS
        // Importance score (sports doc › system 2): the hero is the top slide, a clash is one slide with both games.
        val byId = games.associateBy { it.game.id }
        val slides = EventImportance.slides(games.map { it.game }, follows, now, java.time.ZoneId.systemDefault())
        // Debug: a real bout by id, with its card (the bouts around it) for the main-card times.
        val bout = DesignData.demoBout?.takeIf { app.shasha.tv.BuildConfig.DEBUG }?.let { id -> runCatching { feed.game(id) }.getOrNull() }
        val boutCard = bout?.let { b -> runCatching { feed.games(b.kickoffMs - 8 * HOUR, b.kickoffMs + HOUR) }.getOrDefault(emptyList()).map { GameItem(it, emptyList(), false) } }.orEmpty()
        val demo = bout?.let { listOf(HeroSlide(GameItem(it, emptyList(), true), EventSkin.FIGHT_NIGHT, HeroReason.YourTeam(it.home))) }
            ?: if (app.shasha.tv.BuildConfig.DEBUG) DesignData.demoSlides(now) else null
        // 10.4: while the Games are on, their slide leads.
        val gamesDay = if (demo == null) runCatching { gamesFeed.today(now) }.getOrNull() else null
        val heroSlides = demo ?: (listOfNotNull(gamesDay?.let { HeroSlide.games(it, now) }) + slides.mapNotNull { s ->
            when (s) {
                is TonightSlide.Single -> byId[s.game.id]?.let { HeroSlide(it, s.skin, EventImportance.reason(s.game, follows)) }
                is TonightSlide.Clash -> byId[s.first.id]?.let { HeroSlide(it, EventSkin.MATCH_NIGHT, HeroReason.Clash, byId[s.second.id]) }
            }
        } + games.filter { sportsFirst && it.game.status == GameStatus.LIVE }.map { HeroSlide(it, EventImportance.skin(it.game), EventImportance.reason(it.game, follows)) })
            .distinctBy { it.id }.let { all -> val partners = all.mapNotNullTo(HashSet<String>()) { it.partner?.game?.id }; all.filter { it.id !in partners } }.take(4)
        val heroGame = heroSlides.firstOrNull()?.item
        // 10.5 Edit Home: the profile's order and modes over Home's own; a sport set to Always shows even with nothing on.
        val layout = app.shasha.core.service.HomeLayout.decode(p?.homeLayout)
        val found = sportRows(games, follows, now).associateBy { it.sport }
        // Sports from Edit Home count too: a sport set to Always shows its row before anything is followed.
        val sports = (followedSports(follows).ifEmpty { found.keys.toList() } + layout.rows.mapNotNull { (it.id as? app.shasha.core.service.HomeRowId.Sport)?.sport }).distinct()
        val prefs = app.shasha.core.service.HomeLayouts.merge(layout.rows, app.shasha.core.service.HomeLayouts.defaults(chapters, sports))
        val shownRows = prefs.filter { pref ->
            val r = (pref.id as? app.shasha.core.service.HomeRowId.Sport)?.let { found[it.sport] }
            val st = if (pref.id is app.shasha.core.service.HomeRowId.Chapter) app.shasha.core.service.RowState(hasContent = true)
                else app.shasha.core.service.RowState(hasContent = r?.games?.isNotEmpty() == true, live = r?.games?.any { it.game.status == GameStatus.LIVE } == true)
            app.shasha.core.service.HomeLayouts.visible(pref, st)
        }.map { it.id }
        val sportRows = shownRows.filterIsInstance<app.shasha.core.service.HomeRowId.Sport>().map { id -> found[id.sport] ?: SportRowUi(id.sport, emptyList(), listOf(RowFilter.All)) }
        val tonight = async { runCatching { tonight(mine, now) }.getOrDefault(emptyList()) }
        // The hero kind is chosen once per load; the minute refresh never swaps it under the user.
        // Edit Home › Switch automatically on big nights: a followed event takes the hero even when films lead.
        val bigNight = demo != null || layout.autoBigNights && (slides.isNotEmpty() || gamesDay != null) && heroGame != null
        val heroKind = if (full) (if (bigNight) HeroKind.GAME else HomeOrderer.hero(chapters, hasGame = heroGame != null)) else _state.value.heroKind
        _state.update {
            it.copy(
                loading = false, hasSources = hasSources, chapters = chapters, rows = if (full) shownRows else it.rows.ifEmpty { shownRows }, heroKind = heroKind,
                games = games, heroGame = if (full) heroGame else games.firstOrNull { g -> g.game.id == it.heroGame?.game?.id } ?: it.heroGame, // same game, new score
                heroSlides = if (full || heroKind != HeroKind.GAME) heroSlides else heroSlides.ifEmpty { it.heroSlides },
                sportRows = sportRows, follows = follows,
                live = liveRow.await(), nowMs = now,
                tonight = tonight.await(), midnightMs = midnight(now),
            )
        }
        fightNights(heroSlides, games + boutCard)
        matchFacts(heroSlides)
        if (!full) return@coroutineScope
        // Library rows can wait for the index; they fill in as they arrive.
        if (_state.value.newest.isEmpty()) _state.update { it.copy(newestLoading = true) }
        val movies = async { runCatching { vod.newest(VodType.MOVIE, p, 16) }.getOrDefault(emptyList()) }
        val series = async { runCatching { vod.newest(VodType.SERIES, p, 16) }.getOrDefault(emptyList()) }
        // Best rated first: Top 10, Rated 8+ and the Spotlight all come from this one page.
        val byRating = async { runCatching { vod.page(vod.limited(LibraryFilter(VodType.MOVIE, sort = LibrarySort.RATING), p), 0, 60) }.getOrDefault(emptyList()) }
        val history = async { p?.let { runCatching { db.watch().observeRecent(it.id, 300).first() }.getOrNull() }.orEmpty() }
        _state.update { it.copy(newest = movies.await(), newestLoading = false) }
        val rows = history.await()
        val seen = rows.mapTo(HashSet()) { it.titleKey }
        val finished = rows.filter { it.durationMs > 0 && it.positionMs >= it.durationMs * 9 / 10 }.distinctBy { it.titleKey }
        val watchAgain = finished.mapNotNull { r -> TitleRef.decode(r.ref)?.let { WatchedItem(it, r.title, r.backdrop ?: r.poster, WatchRepository.isSeries(r), r.sourceKind?.let { k -> runCatching { app.shasha.core.model.SourceKind.valueOf(k) }.getOrNull() }) } }.take(12)
        val lastMovie = watchAgain.firstOrNull { !it.series }
        val because = lastMovie?.let { w -> runCatching { vod.similar(w.ref, 20) }.getOrDefault(emptyList()).filter { it.ref.key !in seen }.take(12) }.orEmpty()
        val top = byRating.await()
        val rated = top.filter { (it.score10() ?: 0.0) >= 8.0 && it.trusted() && it.ref.key !in seen }.take(16)
        val candidates = (rated + movies.await()).filter { it.ref.key !in seen }
        val pick = candidates.firstOrNull { it.backdrop != null } ?: candidates.firstOrNull { it.poster != null }
        val spotlight = pick?.let { m -> runCatching { vod.details(m.ref) }.getOrNull().let { d -> Spotlight(m, d?.plot, d?.runtimeMin) } }
        _state.update {
            it.copy(
                series = series.await(), topRated = if (HomeChapter.POPULAR in chapters) top.filter { it.trusted() }.take(10) else emptyList(),
                watchAgain = watchAgain, becauseOf = lastMovie?.title?.takeIf { because.size >= 3 }, because = if (because.size >= 3) because else emptyList(),
                rated = rated, spotlight = spotlight,
            )
        }
    }

    /**
     * One row per sport the profile follows (main sport always, the others while something of theirs is on);
     * without follows, one row for the sport with the most games.
     */
    private fun followedSports(follows: Follows) = FollowCatalog.sports(follows.teams.mapNotNull(FollowCatalog::sportOfId), follows.competitions.keys)

    private fun sportRows(games: List<GameItem>, follows: Follows, now: Long): List<SportRowUi> {
        if (games.isEmpty()) return emptyList()
        val followed = followedSports(follows)
        val sports = followed.ifEmpty { games.groupingBy { it.game.sport }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(1) }
        val byId = games.associateBy { it.game.id }
        return EventImportance.rows(games.map { it.game }, follows, sports, now).mapNotNull { r ->
            val items = r.games.mapNotNull { byId[it.id] }
            if (items.isEmpty()) null else SportRowUi(r.sport, items, RowFilters.options(r, follows))
        }
    }

    /** Live now or kicking off within 30 minutes. */
    private fun soon(g: Game, now: Long) = g.status == GameStatus.LIVE || (g.status == GameStatus.SCHEDULED && g.kickoffMs - now in 0..30 * 60_000L)

    /** Today's games still to watch: followed live first, then live, then upcoming; each with its ranked channels. Finished games are left out. */
    private suspend fun games(p: ProfileEntity?, follows: Follows, now: Long): List<GameItem> {
        if (p?.kids == true) return emptyList()
        val games = feed.games(now - 12 * HOUR, now + 18 * HOUR).filter { it.status != GameStatus.FINISHED }
        _scoresPausedUntil.value = pausedBySport()
        return gameChannels.items(p, follows, games).sortedWith(
            compareBy<GameItem>(
                { !(it.followed && it.game.status == GameStatus.LIVE) },
                // Games the viewer can tune to before ones none of their channels shows ("on your channels").
                { it.channels.isEmpty() },
                { it.game.status != GameStatus.LIVE },
                { !it.followed },
                // Then the feed's own order (the leagues people watch most first): the sort is stable.
            ),
        ).take(10)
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

    /** Midnight at the end of today, local time. */
    private fun midnight(now: Long): Long = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().plusDays(1)
        .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** On tonight: what's on now and later today and tomorrow, at most four entries a channel, soonest first. */
    private suspend fun tonight(channels: List<LiveChannel>, now: Long): List<GuideItem> {
        val withGuide = merged(channels.filter { it.epgId != null }).take(30)
        if (withGuide.isEmpty()) return emptyList()
        val guide = live.programmes(withGuide.mapNotNull { it.epgId }, now, midnight(now) + 24 * HOUR)
        return withGuide.flatMap { c ->
            guide[c.epgId].orEmpty().filter { it.stopMs > now }.sortedBy { it.startMs }.take(4).map { GuideItem(c, it.title, it.startMs, it.stopMs, it.icon) }
        }.sortedBy { it.startMs }.take(80)
    }

    /**
     * Most watched channels: the ones this profile keeps coming back to, copies of one channel merged. Hidden
     * (empty) until [ChannelHabits.MIN_ROW] qualify, so a new profile never sees a row of one random channel.
     */
    private suspend fun mostWatched(p: ProfileEntity?): List<LiveChannel> {
        val pid = p?.id ?: return emptyList()
        if (p.kids) return emptyList()
        return merged(live.mostWatched(pid, 24)).take(12).takeIf { it.size >= ChannelHabits.MIN_ROW }.orEmpty()
    }

    /**
     * One entry per channel: providers list "Sky Sports News ᴴᴰ", "… ᴿᴬᵂ", "UK: … FHD" as separate channels.
     * The first copy wins (the list is already in the order the profile cares about), and its name is the
     * cleaned display name.
     */
    private fun merged(channels: List<LiveChannel>): List<LiveChannel> {
        val seen = HashSet<String>()
        return channels.mapNotNull { c ->
            val clean = DisplayNames.channel(c.name).text
            if (seen.add(NameNormalizer.channelKey(clean))) c.copy(name = clean) else null
        }
    }

    /** Loads the hero's year, genre, length and synopsis for [ref] a moment after focus settles. */
    /**
     * Play [channel] for [item]: the player's channel list becomes the game's channels (so ▲▼ and CH± switch
     * between them) and the score stays on screen whatever is playing.
     */
    fun watchGame(item: GameItem, channel: GameChannel) {
        liveSession.list = item.channels.map { it.channel }
        liveSession.listGroup = LiveGroup.Named(item.game.home.name + " – " + item.game.away.name)
        liveSession.focusKey = channel.channel.key
        gameWatch.follow(item.game)
    }

    private val _scoresPausedUntil = MutableStateFlow<Map<app.shasha.core.sports.SportKind, Long>>(emptyMap())
    /** Sports whose requests for the day are used up, and when their scores update again. */
    val scoresPausedUntil: StateFlow<Map<app.shasha.core.sports.SportKind, Long>> = _scoresPausedUntil.asStateFlow()

    private fun pausedBySport() = app.shasha.core.sports.SportKind.entries.mapNotNull { k -> feed.resumeAtFor(k)?.let { k to it } }.toMap()

    private val _gameDetail = MutableStateFlow<Map<String, Game>>(emptyMap())
    /** Games with their events and stats, fetched when their panel opens. */
    val gameDetail: StateFlow<Map<String, Game>> = _gameDetail.asStateFlow()

    fun loadGame(id: String) {
        viewModelScope.launch {
            runCatching { feed.game(id) }.getOrNull()?.let { g -> _gameDetail.update { it + (id to g) } }
            _scoresPausedUntil.value = pausedBySport()
        }
    }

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
    }
}
