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

    /**
     * Debug builds: a real bout's id (`--es demo_bout mma/ufc:<event>:<bout>`) as the only hero slide, whatever the
     * day, to see the Fight night hero with the provider's data and photos. Empty turns it off.
     */
    @Volatile var demoBout: String? = null

    /** The Games on day 9 following Qatar (HomeTonight.dc.html, olympics): sample data only, no source has them. */
    fun demoGames(now: Long): app.shasha.core.sports.GamesDay {
        val min = 60_000L
        fun e(sport: String, detail: String, inMin: Long, live: Boolean = false, yours: Boolean = false, final: Boolean = false, phrase: String? = null) =
            app.shasha.core.sports.GamesEvent(sport, detail, now + inMin * min, live = live, yours = yours, final = final, phrase = phrase)
        return app.shasha.core.sports.GamesDay("The Games", 9, "Qatar", 31, app.shasha.core.sports.MedalCount(1, 1, 2), listOf(
            e("Athletics", "High jump final", 55, yours = true, final = true, phrase = "men's high jump final"),
            e("Handball", "Quarter-final", 135, yours = true, phrase = "handball quarter-final"),
            e("Swimming", "100 m free final", 210, final = true),
            e("Football", "Men's semi-final", -63, live = true),
            e("Cycling", "Road race", -40, live = true), e("Rowing", "Heats", -20, live = true), e("Fencing", "Épée", -15, live = true),
            e("Volleyball", "Pool B", -30, live = true), e("Tennis", "Singles round 3", -50, live = true),
        ))
    }

    /** The demo fight's card times and tape (no photos: the silhouettes show), or null for a real bout. */
    fun demoFight(g: Game): app.shasha.tv.ui.screens.vod.FightNight? = if (g.id != "demo-fight") null else app.shasha.tv.ui.screens.vod.FightNight(
        mainCardMs = g.kickoffMs, mainEventMs = g.kickoffMs + 90 * 60_000L,
        tape = app.shasha.core.sports.Tape(
            app.shasha.core.sports.FighterTape("24-2-0", "5'10\"", "72\"", "Orthodox"),
            app.shasha.core.sports.FighterTape("19-4-0", "5'11\"", "74\"", "Southpaw"),
        ),
        homeChampion = true,
    )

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
        val fight = Game("demo-fight", SportKind.FIGHT, "Fight Night 312", Team("haddad", "Karim Haddad", "HAD", 0xFFFF5A3C), Team("morrow", "Jake Morrow", "MOR", 0xFF4C8DFF),
            GameStatus.SCHEDULED, now + 6 * 60 * min, lengthMin = 300, venue = "Arena, Abu Dhabi", round = "Fight Night 312 · Lightweight title", tags = setOf(app.shasha.core.sports.GameTag.TITLE_FIGHT))
        return when (demoHero) {
            "clash" -> listOf(
                HeroSlide(item(a), EventSkin.MATCH_NIGHT, HeroReason.Clash, item(b)),
                HeroSlide(item(fight), EventSkin.FIGHT_NIGHT, null),
                HeroSlide(item(live), EventSkin.MATCH_NIGHT, null),
            )
            // A famous fixture with positions, form and the last meetings (the board's El Clásico, debug only).
            "derby" -> {
                val rm = Team("soccer:86", "Real Madrid", "RMA", 0xFFE0E4EA)
                val fcb = Team("soccer:83", "Barcelona", "BAR", 0xFFA50044)
                val g = Game("demo-derby", SportKind.FOOTBALL, "LaLiga", rm, fcb, GameStatus.SCHEDULED, kick, venue = "Santiago Bernabéu",
                    round = "Regular Season - 17", tags = setOf(app.shasha.core.sports.GameTag.DERBY), rivalry = app.shasha.core.sports.Rivalry.EL_CLASICO,
                    homeSpot = app.shasha.core.sports.TableSpot(1, 45), awaySpot = app.shasha.core.sports.TableSpot(2, 43), tableGap = 2,
                    homeForm = "WWDWW", awayForm = "WWWLW", headToHead = app.shasha.core.sports.HeadToHead(2, 1, 2))
                listOf(HeroSlide(item(g), EventSkin.MATCH_NIGHT, HeroReason.BothTeams), HeroSlide(item(a), EventSkin.MATCH_NIGHT, null))
            }
            "olympics" -> listOf(HeroSlide.games(demoGames(now), now), HeroSlide(item(a), EventSkin.MATCH_NIGHT, null))
            "fight" -> listOf(
                HeroSlide(item(fight), EventSkin.FIGHT_NIGHT, HeroReason.YourTeam(fight.home)),
                HeroSlide(item(a), EventSkin.MATCH_NIGHT, null),
            )
            else -> null
        }
    }
}
