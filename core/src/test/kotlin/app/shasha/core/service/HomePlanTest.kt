package app.shasha.core.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.shasha.core.service.HomeChapter as C
import app.shasha.core.service.Interest.*

class HomePlanTest {
    @Test
    fun `interests round-trip, skip unknown names and keep three`() {
        assertEquals(listOf(SPORTS, NEWS), Interest.decode("SPORTS, NEWS,WHATEVER"))
        assertEquals(listOf(SPORTS, MOVIES, NEWS), Interest.decode("SPORTS,MOVIES,NEWS,SERIES"))
        assertEquals(emptyList<Interest>(), Interest.decode(null))
        assertEquals("SPORTS,MOVIES", Interest.encode(listOf(SPORTS, MOVIES, SPORTS)))
    }

    @Test
    fun `toggle numbers picks in order and removing one moves the rest up`() {
        var l = Interest.toggle(emptyList(), SPORTS)
        l = Interest.toggle(l, MOVIES)
        l = Interest.toggle(l, NEWS)
        assertEquals(listOf(SPORTS, MOVIES, NEWS), l)
        assertEquals(l, Interest.toggle(l, SERIES), "a fourth pick is ignored")
        assertEquals(listOf(SPORTS, NEWS), Interest.toggle(l, MOVIES))
        assertEquals(listOf(MOVIES, SPORTS, NEWS), Interest.move(l, MOVIES, -1))
        assertEquals(listOf(MOVIES, NEWS, SPORTS), Interest.move(l, SPORTS, 5))
    }

    @Test
    fun `sport profile leads with games, then continue watching and channels, films lower`() {
        val c = HomeOrderer.chapters(HomeContext(listOf(SPORTS, MOVIES), followsTeams = true))
        assertEquals(listOf(C.SPORTS, C.CONTINUE, C.LIVE, C.MOVIES, C.SERIES, C.POPULAR, C.ADDONS), c)
    }

    @Test
    fun `movies profile starts with continue watching and keeps games further down`() {
        val c = HomeOrderer.chapters(HomeContext(listOf(MOVIES, SERIES)))
        assertEquals(listOf(C.CONTINUE, C.MOVIES, C.SERIES, C.LIVE, C.SPORTS, C.POPULAR, C.ADDONS), c)
    }

    @Test
    fun `any first interest but sport gives a movies home`() {
        assertEquals(HomeLead.MOVIES, HomeLead.of(listOf(NEWS, SPORTS)))
        assertEquals(HomeLead.MOVIES, HomeLead.of(emptyList()))
        assertEquals(HomeLead.SPORTS, HomeLead.of(listOf(SPORTS)))
        assertEquals(C.CONTINUE, HomeOrderer.chapters(HomeContext(listOf(NEWS))).first())
    }

    @Test
    fun `a followed live game moves games to the top only for profiles that follow a team`() {
        val follows = HomeOrderer.chapters(HomeContext(listOf(MOVIES), followsTeams = true, followedLive = true))
        assertEquals(listOf(C.SPORTS, C.CONTINUE, C.MOVIES), follows.take(3))
        val noTeams = HomeOrderer.chapters(HomeContext(listOf(MOVIES), followsTeams = false, followedLive = true))
        assertEquals(C.CONTINUE, noTeams.first())
    }

    @Test
    fun `kids profiles get only continue watching and the kids chapter`() {
        assertEquals(listOf(C.CONTINUE, C.KIDS), HomeOrderer.chapters(HomeContext(listOf(SPORTS), kids = true)))
    }

    @Test
    fun `a game leads only when games come first and one is on`() {
        assertEquals(HeroKind.GAME, HomeOrderer.hero(listOf(C.SPORTS, C.CONTINUE), hasGame = true))
        assertEquals(HeroKind.TITLE, HomeOrderer.hero(listOf(C.SPORTS, C.CONTINUE), hasGame = false))
        assertEquals(HeroKind.TITLE, HomeOrderer.hero(listOf(C.CONTINUE, C.SPORTS), hasGame = true))
    }

    @Test
    fun `channel genres from group first, then name, in several languages`() {
        assertEquals(ChannelGenre.NEWS, ChannelGenres.of("UK | News", "Channel 5"))
        assertEquals(ChannelGenre.NEWS, ChannelGenres.of("قنوات الأخبار", "X"))
        assertEquals(ChannelGenre.SPORTS, ChannelGenres.of("AR: الرياضة", "X"))
        assertEquals(ChannelGenre.SPORTS, ChannelGenres.of(null, "Sports One HD"))
        assertEquals(ChannelGenre.DOCUMENTARY, ChannelGenres.of("Documentaries", "Wild"))
        assertEquals(ChannelGenre.SPORTS, ChannelGenres.of("Sports", "Sports News"), "group wins")
        assertNull(ChannelGenres.of("Entertainment", "Movie Max"))
        assertTrue(ChannelGenres.of("", "World News 24") == ChannelGenre.NEWS)
    }
}
