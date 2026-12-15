package app.shasha.core.sports

import java.time.Instant
import java.time.ZoneId

/** How much of a followed league the viewer wants (1.6 › Hold OK on a follow). */
enum class FollowMode { ALL, BIG_ONLY, MY_TEAMS }

/**
 * What a profile follows: teams and fighters by id (the same ids as in games), competitions by the provider's
 * competition id with a mode, and at most one pinned team that always wins the hero.
 */
data class Follows(
    val teams: Set<String> = emptySet(),
    val competitions: Map<String, FollowMode> = emptyMap(),
    val pinnedTeam: String? = null,
) {
    val isEmpty get() = teams.isEmpty() && competitions.isEmpty()
}

/** The look of a hero, chosen from the data (sports doc › event skins). */
enum class EventSkin { MATCH_NIGHT, FIGHT_NIGHT, RACE_WEEKEND, FESTIVAL }

enum class EventMood { NIGHT, STANDARD, FINAL_GOLD }

/** One hero slide: a single game, or two followed games that start together (10.3). */
sealed interface TonightSlide {
    val score: Int

    data class Single(val game: Game, override val score: Int, val skin: EventSkin, val mood: EventMood) : TonightSlide

    data class Clash(val first: Game, val second: Game, override val score: Int) : TonightSlide
}

/** Why a game leads Home, for the hero's kicker ("Tonight for you · both your teams"). */
sealed interface HeroReason {
    /** Both teams are followed. */
    data object BothTeams : HeroReason

    /** One followed team (the pinned one when there is one). */
    data class YourTeam(val team: Team) : HeroReason

    /** A followed league or tournament ([competitionId]). */
    data class League(val competitionId: String) : HeroReason

    /** Not followed, but a final, derby, knockout or title fight. */
    data object BigGame : HeroReason

    /** Two of your teams start together (10.3). */
    data object Clash : HeroReason
}

/** When a sport's row is on Home (10.5 modes; the main sport is always on). */
enum class RowRule { ALWAYS, WHEN_ON }

data class SportRow(val sport: SportKind, val rule: RowRule, val games: List<Game>)

/**
 * The importance score (sports doc, system 2) and everything built on it: the hero and its extra slides,
 * the clash warning and the conditional sport rows. Pure and unit-tested.
 */
object EventImportance {
    const val YOUR_TEAM = 100
    const val FOLLOWED_LEAGUE = 60
    const val BIG_GAME = 40
    const val CLOSE_IN_TABLE = 30
    const val SOON_OR_LIVE = 20
    /** A pinned team beats any sum of the others. */
    const val PINNED = 1_000

    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    const val SOON_MS = 3 * HOUR
    /** "Tonight": live now or starting within this window. */
    const val TONIGHT_MS = 12 * HOUR
    /** Two games "start together" when their kick-offs are this close. */
    const val CLASH_MS = 30 * MIN
    const val ROW_DAYS_MS = 7 * 24 * HOUR
    const val CLOSE_POINTS = 3
    const val SLIDES = 3

    fun isBig(g: Game) = g.tags.isNotEmpty() || BigGames.topClash(g.homeSpot, g.awaySpot)

    /** True when the viewer's follows make this game theirs (a team, or a league whose mode lets it in). */
    fun followed(g: Game, f: Follows): Boolean = mine(g, f) || leaguePoints(g, f) > 0

    fun mine(g: Game, f: Follows) = g.involves(f.teams) || (f.pinnedTeam != null && g.involves(listOf(f.pinnedTeam)))

    private fun leaguePoints(g: Game, f: Follows): Int = when (g.competitionId?.let { f.competitions[it] }) {
        FollowMode.ALL -> FOLLOWED_LEAGUE
        FollowMode.BIG_ONLY -> if (isBig(g)) FOLLOWED_LEAGUE else 0
        FollowMode.MY_TEAMS, null -> 0
    }

    /** Why [g] is on the hero for these follows; null when nothing about it is the viewer's (a live game when Sports leads). */
    fun reason(g: Game, f: Follows): HeroReason? {
        val teams = f.teams + listOfNotNull(f.pinnedTeam)
        val home = g.home.id in teams
        val away = g.away.id in teams
        return when {
            home && away -> HeroReason.BothTeams
            home || away -> HeroReason.YourTeam(if (f.pinnedTeam == g.away.id || !home) g.away else g.home)
            leaguePoints(g, f) > 0 -> HeroReason.League(g.competitionId!!)
            isBig(g) -> HeroReason.BigGame
            else -> null
        }
    }

    fun score(g: Game, f: Follows, nowMs: Long): Int {
        var s = 0
        if (mine(g, f)) s += YOUR_TEAM
        s += leaguePoints(g, f)
        if (isBig(g)) s += BIG_GAME
        if (g.tableGap != null && g.tableGap <= CLOSE_POINTS) s += CLOSE_IN_TABLE
        if (g.status == GameStatus.LIVE || (g.status == GameStatus.SCHEDULED && g.kickoffMs - nowMs in 0..SOON_MS)) s += SOON_OR_LIVE
        if (f.pinnedTeam != null && g.involves(listOf(f.pinnedTeam))) s += PINNED
        return s
    }

    private fun tonight(g: Game, nowMs: Long) =
        g.status == GameStatus.LIVE || (g.status == GameStatus.SCHEDULED && g.kickoffMs - nowMs in -15 * MIN..TONIGHT_MS)

    /**
     * The hero first, then up to two extra slides. Only followed games that are live or start within 12 h.
     * Two of your teams starting together become one Clash slide, unless one of them is the pinned team.
     */
    fun slides(games: List<Game>, f: Follows, nowMs: Long, zone: ZoneId): List<TonightSlide> {
        val ranked = games.asSequence()
            .filter { tonight(it, nowMs) && followed(it, f) }
            .map { it to score(it, f, nowMs) }
            .sortedWith(compareByDescending<Pair<Game, Int>> { it.second }.thenBy { it.first.kickoffMs })
            .toList()
        if (ranked.isEmpty()) return emptyList()
        val out = ArrayList<TonightSlide>()
        val used = HashSet<String>()
        val clash = clash(ranked.map { it.first }, f)
        val pinnedFirst = f.pinnedTeam != null && ranked.first().first.involves(listOf(f.pinnedTeam))
        if (clash != null && !pinnedFirst) {
            out += TonightSlide.Clash(clash.first, clash.second, ranked.first { it.first == clash.first }.second + ranked.first { it.first == clash.second }.second)
            used += clash.first.id; used += clash.second.id
        }
        for ((g, s) in ranked) {
            if (out.size == SLIDES) break
            if (g.id in used) continue
            out += TonightSlide.Single(g, s, skin(g), mood(g, zone))
            used += g.id
        }
        return out.sortedByDescending { it.score }
    }

    /** The two highest-scoring games of your teams that start within 30 min of each other, if any. */
    fun clash(ranked: List<Game>, f: Follows): Pair<Game, Game>? {
        val mineList = ranked.filter { mine(it, f) && it.status != GameStatus.FINISHED }
        for (i in mineList.indices) for (j in i + 1 until mineList.size) {
            val a = mineList[i]; val b = mineList[j]
            if (kotlin.math.abs(a.kickoffMs - b.kickoffMs) <= CLASH_MS) return a to b
        }
        return null
    }

    fun skin(g: Game): EventSkin = when (g.sport) {
        SportKind.FIGHT, SportKind.BOXING -> EventSkin.FIGHT_NIGHT
        SportKind.MOTORSPORT -> EventSkin.RACE_WEEKEND
        SportKind.ATHLETICS -> EventSkin.FESTIVAL
        else -> EventSkin.MATCH_NIGHT
    }

    /** Finals are gold; anything starting from 18:00 to 06:00 local time is a night. */
    fun mood(g: Game, zone: ZoneId): EventMood {
        if (GameTag.FINAL in g.tags) return EventMood.FINAL_GOLD
        val hour = Instant.ofEpochMilli(g.kickoffMs).atZone(zone).hour
        return if (hour >= 18 || hour < 6) EventMood.NIGHT else EventMood.STANDARD
    }

    /**
     * One row per sport the viewer follows something in. [mainSport] is always on; the others only when one of
     * their followed games is live or within the week ("only in weeks your fighters fight"). Inside a row: live
     * first, then by importance, then by kick-off; finished games last.
     */
    fun rows(games: List<Game>, f: Follows, sportsFollowed: List<SportKind>, nowMs: Long): List<SportRow> {
        val main = sportsFollowed.firstOrNull() ?: return emptyList()
        return sportsFollowed.distinct().mapNotNull { sport ->
            val ofSport = games.filter { it.sport == sport && it.kickoffMs - nowMs <= ROW_DAYS_MS }
            val rule = if (sport == main) RowRule.ALWAYS else RowRule.WHEN_ON
            if (rule == RowRule.WHEN_ON && ofSport.none { followed(it, f) && it.status != GameStatus.FINISHED }) return@mapNotNull null
            val order = ofSport.sortedWith(
                compareBy<Game> { if (it.status == GameStatus.LIVE) 0 else if (it.status == GameStatus.SCHEDULED) 1 else 2 }
                    .thenByDescending { score(it, f, nowMs) }
                    .thenBy { it.kickoffMs },
            )
            SportRow(sport, rule, order)
        }
    }
}

/** A chip over a sport row (10.1): all games, live ones, your teams', or one league's. */
sealed interface RowFilter {
    data object All : RowFilter
    data object Live : RowFilter
    data object MyTeams : RowFilter
    data class League(val competitionId: String) : RowFilter
}

object RowFilters {
    const val LEAGUES = 5

    /**
     * The chips a row offers: All, then Live and My teams when they'd show something, then up to [LEAGUES]
     * leagues with games in the row, followed leagues first, then by how many games they have.
     */
    fun options(row: SportRow, f: Follows): List<RowFilter> {
        val leagues = row.games.mapNotNull { it.competitionId }.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.key in f.competitions }.thenByDescending { it.value })
            .take(LEAGUES).map { RowFilter.League(it.key) }
        return listOf(RowFilter.All) +
            listOfNotNull(
                RowFilter.Live.takeIf { row.games.any { it.status == GameStatus.LIVE } },
                RowFilter.MyTeams.takeIf { row.games.any { EventImportance.mine(it, f) } },
            ) + leagues
    }

    fun apply(games: List<Game>, filter: RowFilter, f: Follows): List<Game> = when (filter) {
        RowFilter.All -> games
        RowFilter.Live -> games.filter { it.status == GameStatus.LIVE }
        RowFilter.MyTeams -> games.filter { EventImportance.mine(it, f) }
        is RowFilter.League -> games.filter { it.competitionId == filter.competitionId }
    }
}

/**
 * Spoiler shield (10.8): the score of a game of your teams stays hidden when it started while you weren't
 * watching it. It ends when you watch the game or 3 days after kick-off.
 */
object SpoilerShield {
    const val DAYS_MS = 3 * 24 * 60 * 60_000L

    fun hides(g: Game, f: Follows, watchedGameIds: Set<String>, nowMs: Long, enabled: Boolean = true): Boolean =
        enabled && EventImportance.mine(g, f) && g.status != GameStatus.SCHEDULED &&
            g.id !in watchedGameIds && nowMs - g.kickoffMs < DAYS_MS
}
