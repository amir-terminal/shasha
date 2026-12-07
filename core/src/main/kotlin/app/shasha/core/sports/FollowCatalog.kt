package app.shasha.core.sports

/** The sport tabs of 1.6, in the design's order. */
enum class FollowTab { FOOTBALL, MMA, BASKETBALL, EVENTS }

/**
 * A competition the viewer can follow on 1.6: a league (every game, or the big ones) or a tournament that takes
 * over Home while it's on. [id] is the provider's competition id as it appears in games (`af:39`), so a follow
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
 * The leagues and tournaments offered on 1.6 (VERIFY ids against the provider's /leagues; the football ones
 * are the ones `ApiFootballFeed.PRIORITY` already uses). Names are plain text; tiles are initials on a colour.
 */
object FollowCatalog {
    private const val W = 0xFFFFFFFF
    private const val K = 0xFF05070A

    private fun football(id: Int, name: String, country: String, short: String, color: Long, ink: Long = W, mode: FollowMode = FollowMode.ALL, tab: FollowTab = FollowTab.FOOTBALL, accent: Long = 0xFF4CC2FF) =
        CompetitionChoice("af:$id", name, country, short, tab, SportKind.FOOTBALL, color, ink, mode, accent)

    private fun basketball(id: Int, name: String, where: String, short: String, color: Long, ink: Long = W, accent: Long = 0xFF4CC2FF) =
        CompetitionChoice("as-basketball:$id", name, where, short, FollowTab.BASKETBALL, SportKind.BASKETBALL, color, ink, accent = accent)

    /** Football leagues in the design's order, then a few more people in the app's regions follow. */
    val FOOTBALL = listOf(
        football(39, "Premier League", "England", "PL", 0xFF3D195B, accent = 0xFFB78CFF),
        football(140, "La Liga", "Spain", "LL", 0xFFE8B425, K, accent = 0xFFF2C14E),
        football(78, "Bundesliga", "Germany", "BL", 0xFFD20515, accent = 0xFFFF5A5A),
        football(61, "Ligue 1", "France", "L1", 0xFF1E3B8A, accent = 0xFF5B8CFF),
        football(135, "Serie A", "Italy", "SA", 0xFF0A7A5A, accent = 0xFF4FD1C5),
        football(2, "Champions League", "Europe", "CL", 0xFF0B1F5C, 0xFFC9D7FF, FollowMode.BIG_ONLY, accent = 0xFF8FB4FF),
        football(307, "Saudi Pro League", "Saudi Arabia", "SPL", 0xFF0E8A4F, accent = 0xFF3DD68C),
        football(305, "Qatar Stars League", "Qatar", "QSL", 0xFF7A1E3A, accent = 0xFFC77DFF),
        football(301, "UAE Pro League", "United Arab Emirates", "UAE", 0xFF1D5C3A, accent = 0xFF6FD3B0),
        football(233, "Egyptian Premier League", "Egypt", "EPL", 0xFF8A1C1C, accent = 0xFFFF7A7A),
        football(200, "Botola Pro", "Morocco", "BP", 0xFF0F5C2E, accent = 0xFF5FD38A),
        football(17, "AFC Champions League", "Asia", "ACL", 0xFF0F2E5A, W, FollowMode.BIG_ONLY, accent = 0xFF7FB2FF),
    )

    val BASKETBALL = listOf(
        basketball(12, "NBA", "USA", "NBA", 0xFF1D428A, accent = 0xFF6F9BFF),
        basketball(120, "EuroLeague", "Europe", "EL", 0xFFE35205, accent = 0xFFFF9F43),
    )

    /** Tournaments: every game while they're on (Festival skin in phase 5). */
    val EVENTS = listOf(
        football(1, "World Cup", "Every match", "WC", 0xFF5A0F1E, 0xFFF2C14E, tab = FollowTab.EVENTS, accent = 0xFFF2C14E),
        football(7, "Asian Cup", "Every match", "AC", 0xFF0F2E5A, tab = FollowTab.EVENTS, accent = 0xFF7FB2FF),
        football(4, "Euros", "Every match", "EU", 0xFF0B1F5C, 0xFFC9D7FF, tab = FollowTab.EVENTS, accent = 0xFF8FB4FF),
        football(6, "Africa Cup of Nations", "Every match", "AFC", 0xFF0B3D2E, 0xFF7FD49B, tab = FollowTab.EVENTS, accent = 0xFF7FD49B),
    )

    val ALL = FOOTBALL + BASKETBALL + EVENTS

    fun byId(id: String) = ALL.firstOrNull { it.id == id }

    /** Football leagues with the viewer's own league first (Saudi Pro League for a TV set to Saudi Arabia). */
    fun football(region: TeamDirectory.Region?): List<CompetitionChoice> {
        val own = region?.let { r -> FOOTBALL.firstOrNull { it.id == "af:${r.league}" } } ?: return FOOTBALL
        return listOf(own) + (FOOTBALL - own)
    }

    fun tabOf(sport: SportKind): FollowTab = when (sport) {
        SportKind.FOOTBALL -> FollowTab.FOOTBALL
        SportKind.BASKETBALL -> FollowTab.BASKETBALL
        SportKind.FIGHT, SportKind.BOXING -> FollowTab.MMA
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

    /** The sport of a provider id, team or competition ("af:541", "as-hockey:57"); null when unknown. */
    fun sportOfId(id: String): SportKind? = when {
        id.startsWith(ApiFootballFeed.ID_PREFIX) -> SportKind.FOOTBALL
        id.startsWith("as-") -> id.removePrefix("as-").substringBefore(':').let { path -> ApiSportsGamesFeed.Sport.ALL.firstOrNull { it.path == path }?.kind }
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

    /** "Regular Season - 17" → 17: the matchday of a league round; null for cup rounds and unknown names. */
    fun matchday(round: String?): Int? {
        val r = round?.trim() ?: return null
        if (!r.startsWith("Regular Season", ignoreCase = true)) return null
        return r.substringAfterLast('-').trim().toIntOrNull()?.takeIf { it > 0 }
    }

    private val KNOCKOUT_WORDS = listOf("semi-final", "semi final", "quarter-final", "quarter final", "round of 16", "round of 32", "8th finals", "play-off", "playoff", "knockout")
}
