package app.shasha.tv.ui.navigation

import app.shasha.tv.data.db.StartScreen
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class StartScreenRouteTest {
    @Test
    fun `every start screen opens its destination`() {
        val expected = mapOf(
            StartScreen.HOME to HomeRoute,
            StartScreen.LAST_CHANNEL to LiveRoute,
            StartScreen.SPORTS to SportsRoute,
            StartScreen.KIDS_CHANNELS to LiveRoute,
            StartScreen.CHANNEL_GROUP to LiveRoute,
            StartScreen.DISCOVER to DiscoverRoute,
            StartScreen.TV_GUIDE to GuideRoute,
        )
        assertEquals(StartScreen.entries.toSet(), expected.keys)
        expected.forEach { (screen, route) -> assertEquals(route, startRouteFor(screen), screen.name) }
    }

    @Test
    fun `last channel plays it when there is one`() {
        assertEquals(PlayerRoute("id:news24"), startRouteFor(StartScreen.LAST_CHANNEL, "id:news24"))
        assertEquals(HomeRoute, startRouteFor(StartScreen.HOME, "id:news24"))
    }
}
