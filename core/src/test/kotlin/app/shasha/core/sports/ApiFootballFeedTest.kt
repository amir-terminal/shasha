package app.shasha.core.sports

import app.shasha.core.FakeHttp
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.ZoneOffset

class ApiFootballFeedTest {
    private val kickoff = 1_796_396_400_000L // 2026-12-04 15:00 UTC
    private val min = 60_000L
    private var now = kickoff + 77 * min
    private val key = "test-key-123"
    private val day = 24 * 60 * min

    private fun feed(http: FakeHttp, budget: RequestBudget = RequestBudget(MemoryBudgetStore(), now = { now })) =
        ApiFootballFeed.direct(http.client, key, budget, zone = { ZoneOffset.UTC }, now = { now })

    private fun http(live: String = "sports/af_live.json") = FakeHttp(listOf(
        FakeHttp.route("date=2026-12-04", "sports/af_day.json"),
        FakeHttp.route("live=all", live),
        FakeHttp.route("id=1001", "sports/af_detail.json"),
    ))

    @Test
    fun `today's fixtures map to games, postponed ones dropped, big leagues first`() = runBlocking {
        val h = http(live = "sports/af_limit.json")
        val games = feed(h).games(now - day, now + day)
        assertEquals(listOf("af:1002", "af:1001"), games.map { it.id }) // Champions League before Premier League; small-league FT and postponed left out
        val g = games.first { it.id == "af:1001" }
        assertEquals(GameStatus.LIVE, g.status)
        assertEquals(67, g.minute)
        assertEquals("67′", g.clock)
        assertEquals(2, g.homeScore)
        assertEquals("England · Premier League", g.competition)
        assertEquals("Sample Park", g.venue)
        assertEquals("RTO", g.home.short)
        assertEquals("af:40", g.home.id)
        assertEquals("https://media.example.test/teams/40.png", g.home.crestUrl)
        assertNull(g.away.crestUrl) // "x" is not an image address
        assertEquals(kickoff, g.kickoffMs)
        val cl = games.first { it.id == "af:1002" }
        assertEquals("UEFA Champions League", cl.competition) // "World" is not a country
        assertEquals("Saudi Arabia · Pro League", ApiFootballFeed.toGame(Fixture(FixtureInfo(1, 0, Status("NS")), League(307, "Pro League", "Saudi-Arabia"), Teams(TeamRef(1, "A"), TeamRef(2, "B")), Goals()))!!.competition)
        assertEquals(GameStatus.SCHEDULED, cl.status)
        assertNull(cl.homeScore)
    }

    @Test
    fun `the two teams never share a crest colour`() {
        val g = ApiFootballFeed.toGame(Fixture(FixtureInfo(1, 0, Status("NS")), League(39, "L"), Teams(TeamRef(3, "A"), TeamRef(13, "B")), Goals()))!!
        assertTrue(g.home.color != g.away.color) // 3 and 13 land on the same tone
    }

    @Test
    fun `the key goes in a header, never in the URL`() = runBlocking {
        val h = http()
        feed(h).games(now - day, now + day)
        assertTrue(h.requested.isNotEmpty())
        assertTrue(h.requested.none { key in it })
        assertTrue(h.requestHeaders.all { it[ApiFootballFeed.KEY_HEADER] == key })
    }

    @Test
    fun `live scores update the day list and add other live games`() = runBlocking {
        val games = feed(http()).games(now - day, now + day)
        val g = games.first { it.id == "af:1001" }
        assertEquals(3, g.homeScore)
        assertEquals(75, g.minute)
        val extra = games.first { it.id == "af:2001" }
        assertEquals("HT", extra.clock)
    }

    @Test
    fun `lists are cached, so a minute later nothing is requested`() = runBlocking {
        val h = http()
        val f = feed(h)
        f.games(now - day, now + day)
        val first = h.requested.size
        now += min
        f.games(now - day, now + day)
        assertEquals(first, h.requested.size)
        now += 11 * min // live scores are old; the day list is not
        f.games(now - day, now + day)
        assertEquals(first + 1, h.requested.size)
        assertTrue(h.requested.last().contains("live=all"))
    }

    @Test
    fun `one game brings events and stats`() = runBlocking {
        val g = feed(http()).game("af:1001")!!
        assertEquals("90+3′", g.clock)
        assertEquals(
            listOf(EventKind.GOAL, EventKind.YELLOW_CARD, EventKind.SUBSTITUTION, EventKind.RED_CARD, EventKind.GOAL),
            g.events.map { it.kind }, // missed penalty and VAR left out; a second yellow is a red
        )
        assertEquals(listOf(false, true), g.events.filter { it.kind == EventKind.GOAL }.map { it.penalty })
        assertEquals("Player One", g.events.first().player)
        assertEquals("af:40", g.events.first().teamId)
        val stats = g.stats.associateBy { it.kind }
        assertEquals(58, stats.getValue(StatKind.POSSESSION).home)
        assertEquals(42, stats.getValue(StatKind.POSSESSION).away)
        assertEquals(11, stats.getValue(StatKind.SHOTS).home)
        assertEquals(5, stats.getValue(StatKind.ON_TARGET).home)
        assertEquals(0, stats.getValue(StatKind.YELLOW_CARDS).home) // null is none
        assertEquals(2, stats.getValue(StatKind.YELLOW_CARDS).away)
        val sheet = g.lineups.single() // a team without a published eleven is left out
        assertEquals("af:40", sheet.teamId)
        assertEquals("4-3-3", sheet.formation)
        assertEquals("Coach One", sheet.coach)
        assertEquals(listOf(LineupPlayer(1, "Keeper One", "G"), LineupPlayer(2, "Back Two", "D")), sheet.starters) // a nameless player is dropped
        assertEquals("Bench Twelve", sheet.substitutes.single().name)
    }

    @Test
    fun `a live game's details are kept three minutes`() = runBlocking {
        val h = http()
        val f = feed(h)
        f.game("af:1001"); f.game("af:1001")
        assertEquals(1, h.requested.size)
        now += 4 * min
        f.game("af:1001")
        assertEquals(2, h.requested.size)
    }

    @Test
    fun `the day's limit reached, no more requests until tomorrow`() = runBlocking {
        val store = MemoryBudgetStore()
        val budget = RequestBudget(store, now = { now })
        val h = FakeHttp(listOf(FakeHttp.route("", "sports/af_limit.json")))
        val f = feed(h, budget)
        assertTrue(f.games(now - day, now + day).isEmpty())
        assertEquals(0, budget.remaining)
        val before = h.requested.size
        f.game("af:1001")
        assertEquals(before, h.requested.size)
    }

    @Test
    fun `lists keep a reserve for the game being watched`() {
        val budget = RequestBudget(MemoryBudgetStore(), limit = 20, reserve = 5, now = { now })
        repeat(15) { assertTrue(budget.take(RequestBudget.Kind.LIST)) }
        assertFalse(budget.take(RequestBudget.Kind.LIST))
        repeat(5) { assertTrue(budget.take(RequestBudget.Kind.DETAIL)) }
        assertFalse(budget.take(RequestBudget.Kind.DETAIL))
        now += day // resets at 00:00 UTC
        assertTrue(budget.take(RequestBudget.Kind.LIST))
    }

    @Test
    fun `the provider's remaining count wins over ours`() {
        val budget = RequestBudget(MemoryBudgetStore(), now = { now })
        budget.sync(remainingOnServer = 12)
        assertEquals(12, budget.remaining)
    }

    @Test
    fun `no key, no requests`() = runBlocking {
        val h = http()
        val f = ApiFootballFeed.direct(h.client, "", RequestBudget(MemoryBudgetStore(), now = { now }), zone = { ZoneOffset.UTC }, now = { now })
        assertTrue(f.games(now - day, now + day).isEmpty())
        assertTrue(h.requested.isEmpty())
    }

    @Test
    fun `through the proxy no key is sent, only the app token`() = runBlocking {
        val h = http()
        val f = ApiFootballFeed.viaProxy(h.client, "https://proxy.test/", "tok", RequestBudget(MemoryBudgetStore(), limit = 2000, now = { now }), zone = { ZoneOffset.UTC }, now = { now })
        assertEquals(2, f.games(now - day, now + day).size.coerceAtMost(2))
        assertTrue(h.requested.all { it.startsWith("https://proxy.test/fixtures?") })
        assertTrue(h.requestHeaders.all { it[ApiFootballFeed.KEY_HEADER] == null && it[ApiFootballFeed.APP_HEADER] == "tok" })
    }

    @Test
    fun `through the proxy scores are asked again after two minutes`() = runBlocking {
        val h = http()
        val f = ApiFootballFeed.viaProxy(h.client, "https://proxy.test", "", RequestBudget(MemoryBudgetStore(), limit = 2000, now = { now }), zone = { ZoneOffset.UTC }, now = { now })
        f.games(now - day, now + day)
        val first = h.requested.size
        now += 3 * min
        f.games(now - day, now + day)
        assertEquals(first + 1, h.requested.size)
        assertTrue(h.requestHeaders.all { it.isEmpty() || ApiFootballFeed.APP_HEADER !in it })
    }

    @Test
    fun `an old answer from the proxy pauses scores until 00 00 UTC, a fresh one resumes them`() = runBlocking {
        val h = http()
        h.responseHeaders = { mapOf(ApiFootballFeed.STALE_HEADER to "1") }
        val f = ApiFootballFeed.viaProxy(h.client, "https://proxy.test", "", RequestBudget(MemoryBudgetStore(), limit = 2000, now = { now }), zone = { ZoneOffset.UTC }, now = { now })
        assertNull(f.resumeAtMs)
        f.games(now - day, now + day)
        assertEquals(1_796_428_800_000L, f.resumeAtMs) // 2026-12-05 00:00 UTC
        h.responseHeaders = { emptyMap() }
        now += 3 * min
        f.games(now - day, now + day)
        assertNull(f.resumeAtMs)
    }

    @Test
    fun `the proxy refusing for the day pauses scores`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.raw("", """{"errors":{"proxy":"daily limit reached"},"response":[]}""", code = 503)))
        val f = ApiFootballFeed.viaProxy(h.client, "https://proxy.test", "", RequestBudget(MemoryBudgetStore(), limit = 2000, now = { now }), zone = { ZoneOffset.UTC }, now = { now })
        f.game("af:1001")
        assertTrue(f.resumeAtMs != null)
    }

    @Test
    fun `the provider's limit pauses scores, and the pause ends with the UTC day`() = runBlocking {
        val f = feed(FakeHttp(listOf(FakeHttp.route("", "sports/af_limit.json"))))
        f.games(now - day, now + day)
        assertTrue(f.resumeAtMs != null)
        now += day
        assertNull(f.resumeAtMs)
    }

    @Test
    fun `too many requests in a minute neither pauses scores nor spends the day`() = runBlocking {
        val budget = RequestBudget(MemoryBudgetStore(), now = { now })
        val h = FakeHttp(listOf(FakeHttp.raw("", """{"errors":{"rateLimit":"Too many requests. You have exceeded the limit of requests per minute of your subscription."},"response":[]}""")))
        val f = feed(h, budget)
        f.games(now - day, now + day)
        assertNull(f.resumeAtMs)
        assertTrue(budget.remaining > 0)
    }

    @Test
    fun `another day is asked only when picked, then kept, a past day for good`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.route("date=2026-12-03", "sports/af_day.json"), FakeHttp.route("date=2026-12-05", "sports/af_day.json"), FakeHttp.route("date=2026-12-04", "sports/af_day.json"), FakeHttp.route("live=all", "sports/af_live.json")))
        val f = feed(h)
        val football = setOf(SportKind.FOOTBALL)
        assertTrue(f.day(java.time.LocalDate.of(2026, 12, 5), ZoneOffset.UTC, setOf(SportKind.BASKETBALL)).isEmpty())
        assertTrue(h.requested.isEmpty())
        assertEquals(2, f.day(java.time.LocalDate.of(2026, 12, 3), ZoneOffset.UTC, football).size)
        f.day(java.time.LocalDate.of(2026, 12, 5), ZoneOffset.UTC, football)
        assertEquals(2, h.requested.size)
        assertTrue(h.requested[0].contains("date=2026-12-03"))
        now += 2 * day / 24 // two hours on: tomorrow is asked again, yesterday is not
        f.day(java.time.LocalDate.of(2026, 12, 3), ZoneOffset.UTC, football)
        f.day(java.time.LocalDate.of(2026, 12, 5), ZoneOffset.UTC, football)
        assertEquals(3, h.requested.size)
        assertTrue(h.requested.last().contains("date=2026-12-05"))
        // Today is the list games() keeps, cut to the day's kick-offs.
        assertTrue(f.day(java.time.LocalDate.of(2026, 12, 4), ZoneOffset.UTC, football).all { it.kickoffMs in 1_796_342_400_000L until 1_796_428_800_000L })
    }

    @Test
    fun `a day the plan doesn't show is learnt from the proxy's answer and not asked again`() = runBlocking {
        val refusal = """{"errors":{"proxy":"provider unavailable","detail":"Free plans do not have access to this date, try from 2026-12-03 to 2026-12-05."},"response":[]}"""
        val h = FakeHttp(listOf(FakeHttp.raw("date=2026-12-08", refusal, 502), FakeHttp.route("date=2026-12-05", "sports/af_day.json"), FakeHttp.route("live=all", "sports/af_live.json")))
        val f = feed(h)
        val football = setOf(SportKind.FOOTBALL)
        assertTrue(f.covers(java.time.LocalDate.of(2026, 12, 8)))
        assertTrue(f.day(java.time.LocalDate.of(2026, 12, 8), ZoneOffset.UTC, football).isEmpty())
        assertEquals(false, f.covers(java.time.LocalDate.of(2026, 12, 8)))
        assertTrue(f.covers(java.time.LocalDate.of(2026, 12, 5)))
        f.day(java.time.LocalDate.of(2026, 12, 9), ZoneOffset.UTC, football)
        assertEquals(1, h.requested.size)
        assertEquals(2, f.day(java.time.LocalDate.of(2026, 12, 5), ZoneOffset.UTC, football).size)
    }
}
