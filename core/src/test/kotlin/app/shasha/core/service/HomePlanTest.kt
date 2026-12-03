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
    fun `sports fan leads with sports, then continue watching`() {
        val c = HomeOrderer.chapters(HomeContext(listOf(SPORTS, MOVIES, NEWS), followsTeams = true, timeOfDay = false))
        assertEquals(listOf(C.SPORTS, C.CONTINUE, C.MOVIES, C.NEWS, C.LIVE, C.SERIES, C.POPULAR, C.ADDONS), c)
    }

    @Test
    fun `film lover starts with continue watching and never sees sports or news`() {
        val c = HomeOrderer.chapters(HomeContext(listOf(MOVIES, SERIES)))
        assertEquals(listOf(C.CONTINUE, C.MOVIES, C.SERIES, C.LIVE, C.POPULAR, C.ADDONS), c)
        assertFalse(C.SPORTS in c); assertFalse(C.NEWS in c)
    }

    @Test
    fun `a followed live game moves sports to the top only for profiles that follow a team`() {
        val follows = HomeOrderer.chapters(HomeContext(listOf(MOVIES, SPORTS), followsTeams = true, followedLive = true))
        assertEquals(listOf(C.SPORTS, C.CONTINUE, C.MOVIES), follows.take(3))
        val noTeams = HomeOrderer.chapters(HomeContext(listOf(MOVIES, SPORTS), followsTeams = false, followedLive = true))
        assertEquals(C.CONTINUE, noTeams.first())
    }

    @Test
    fun `news nudges up in the morning and down at night when several interests are picked`() {
        val picks = listOf(MOVIES, NEWS)
        assertEquals(C.NEWS, HomeOrderer.chapters(HomeContext(picks, hour = 7)).first())
        assertEquals(C.CONTINUE, HomeOrderer.chapters(HomeContext(picks, hour = 22)).first())
        assertEquals(listOf(MOVIES, NEWS), HomeOrderer.picks(HomeContext(listOf(NEWS, MOVIES), hour = 23)))
        assertEquals(listOf(NEWS), HomeOrderer.picks(HomeContext(listOf(NEWS), hour = 23)), "one interest never moves")
        assertEquals(listOf(MOVIES, NEWS), HomeOrderer.picks(HomeContext(picks, hour = 7, timeOfDay = false)))
    }

    @Test
    fun `kids profiles get only continue watching and the kids chapter`() {
        assertEquals(listOf(C.CONTINUE, C.KIDS), HomeOrderer.chapters(HomeContext(listOf(SPORTS), kids = true)))
    }

    @Test
    fun `no picks falls back to a general home`() {
        assertEquals(listOf(C.CONTINUE, C.MOVIES, C.SERIES, C.LIVE, C.POPULAR, C.ADDONS), HomeOrderer.chapters(HomeContext(emptyList())))
    }

    @Test
    fun `hero follows the first chapter that can lead`() {
        assertEquals(HeroKind.GAME, HomeOrderer.hero(listOf(C.SPORTS, C.CONTINUE, C.MOVIES), hasGame = true, hasNews = false))
        assertEquals(HeroKind.TITLE, HomeOrderer.hero(listOf(C.SPORTS, C.CONTINUE, C.MOVIES), hasGame = false, hasNews = true))
        assertEquals(HeroKind.NEWS_CHANNEL, HomeOrderer.hero(listOf(C.NEWS, C.CONTINUE), hasGame = false, hasNews = true))
        assertEquals(HeroKind.TITLE, HomeOrderer.hero(listOf(C.CONTINUE, C.MOVIES, C.NEWS), hasGame = true, hasNews = true))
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
