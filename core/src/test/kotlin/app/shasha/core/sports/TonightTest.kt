package app.shasha.core.sports

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** The Saturday of 10.1 / 10.3: 20:46 in Riyadh, El Clásico and PSG–Marseille at 21:00, a fight at 03:00. */
class TonightTest {
    private val zone = ZoneId.of("Asia/Riyadh")
    private val now = ZonedDateTime.of(2026, 12, 12, 20, 46, 0, 0, zone).toInstant().toEpochMilli()
    private val min = 60_000L

    private fun team(id: String) = Team(id, id, id.uppercase(), 0xFFFFFFFF)
    private fun game(
        id: String, home: String, away: String, kickoffInMin: Long, league: String = "ll",
        status: GameStatus = GameStatus.SCHEDULED, sport: SportKind = SportKind.FOOTBALL,
        tags: Set<GameTag> = emptySet(), gap: Int? = null,
    ) = Game(id, sport, league, team(home), team(away), status, now + kickoffInMin * min, competitionId = league, tags = tags, tableGap = gap)

    private val clasico = game("clasico", "rma", "bar", 14, tags = setOf(GameTag.DERBY), gap = 2)
    private val psg = game("psg", "psg", "om", 14, league = "l1")
    private val nassr = game("nassr", "nas", "hil", -71, league = "spl", status = GameStatus.LIVE)
    private val arsenal = game("ars", "ars", "che", -67, league = "pl", status = GameStatus.LIVE)
    private val fight = game("fight", "haddad", "morrow", 6 * 60 + 14, league = "fn", sport = SportKind.FIGHT, tags = setOf(GameTag.TITLE_FIGHT))
    private val cityFinished = game("city", "mci", "tot", -200, league = "pl", status = GameStatus.FINISHED)
    private val all = listOf(clasico, psg, nassr, arsenal, fight, cityFinished)

    @Test
    fun `score adds the doc's points`() {
        val f = Follows(teams = setOf("rma"), competitions = mapOf("ll" to FollowMode.ALL))
        // team 100 + league 60 + derby 40 + 2 points apart 30 + in 14 min 20
        assertEquals(250, EventImportance.score(clasico, f, now))
        assertEquals(0, EventImportance.score(psg.copy(kickoffMs = now + 5 * 60 * min), Follows(), now))
        assertEquals(20, EventImportance.score(arsenal, Follows(), now))
    }

    @Test
    fun `league modes decide what a followed league brings`() {
        val plain = game("x", "a", "b", 60)
        assertEquals(80, EventImportance.score(plain, Follows(competitions = mapOf("ll" to FollowMode.ALL)), now))
        assertEquals(20, EventImportance.score(plain, Follows(competitions = mapOf("ll" to FollowMode.BIG_ONLY)), now))
        assertEquals(120, EventImportance.score(plain.copy(tags = setOf(GameTag.FINAL)), Follows(competitions = mapOf("ll" to FollowMode.BIG_ONLY)), now))
        assertFalse(EventImportance.followed(plain, Follows(competitions = mapOf("ll" to FollowMode.MY_TEAMS))))
    }

    @Test
    fun `hero is the clasico with the fight as an extra slide`() {
        val f = Follows(teams = setOf("rma", "bar", "nas", "haddad"))
        val slides = EventImportance.slides(all, f, now, zone)
        val hero = slides.first() as TonightSlide.Single
        assertEquals("clasico", hero.game.id)
        assertEquals(EventSkin.MATCH_NIGHT, hero.skin)
        assertEquals(EventMood.NIGHT, hero.mood)
        assertEquals(listOf("clasico", "fight", "nassr"), slides.map { (it as TonightSlide.Single).game.id })
        assertEquals(EventSkin.FIGHT_NIGHT, (slides[1] as TonightSlide.Single).skin)
    }

    @Test
    fun `two of your teams at the same time make a clash slide`() {
        val f = Follows(teams = setOf("rma", "psg", "haddad"))
        val slides = EventImportance.slides(all, f, now, zone)
        val clash = slides.first() as TonightSlide.Clash
        assertEquals(setOf("clasico", "psg"), setOf(clash.first.id, clash.second.id))
        assertEquals("fight", (slides[1] as TonightSlide.Single).game.id)
        assertEquals(2, slides.size)
    }

    @Test
    fun `a pinned team wins the hero and there is no clash`() {
        val f = Follows(teams = setOf("rma", "psg"), pinnedTeam = "psg")
        val slides = EventImportance.slides(all, f, now, zone)
        assertTrue(slides.none { it is TonightSlide.Clash })
        assertEquals("psg", (slides.first() as TonightSlide.Single).game.id)
    }

    @Test
    fun `nothing followed tonight means no hero, finished and far games never lead`() {
        assertTrue(EventImportance.slides(all, Follows(), now, zone).isEmpty())
        val f = Follows(teams = setOf("mci"))
        assertTrue(EventImportance.slides(all, f, now, zone).isEmpty())
        val tomorrow = game("t", "mci", "liv", 20 * 60, league = "pl")
        assertTrue(EventImportance.slides(listOf(tomorrow), f, now, zone).isEmpty())
    }

    @Test
    fun `finals are gold and afternoon games are standard`() {
        assertEquals(EventMood.FINAL_GOLD, EventImportance.mood(clasico.copy(tags = setOf(GameTag.FINAL)), zone))
        val afternoon = ZonedDateTime.of(2026, 12, 12, 15, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(EventMood.STANDARD, EventImportance.mood(clasico.copy(kickoffMs = afternoon), zone))
        assertEquals(EventSkin.RACE_WEEKEND, EventImportance.skin(clasico.copy(sport = SportKind.MOTORSPORT)))
    }

    @Test
    fun `main sport row is always on, other sports only when something followed is on`() {
        val f = Follows(teams = setOf("rma", "haddad"))
        val rows = EventImportance.rows(all, f, listOf(SportKind.FOOTBALL, SportKind.FIGHT, SportKind.BASKETBALL), now)
        assertEquals(listOf(SportKind.FOOTBALL, SportKind.FIGHT), rows.map { it.sport })
        assertEquals(RowRule.ALWAYS, rows[0].rule)
        assertEquals(RowRule.WHEN_ON, rows[1].rule)
        // live first (by importance), then tonight's games with yours first, finished last
        assertEquals(listOf("nassr", "ars", "clasico", "psg", "city"), rows[0].games.map { it.id })
        val noFight = EventImportance.rows(all - fight, f, listOf(SportKind.FOOTBALL, SportKind.FIGHT), now)
        assertEquals(listOf(SportKind.FOOTBALL), noFight.map { it.sport })
    }

    @Test
    fun `spoiler shield hides your unwatched games for three days`() {
        val f = Follows(teams = setOf("nas", "mci"))
        assertTrue(SpoilerShield.hides(nassr, f, emptySet(), now))
        assertFalse(SpoilerShield.hides(nassr, f, setOf("nassr"), now))
        assertFalse(SpoilerShield.hides(nassr, f, emptySet(), now, enabled = false))
        assertFalse(SpoilerShield.hides(arsenal, f, emptySet(), now))
        assertTrue(SpoilerShield.hides(cityFinished, f, emptySet(), now))
        assertFalse(SpoilerShield.hides(cityFinished, f, emptySet(), now + 3 * 24 * 60 * min))
        assertFalse(SpoilerShield.hides(clasico.copy(homeScore = null), Follows(teams = setOf("rma")), emptySet(), now))
    }

    @Test
    fun `the hero says why the game is yours`() {
        assertEquals(HeroReason.BothTeams, EventImportance.reason(clasico, Follows(teams = setOf("rma", "bar"))))
        assertEquals(HeroReason.YourTeam(clasico.away), EventImportance.reason(clasico, Follows(teams = setOf("bar"))))
        assertEquals(HeroReason.YourTeam(clasico.away), EventImportance.reason(clasico, Follows(pinnedTeam = "bar")))
        assertEquals(HeroReason.League("ll"), EventImportance.reason(game("x2", "psg", "om", 14), Follows(competitions = mapOf("ll" to FollowMode.ALL))))
        assertEquals(HeroReason.BigGame, EventImportance.reason(clasico, Follows()))
        assertEquals(null, EventImportance.reason(arsenal, Follows()))
    }

    @Test
    fun `row chips offer live, your teams and the row's leagues, followed first`() {
        val f = Follows(teams = setOf("rma"), competitions = mapOf("l1" to FollowMode.ALL))
        val row = EventImportance.rows(all, f, listOf(SportKind.FOOTBALL), now).single()
        val chips = RowFilters.options(row, f)
        assertEquals(listOf(RowFilter.All, RowFilter.Live, RowFilter.MyTeams, RowFilter.League("l1")), chips.take(4))
        assertEquals(setOf("l1", "ll", "spl", "pl"), chips.filterIsInstance<RowFilter.League>().map { it.competitionId }.toSet())
        assertEquals(listOf("nassr", "ars"), RowFilters.apply(row.games, RowFilter.Live, f).map { it.id })
        assertEquals(listOf("clasico"), RowFilters.apply(row.games, RowFilter.MyTeams, f).map { it.id })
        assertEquals(listOf("ars", "city"), RowFilters.apply(row.games, RowFilter.League("pl"), f).map { it.id })
        val quiet = SportRow(SportKind.FOOTBALL, RowRule.ALWAYS, listOf(psg))
        assertEquals(listOf(RowFilter.All, RowFilter.League("l1")), RowFilters.options(quiet, Follows()))
    }
}
