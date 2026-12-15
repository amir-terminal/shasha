package app.shasha.core.sports

import kotlin.math.abs

/**
 * What makes Match day switch (6.14 "Switch when"). The board's "Big chance" is left out: no provider sends it.
 * [PENALTY] is a goal from the spot (the provider reports a penalty once it is taken).
 */
enum class SwitchTrigger { GOAL, RED_CARD, PENALTY, KICK_OFF, CLOSE_FINISH }

data class MatchDaySettings(
    val autoSwitch: Boolean = false,
    val triggers: Set<SwitchTrigger> = DEFAULT_TRIGGERS,
    /** Back to the game you were watching after the replay. */
    val returnAfterMs: Long = 40_000L,
    /** At most one automatic switch this often. */
    val minGapMs: Long = 90_000L,
) {
    companion object {
        /** The board's defaults: Goal, Red card, Penalty and Final minutes of a close game. */
        val DEFAULT_TRIGGERS = setOf(SwitchTrigger.GOAL, SwitchTrigger.RED_CARD, SwitchTrigger.PENALTY, SwitchTrigger.CLOSE_FINISH)
    }
}

/** Something that happened in a followed game, at the game's [minute]; [teamId] for goals and cards. */
data class MatchMoment(val gameId: String, val trigger: SwitchTrigger, val minute: Int, val teamId: String? = null, val player: String? = null)

/** What Match day did with a moment (the "What happened" list says it in words). */
enum class MomentOutcome {
    /** Switched to the game; back after the replay. */
    SWITCH,
    /** It happened in the game on screen. */
    WATCHING,
    /** Auto-switch is off, or this kind of moment isn't picked: a banner only. */
    ALERT,
    /** Nothing followed is on screen, so there is nothing to come back to: a banner only. */
    NOT_WATCHING,
    /** The game on screen is in the final minutes of a close game. */
    STAY_CLOSE_FINISH,
    /** Another switch less than [MatchDaySettings.minGapMs] ago, or a higher-priority game switched in the same update. */
    TOO_SOON,
    /** The scores reached the app too late to watch it (the feed is behind the game). */
    TOO_LATE,
}

/**
 * Match day (6.14, DATA_SOURCES › Match day rules): followed games in priority order; on a goal, red card,
 * penalty, kick-off or the final minutes of a close game (|score difference| ≤ 1 from the 85th minute) the
 * TV switches to that game, then back after the replay. Never away from a close game's own final minutes;
 * at most one switch per 90 s. Moments that reach the app too late to watch become banners. Pure.
 */
object MatchDayRules {
    const val CLOSE_MINUTE = 85
    const val CLOSE_DIFF = 1
    /** A moment is still worth switching to when the game's clock is at most this many minutes past it. */
    const val FRESH_MIN = 5
    const val SHOWN = 5
    private const val MIN = 60_000L

    fun closeFinish(g: Game): Boolean {
        val h = g.homeScore ?: return false
        val a = g.awayScore ?: return false
        return g.status == GameStatus.LIVE && (g.minute ?: 0) >= CLOSE_MINUTE && abs(h - a) <= CLOSE_DIFF
    }

    /** What is new in [after] since [before] (the same game, one refresh earlier). Nothing on first sight. */
    fun moments(before: Game?, after: Game): List<MatchMoment> {
        if (before == null) return emptyList()
        val out = ArrayList<MatchMoment>()
        if (before.status == GameStatus.SCHEDULED && after.status == GameStatus.LIVE) out += MatchMoment(after.id, SwitchTrigger.KICK_OFF, 0)
        // Events missing from the earlier list (counted, so two goals by one player in one minute are two).
        val seen = before.events.groupingBy { it }.eachCount().toMutableMap()
        for (e in after.events) {
            val left = seen[e] ?: 0
            if (left > 0) { seen[e] = left - 1; continue }
            val trigger = when (e.kind) {
                EventKind.GOAL -> if (e.penalty) SwitchTrigger.PENALTY else SwitchTrigger.GOAL
                EventKind.RED_CARD -> SwitchTrigger.RED_CARD
                else -> null
            } ?: continue
            out += MatchMoment(after.id, trigger, e.minute, e.teamId, e.player.ifBlank { null })
        }
        if (!closeFinish(before) && closeFinish(after)) out += MatchMoment(after.id, SwitchTrigger.CLOSE_FINISH, after.minute ?: CLOSE_MINUTE)
        return out
    }

    /** The football clock from the kick-off time: stopped at 45 through half-time, then 15 minutes behind. */
    fun estimatedMinute(g: Game, nowMs: Long): Int {
        val e = ((nowMs - g.kickoffMs) / MIN).toInt()
        return when {
            e <= 45 -> e
            e <= 60 -> 45
            else -> e - 15
        }
    }

    /** Can [m] still be watched? Only when the feed brought it within [FRESH_MIN] minutes of it happening. */
    fun isFresh(g: Game, m: MatchMoment, nowMs: Long): Boolean = when (m.trigger) {
        SwitchTrigger.KICK_OFF -> nowMs - g.kickoffMs <= FRESH_MIN * MIN
        else -> estimatedMinute(g, nowMs) - m.minute <= FRESH_MIN
    }

    /**
     * Each moment with what to do about it. Moments of higher-priority games come first and at most one of
     * them switches. [watchingId]: the followed game on screen, if any.
     */
    fun decide(
        moments: List<MatchMoment>, games: Map<String, Game>, priority: List<String>, watchingId: String?,
        settings: MatchDaySettings, nowMs: Long, lastSwitchMs: Long?,
    ): List<Pair<MatchMoment, MomentOutcome>> {
        val rank = { m: MatchMoment -> priority.indexOf(m.gameId).let { if (it < 0) Int.MAX_VALUE else it } }
        val watching = watchingId?.let(games::get)
        var switched = false
        return moments.sortedBy(rank).map { m ->
            val g = games[m.gameId]
            m to when {
                m.gameId == watchingId -> MomentOutcome.WATCHING
                !settings.autoSwitch || m.trigger !in settings.triggers || g == null -> MomentOutcome.ALERT
                watching == null -> MomentOutcome.NOT_WATCHING
                closeFinish(watching) -> MomentOutcome.STAY_CLOSE_FINISH
                switched || (lastSwitchMs != null && nowMs - lastSwitchMs < settings.minGapMs) -> MomentOutcome.TOO_SOON
                !isFresh(g, m, nowMs) -> MomentOutcome.TOO_LATE
                else -> MomentOutcome.SWITCH.also { switched = true }
            }
        }
    }

    /**
     * The followed games of the day that aren't over, in priority order: the viewer's own order first ([order],
     * game ids), then by importance (your teams, followed leagues, big games), then by kick-off.
     */
    fun priority(games: List<Game>, f: Follows, order: List<String>, nowMs: Long): List<Game> {
        val pos = order.withIndex().associate { it.value to it.index }
        return games.filter { it.status != GameStatus.FINISHED && EventImportance.followed(it, f) }
            .sortedWith(
                compareBy<Game> { pos[it.id] ?: Int.MAX_VALUE }
                    .thenByDescending { EventImportance.score(it, f, nowMs) }
                    .thenBy { it.kickoffMs },
            )
    }

    /** Football has events to switch for; the other sports only their score. */
    fun scoreOnly(g: Game) = g.sport != SportKind.FOOTBALL
}
