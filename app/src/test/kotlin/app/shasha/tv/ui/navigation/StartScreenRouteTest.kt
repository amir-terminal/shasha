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
}
