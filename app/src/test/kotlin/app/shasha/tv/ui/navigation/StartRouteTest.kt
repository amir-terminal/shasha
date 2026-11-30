package app.shasha.tv.ui.navigation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class StartRouteTest {
    private val now = 100 * StartViewModel.STALE_AFTER_MS

    @Test
    fun `welcome until setup is done`() {
        assertEquals(WelcomeRoute, StartViewModel.startRoute(false, now, now))
    }

    @Test
    fun `launch and sync when never synced or older than 12 hours`() {
        assertEquals(LaunchRoute, StartViewModel.startRoute(true, null, now))
        assertEquals(LaunchRoute, StartViewModel.startRoute(true, now - StartViewModel.STALE_AFTER_MS - 1, now))
    }

    @Test
    fun `home when the last sync is recent`() {
        assertEquals(HomeRoute, StartViewModel.startRoute(true, now - StartViewModel.STALE_AFTER_MS, now))
    }
}
