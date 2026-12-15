package app.shasha.core.sports

enum class Outcome { WIN, DRAW, LOSS }

/** A finished game seen from one team: its goals first. */
data class TeamResult(val game: Game, val home: Boolean, val opponent: Team, val goalsFor: Int, val goalsAgainst: Int, val outcome: Outcome)

/** What the last games say: "Unbeaten in 9", "Won the last 4", "3 defeats in a row", "No win in 5". */
enum class StreakKind { WINS, UNBEATEN, LOSSES, WINLESS, NONE }

data class TeamSummary(
    /** Playing now, or the next game. */
    val next: Game?,
    /** The games after [next]. */
    val comingUp: List<Game>,
    /** Newest first. */
    val results: List<TeamResult>,
    /** The last five results, oldest first. */
    val form: List<Outcome>,
    val streak: StreakKind,
    val streakLength: Int,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val played: Int,
    /** The league the team plays its regular season in (`af:140`), for the table and scorers. */
    val mainLeague: String?,
    /** The ground of its home games. */
    val venue: String?,
)

/** A team's games as the Team page shows them. */
object TeamSeason {
    fun summarize(teamId: String, games: List<Game>, nowMs: Long, coming: Int = 4, recent: Int = 5): TeamSummary {
        val mine = games.filter { it.home.id == teamId || it.away.id == teamId }.distinctBy { it.id }.sortedBy { it.kickoffMs }
        val live = mine.firstOrNull { it.status == GameStatus.LIVE }
        // A game whose kick-off passed without a start (delayed) still counts as next for two hours.
        val ahead = mine.filter { it.status == GameStatus.SCHEDULED && it.kickoffMs >= nowMs - 2 * 3_600_000L }
        val next = live ?: ahead.firstOrNull()
        val comingUp = ahead.filter { it.id != next?.id }.take(coming)
        val finished = mine.filter { it.status == GameStatus.FINISHED && it.homeScore != null && it.awayScore != null }.sortedByDescending { it.kickoffMs }
        val all = finished.map { g ->
            val home = g.home.id == teamId
            val f = if (home) g.homeScore!! else g.awayScore!!
            val a = if (home) g.awayScore!! else g.homeScore!!
            TeamResult(g, home, if (home) g.away else g.home, f, a, when { f > a -> Outcome.WIN; f == a -> Outcome.DRAW; else -> Outcome.LOSS })
        }
        val (kind, length) = streak(all.map { it.outcome })
        val leagues = mine.mapNotNull { g -> g.competitionId?.takeIf { g.round?.startsWith("Regular Season", true) == true } }
            .ifEmpty { mine.mapNotNull { it.competitionId } }
        return TeamSummary(
            next = next, comingUp = comingUp, results = all.take(recent), form = all.take(5).map { it.outcome }.reversed(),
            streak = kind, streakLength = length,
            goalsFor = all.sumOf { it.goalsFor }, goalsAgainst = all.sumOf { it.goalsAgainst }, played = all.size,
            mainLeague = leagues.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key,
            venue = mine.filter { it.home.id == teamId }.mapNotNull { it.venue?.takeIf(String::isNotBlank) }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key,
        )
    }

    /** From the newest result back. Runs shorter than [MIN] say nothing. */
    internal fun streak(newestFirst: List<Outcome>): Pair<StreakKind, Int> {
        fun run(p: (Outcome) -> Boolean) = newestFirst.takeWhile(p).size
        val wins = run { it == Outcome.WIN }
        val unbeaten = run { it != Outcome.LOSS }
        val losses = run { it == Outcome.LOSS }
        val winless = run { it != Outcome.WIN }
        return when {
            unbeaten > wins && unbeaten >= MIN -> StreakKind.UNBEATEN to unbeaten
            wins >= MIN -> StreakKind.WINS to wins
            losses >= 2 -> StreakKind.LOSSES to losses
            winless >= MIN -> StreakKind.WINLESS to winless
            else -> StreakKind.NONE to 0
        }
    }

    private const val MIN = 3
}
