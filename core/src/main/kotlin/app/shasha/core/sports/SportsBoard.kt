package app.shasha.core.sports

/** A tab over the Sports screen (6.1): what the profile follows across sports, or one sport. */
sealed interface SportsTab {
    data object ForYou : SportsTab
    data class Of(val sport: SportKind) : SportsTab
}

/** One league's games on the day list, with the round its games belong to ("Regular Season - 17"). */
data class LeagueGroup(val competitionId: String?, val competition: String, val round: String?, val games: List<Game>)

/**
 * What the Sports screen (6.1) shows for a tab and a day: up to three live cards, the day's games by league and
 * each followed team's game. Pure and unit-tested; channels are matched in the app.
 */
object SportsBoard {
    const val LIVE_CARDS = 3
    const val SPORT_TABS = 5
    private const val MIN = 60_000L

    /** For you, then the followed sports (main sport first), then other sports with games, most games first. */
    fun tabs(followed: List<SportKind>, games: List<Game>, fields: List<FieldEvent> = emptyList()): List<SportsTab> {
        val withGames = games.groupingBy { it.sport }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        return listOf(SportsTab.ForYou) + (followed + withGames + fields.map { it.sport }).distinct().take(SPORT_TABS).map { SportsTab.Of(it) }
    }

    /** Whether the profile follows [e]: its tour or championship, or one of its drivers or golfers. */
    fun followed(e: FieldEvent, f: Follows): Boolean = e.competitionId in f.competitions || e.entries.any { it.id in f.teams }

    /**
     * Leaderboards for the day list: F1 sessions and golf tournaments in the tab. For you keeps the ones you follow
     * (all while you follow nothing). Ones with your driver or golfer first, then live, then by start.
     */
    fun fields(events: List<FieldEvent>, tab: SportsTab, f: Follows): List<FieldEvent> = when (tab) {
        SportsTab.ForYou -> if (f.isEmpty) events else events.filter { followed(it, f) }
        is SportsTab.Of -> events.filter { it.sport == tab.sport }
    }.sortedWith(
        compareByDescending<FieldEvent> { e -> e.entries.any { it.id in f.teams } }
            .thenByDescending { it.status == GameStatus.LIVE }
            .thenBy { it.startMs },
    )

    /** For you is what the profile follows (everything while it follows nothing); a sport tab is all of that sport. */
    fun inTab(games: List<Game>, tab: SportsTab, f: Follows): List<Game> = when (tab) {
        SportsTab.ForYou -> if (f.isEmpty) games else games.filter { EventImportance.followed(it, f) }
        is SportsTab.Of -> games.filter { it.sport == tab.sport }
    }

    /** Live now for you: your teams first, then followed leagues, then by importance and kick-off. */
    fun live(games: List<Game>, tab: SportsTab, f: Follows, nowMs: Long): List<Game> =
        inTab(games, tab, f).filter { it.status == GameStatus.LIVE }
            .sortedWith(compareByDescending<Game> { EventImportance.score(it, f, nowMs) }.thenBy { it.kickoffMs })
            .take(LIVE_CARDS)

    /**
     * The day's games by league, leaving out [except] (the live cards above). Leagues with one of your teams
     * first, then followed leagues, then the feed's order (the leagues people watch most); games by kick-off.
     */
    fun groups(games: List<Game>, tab: SportsTab, f: Follows, except: Set<String> = emptySet()): List<LeagueGroup> {
        val byLeague = LinkedHashMap<String, MutableList<Game>>()
        inTab(games, tab, f).filter { it.id !in except }.forEach { byLeague.getOrPut(it.competitionId ?: it.competition) { ArrayList() } += it }
        return byLeague.values.map { list ->
            val sorted = list.sortedBy { it.kickoffMs }
            LeagueGroup(sorted[0].competitionId, sorted[0].competition, sorted.firstNotNullOfOrNull { it.round }, sorted)
        }.sortedWith(
            compareByDescending<LeagueGroup> { g -> g.games.any { EventImportance.mine(it, f) } }
                .thenByDescending { it.competitionId != null && it.competitionId in f.competitions },
        )
    }

    /** A followed team's game for its tile: live now, else its next kick-off, else its latest result. */
    fun gameFor(teamId: String, games: List<Game>, nowMs: Long): Game? {
        val its = games.filter { it.home.id == teamId || it.away.id == teamId }
        return its.firstOrNull { it.status == GameStatus.LIVE }
            ?: its.filter { it.status == GameStatus.SCHEDULED && it.kickoffMs >= nowMs - 15 * MIN }.minByOrNull { it.kickoffMs }
            ?: its.filter { it.status == GameStatus.FINISHED }.maxByOrNull { it.kickoffMs }
    }
}
