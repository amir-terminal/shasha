package app.shasha.core.sports

/** The sport tabs of 1.6, in the design's order. */
enum class FollowTab { FOOTBALL, MMA, BASKETBALL, TENNIS, MOTORSPORT, GOLF, EVENTS }

/**
 * A competition the viewer can follow on 1.6: a league (every game, or the big ones) or a tournament that takes
 * over Home while it's on. [id] is the competition id as it appears in games (`soccer/eng.1`), so a follow
 * matches a game without another lookup. [short] and the two colours draw the tile (initials, no logos).
 */
data class CompetitionChoice(
    val id: String,
    val name: String,
    val detail: String,
    val short: String,
    val tab: FollowTab,
    val sport: SportKind,
    val color: Long,
    val ink: Long,
    /** What a new follow starts as: club nights of continental cups are "Big games only". */
    val defaultMode: FollowMode = FollowMode.ALL,
    /** A light colour for text and the card's edge on dark (10.1 game cards: Premier League lilac, La Liga gold). */
    val accent: Long = 0xFF4CC2FF,
)

/**
 * The leagues and tournaments offered on 1.6, by ESPN league (the proxy's `LEAGUES` list has them all). Names are
 * plain text; tiles are initials on a colour.
 */
object FollowCatalog {
    private const val W = 0xFFFFFFFF
    private const val K = 0xFF05070A

    private fun football(id: String, name: String, country: String, short: String, color: Long, ink: Long = W, mode: FollowMode = FollowMode.ALL, tab: FollowTab = FollowTab.FOOTBALL, accent: Long = 0xFF4CC2FF) =
        CompetitionChoice("soccer/$id", name, country, short, tab, SportKind.FOOTBALL, color, ink, mode, accent)

    private fun basketball(id: String, name: String, where: String, short: String, color: Long, ink: Long = W, accent: Long = 0xFF4CC2FF) =
        CompetitionChoice("basketball/$id", name, where, short, FollowTab.BASKETBALL, SportKind.BASKETBALL, color, ink, accent = accent)

    /** Football leagues in the design's order, then a few more people in the app's regions follow. */
    val FOOTBALL = listOf(
        football("eng.1", "Premier League", "England", "PL", 0xFF3D195B, accent = 0xFFB78CFF),
        football("esp.1", "La Liga", "Spain", "LL", 0xFFE8B425, K, accent = 0xFFF2C14E),
        football("ger.1", "Bundesliga", "Germany", "BL", 0xFFD20515, accent = 0xFFFF5A5A),
        football("fra.1", "Ligue 1", "France", "L1", 0xFF1E3B8A, accent = 0xFF5B8CFF),
        football("ita.1", "Serie A", "Italy", "SA", 0xFF0A7A5A, accent = 0xFF4FD1C5),
        football("uefa.champions", "Champions League", "Europe", "CL", 0xFF0B1F5C, 0xFFC9D7FF, FollowMode.BIG_ONLY, accent = 0xFF8FB4FF),
        football("ksa.1", "Saudi Pro League", "Saudi Arabia", "SPL", 0xFF0E8A4F, accent = 0xFF3DD68C),
        football("afc.champions", "AFC Champions League", "Asia", "ACL", 0xFF0F2E5A, W, FollowMode.BIG_ONLY, accent = 0xFF7FB2FF),
    )

    val BASKETBALL = listOf(
        basketball("nba", "NBA", "USA", "NBA", 0xFF1D428A, accent = 0xFF6F9BFF),
        basketball("euroleague", "EuroLeague", "Europe", "EL", 0xFFE35205, accent = 0xFFFF9F43),
    )

    /** UFC: every card. Fighters are followed by name (search). */
    val MMA = listOf(
        CompetitionChoice("mma/ufc", "UFC", "Every card", "UFC", FollowTab.MMA, SportKind.FIGHT, 0xFF2A0A0A, W, accent = 0xFFFF7A5C),
    )

    /** ATP and WTA singles. Players are followed by name (search). */
    val TENNIS = listOf(
        CompetitionChoice("tennis/atp", "ATP", "Men's singles", "ATP", FollowTab.TENNIS, SportKind.TENNIS, 0xFF0B2A5C, W, accent = 0xFF7FB2FF),
        CompetitionChoice("tennis/wta", "WTA", "Women's singles", "WTA", FollowTab.TENNIS, SportKind.TENNIS, 0xFF3A1A5C, W, accent = 0xFFC9A2FF),
    )

    /** Formula 1: every session of every Grand Prix weekend. Drivers are followed by name (search). */
    val MOTORSPORT = listOf(
        CompetitionChoice("racing/f1", "Formula 1", "Every Grand Prix", "F1", FollowTab.MOTORSPORT, SportKind.MOTORSPORT, 0xFF5C0B0B, W, accent = 0xFFFF6A5C),
    )

    /** Golf tours: their tournaments. Golfers are followed by name (search), across every tour. */
    val GOLF = listOf(
        CompetitionChoice("golf/pga", "PGA Tour", "USA", "PGA", FollowTab.GOLF, SportKind.GOLF, 0xFF0B2A4A, W, accent = 0xFF7FB2FF),
        CompetitionChoice("golf/eur", "DP World Tour", "Europe and beyond", "DPWT", FollowTab.GOLF, SportKind.GOLF, 0xFF0B3D2E, W, accent = 0xFF7FD49B),
        CompetitionChoice("golf/lpga", "LPGA Tour", "Women's golf", "LPGA", FollowTab.GOLF, SportKind.GOLF, 0xFF3A1A5C, W, accent = 0xFFC9A2FF),
        CompetitionChoice("golf/liv", "LIV Golf", "Team events", "LIV", FollowTab.GOLF, SportKind.GOLF, 0xFF1A1A1A, W, accent = 0xFFE0E4EA),
    )

    /** Tournaments: every game while they're on (Festival skin in phase 5). */
    val EVENTS = listOf(
        football("fifa.world", "World Cup", "Every match", "WC", 0xFF5A0F1E, 0xFFF2C14E, tab = FollowTab.EVENTS, accent = 0xFFF2C14E),
        football("afc.asian.cup", "Asian Cup", "Every match", "AC", 0xFF0F2E5A, tab = FollowTab.EVENTS, accent = 0xFF7FB2FF),
        football("uefa.euro", "Euros", "Every match", "EU", 0xFF0B1F5C, 0xFFC9D7FF, tab = FollowTab.EVENTS, accent = 0xFF8FB4FF),
        football("caf.nations", "Africa Cup of Nations", "Every match", "AFC", 0xFF0B3D2E, 0xFF7FD49B, tab = FollowTab.EVENTS, accent = 0xFF7FD49B),
    )

    val ALL = FOOTBALL + BASKETBALL + MMA + TENNIS + MOTORSPORT + GOLF + EVENTS

    /**
     * Competition ids from the first sports provider (API-Sports), for converting follows saved before the move to
     * ESPN. Qatar (305), UAE (301), Egypt (233) and Morocco (200) have no ESPN league and are dropped.
     */
    val FROM_API_SPORTS: Map<String, String> = mapOf(
        "af:39" to "soccer/eng.1", "af:140" to "soccer/esp.1", "af:78" to "soccer/ger.1", "af:61" to "soccer/fra.1",
        "af:135" to "soccer/ita.1", "af:2" to "soccer/uefa.champions", "af:307" to "soccer/ksa.1", "af:17" to "soccer/afc.champions",
        "af:1" to "soccer/fifa.world", "af:7" to "soccer/afc.asian.cup", "af:4" to "soccer/uefa.euro", "af:6" to "soccer/caf.nations",
        "as-basketball:12" to "basketball/nba", "as-basketball:120" to "basketball/euroleague",
    )

    /**
     * Saved with an older provider id, to be converted: the first provider's ("af:541", "as-hockey:57") and boxers
     * by Boxerbook number ("boxing/pro:13936", 14 Dec 2026 only; now by slug).
     */
    fun isOldId(id: String) = id.startsWith("af:") || id.startsWith("as-") || OLD_BOXER.matches(id)

    private val OLD_BOXER = Regex("^boxing/pro:\\d{1,12}$")

    private val PERSON = Regex("^(mma/ufc|tennis/atp|tennis/wta|golf|racing):\\d{1,12}$")
    /** Boxers are known by their Boxerbook slug ("boxing/pro:anthony-joshua-q573463"). */
    private val BOXER = Regex("^boxing/pro:(?=[a-z0-9-]*[a-z])[a-z0-9-]{1,80}$")

    /** A fighter, boxer, tennis player, golfer or driver: they have a profile, not a team's season. */
    fun isPerson(id: String) = PERSON.matches(id) || BOXER.matches(id)

    fun byId(id: String) = ALL.firstOrNull { it.id == id }

    /** Football leagues with the viewer's own league first (Saudi Pro League for a TV set to Saudi Arabia). */
    fun football(region: TeamDirectory.Region?): List<CompetitionChoice> {
        val own = region?.let { r -> FOOTBALL.firstOrNull { it.id == r.league } } ?: return FOOTBALL
        return listOf(own) + (FOOTBALL - own)
    }

    fun tabOf(sport: SportKind): FollowTab = when (sport) {
        SportKind.FOOTBALL -> FollowTab.FOOTBALL
        SportKind.BASKETBALL -> FollowTab.BASKETBALL
        SportKind.FIGHT, SportKind.BOXING -> FollowTab.MMA
        SportKind.TENNIS -> FollowTab.TENNIS
        SportKind.MOTORSPORT -> FollowTab.MOTORSPORT
        SportKind.GOLF -> FollowTab.GOLF
        else -> FollowTab.EVENTS
    }

    /** Leagues and tournaments whose names start a word with [query] (the 1.6 search covers them locally). */
    fun search(query: String): List<CompetitionChoice> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        return ALL.filter { c -> (c.name + " " + c.detail + " " + c.short).lowercase().split(' ', '-').any { it.startsWith(q) } }
    }

    /**
     * The sports a profile's Home gets rows for, main sport first (1.6 › Your Home will look like): the order of
     * the tabs, counting teams by their sport and tournaments as football.
     */
    fun sports(teamSports: Collection<SportKind>, competitions: Collection<String>): List<SportKind> {
        val kinds = (teamSports + competitions.mapNotNull { byId(it)?.sport ?: sportOfId(it) }).toSet()
        return listOf(SportKind.FOOTBALL, SportKind.FIGHT, SportKind.BASKETBALL).filter { it in kinds } +
            kinds.filter { it != SportKind.FOOTBALL && it != SportKind.FIGHT && it != SportKind.BASKETBALL }.sortedBy { it.ordinal }
    }

    /** The sport of an id, team, game or competition ("soccer:359", "basketball/nba:13", "hockey/nhl"); null when unknown. */
    fun sportOfId(id: String): SportKind? = when (id.substringBefore(':').substringBefore('/')) {
        "soccer" -> SportKind.FOOTBALL
        "basketball" -> SportKind.BASKETBALL
        "hockey" -> SportKind.ICE_HOCKEY
        "baseball" -> SportKind.BASEBALL
        "football" -> SportKind.AMERICAN_FOOTBALL
        "rugby" -> SportKind.RUGBY
        "mma", "boxing" -> SportKind.FIGHT
        "tennis" -> SportKind.TENNIS
        "racing" -> SportKind.MOTORSPORT
        "golf" -> SportKind.GOLF
        else -> null
    }

    /** Big-game tags from the provider's round name ("Final", "Quarter-finals", "Round of 16"). */
    fun tagsOfRound(round: String?): Set<GameTag> {
        val r = round?.lowercase()?.trim() ?: return emptySet()
        return when {
            r == "final" || r.endsWith(" final") && !r.contains("semi") && !r.contains("quarter") -> setOf(GameTag.FINAL)
            KNOCKOUT_WORDS.any { it in r } -> setOf(GameTag.KNOCKOUT)
            else -> emptySet()
        }
    }

    /** "Regular Season - 17" → 17: a numbered matchday, when a round has one (ESPN's rounds are dates: null). */
    fun matchday(round: String?): Int? {
        val r = round?.trim() ?: return null
        if (!r.startsWith("Regular Season", ignoreCase = true)) return null
        return r.substringAfterLast('-').trim().toIntOrNull()?.takeIf { it > 0 }
    }

    /** "20261212-20261214" → its first and last dates: a league round from the proxy (a weekend or a midweek). */
    fun roundDates(round: String?): Pair<java.time.LocalDate, java.time.LocalDate>? {
        val m = round?.let { Regex("""^(\d{8})-(\d{8})$""").matchEntire(it) } ?: return null
        val f = java.time.format.DateTimeFormatter.BASIC_ISO_DATE
        return runCatching { java.time.LocalDate.parse(m.groupValues[1], f) to java.time.LocalDate.parse(m.groupValues[2], f) }.getOrNull()
    }

    private val KNOCKOUT_WORDS = listOf("semi-final", "semi final", "quarter-final", "quarter final", "round of 16", "round of 32", "8th finals", "play-off", "playoff", "knockout")
}
