package app.shasha.core.sports

/** Alerts for a followed team (Team page pill, 1.6 Hold OK): every goal, the full-time result only, or none. */
enum class AlertLevel { GOALS, FULL_TIME, OFF }

enum class ScoreAlertKind { GOAL, FULL_TIME }

/**
 * One alert for the score toast (05-04). [homeScore]–[awayScore] is the score after it. For a goal, [teamId] is
 * the side that scored and [player] / [minute] come from the feed's event when it sent one.
 */
data class ScoreAlert(
    val gameId: String,
    val kind: ScoreAlertKind,
    val homeScore: Int,
    val awayScore: Int,
    val minute: Int? = null,
    val teamId: String? = null,
    val player: String? = null,
    val penalty: Boolean = false,
)

/**
 * What a profile wants alerts for: each followed team's [AlertLevel], and the followed competitions with alerts
 * on (with their mode). A competition with alerts gives goal alerts for the games its mode keeps.
 */
data class AlertFollows(
    val teams: Map<String, AlertLevel> = emptyMap(),
    val competitions: Map<String, FollowMode> = emptyMap(),
) {
    val isEmpty get() = teams.values.all { it == AlertLevel.OFF } && competitions.isEmpty()
}

/**
 * Goal and full-time alerts (05-04 score toast) from two refreshes of the same game. Pure.
 * - The game's level is the highest of its two teams' levels; a followed competition with alerts counts as GOALS.
 * - GOALS: every new goal, and the result at full time. FULL_TIME: the result only. OFF: nothing.
 * - Nothing on first sight (no earlier refresh), so opening the app doesn't replay a game's goals.
 * - A feed without goal events still alerts from the score going up (no scorer then).
 * - A goal taken back (VAR) is not an alert.
 */
object ScoreAlerts {

    fun level(g: Game, f: AlertFollows): AlertLevel {
        val levels = listOfNotNull(f.teams[g.home.id], f.teams[g.away.id])
        val team = when {
            AlertLevel.GOALS in levels -> AlertLevel.GOALS
            AlertLevel.FULL_TIME in levels -> AlertLevel.FULL_TIME
            else -> AlertLevel.OFF
        }
        if (team == AlertLevel.GOALS) return team
        val league = g.competitionId?.let { f.competitions[it] }?.let { mode ->
            when (mode) {
                FollowMode.ALL -> true
                FollowMode.BIG_ONLY -> EventImportance.isBig(g)
                // "My teams only": the league adds nothing beyond the teams' own levels.
                FollowMode.MY_TEAMS -> false
            }
        } == true
        return if (league) AlertLevel.GOALS else team
    }

    fun alerts(before: Game?, after: Game, f: AlertFollows): List<ScoreAlert> {
        if (before == null) return emptyList()
        val level = level(after, f)
        if (level == AlertLevel.OFF) return emptyList()
        val out = ArrayList<ScoreAlert>()
        val h = after.homeScore ?: 0
        val a = after.awayScore ?: 0
        if (level == AlertLevel.GOALS) {
            val goalsBefore = (before.homeScore ?: 0) + (before.awayScore ?: 0)
            val added = h + a - goalsBefore
            if (added > 0) {
                val seen = before.events.filter { it.kind == EventKind.GOAL }.groupingBy { it }.eachCount().toMutableMap()
                val fresh = after.events.filter { it.kind == EventKind.GOAL }.filter { e ->
                    val left = seen[e] ?: 0
                    if (left > 0) { seen[e] = left - 1; false } else true
                }.takeLast(added)
                for (e in fresh) out += ScoreAlert(after.id, ScoreAlertKind.GOAL, h, a, e.minute, e.teamId, e.player.ifBlank { null }, e.penalty)
                // The score went up further than the events say: alert those goals without a scorer.
                val homeUp = h - (before.homeScore ?: 0) - fresh.count { it.teamId == after.home.id }
                val awayUp = a - (before.awayScore ?: 0) - fresh.count { it.teamId == after.away.id }
                repeat(homeUp.coerceAtLeast(0)) { out += ScoreAlert(after.id, ScoreAlertKind.GOAL, h, a, after.minute, after.home.id) }
                repeat(awayUp.coerceAtLeast(0)) { out += ScoreAlert(after.id, ScoreAlertKind.GOAL, h, a, after.minute, after.away.id) }
            }
        }
        if (before.status != GameStatus.FINISHED && after.status == GameStatus.FINISHED) {
            out += ScoreAlert(after.id, ScoreAlertKind.FULL_TIME, h, a)
        }
        return out
    }
}
