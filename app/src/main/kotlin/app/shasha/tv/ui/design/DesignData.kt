package app.shasha.tv.ui.design

import app.shasha.core.sports.EventSkin
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.HeroReason
import app.shasha.core.sports.SportKind
import app.shasha.core.sports.Team
import app.shasha.tv.ui.screens.vod.GameItem
import app.shasha.tv.ui.screens.vod.HeroSlide

/** Sample data from design/source, for previews and debug builds only. */
object DesignData {
    const val PROFILE_NAME = "[Profile 1]"
    const val PROFILE_INITIAL = "A"
    const val PROFILE_COLOR = 0xFF2F6FD6

    /**
     * Debug builds only: a sample hero on Home, to check the big-night layouts when the feed has none tonight.
     * `adb shell am start -n app.shasha.tv/.MainActivity --es demo_hero clash` (an empty value turns it off).
     */
    @Volatile var demoHero: String? = null

    /** The hero slides for [demoHero] (HomeTonight.dc.html), or null to use the feed's. No channels: nothing can play. */
    fun demoSlides(now: Long): List<HeroSlide>? {
        val min = 60_000L
        fun item(g: Game) = GameItem(g, emptyList(), followed = true)
        val riverside = Team("riverside", "Riverside FC", "RFC", 0xFF2F6FD6)
        val northgate = Team("northgate", "Northgate", "NGU", 0xFFC8423A)
        val lakeside = Team("lakeside", "Lakeside", "LAK", 0xFF6E56CF)
        val oldtown = Team("oldtown", "Old Town", "OT", 0xFFE0E4EA)
        val kick = now + 14 * min
        val a = Game("demo-a", SportKind.FOOTBALL, "Premier Division", riverside, northgate, GameStatus.SCHEDULED, kick, venue = "Riverside Park")
        val b = Game("demo-b", SportKind.FOOTBALL, "Euro Cup", lakeside, oldtown, GameStatus.SCHEDULED, kick, venue = "Lakeside Stadium")
        val live = Game("demo-live", SportKind.FOOTBALL, "City Cup", Team("harbor", "Harbor City", "HC", 0xFF2E9E5B), Team("capital", "Capital", "CAP", 0xFFD6A419),
            GameStatus.LIVE, now - 76 * min, minute = 71, clock = "71′", homeScore = 1, awayScore = 0)
        val fight = Game("demo-fight", SportKind.FIGHT, "Fight Night 312", Team("haddad", "Haddad", "HAD", 0xFFFF5A3C), Team("morrow", "Morrow", "MOR", 0xFF4C8DFF),
            GameStatus.SCHEDULED, now + 6 * 60 * min, lengthMin = 300)
        return when (demoHero) {
            "clash" -> listOf(
                HeroSlide(item(a), EventSkin.MATCH_NIGHT, HeroReason.Clash, item(b)),
                HeroSlide(item(fight), EventSkin.FIGHT_NIGHT, null),
                HeroSlide(item(live), EventSkin.MATCH_NIGHT, null),
            )
            else -> null
        }
    }
}
