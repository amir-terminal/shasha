package app.shasha.core.sports

/**
 * Famous fixtures that are big whatever the table says, by the provider's team ids (ESPN, "soccer:86"), in either
 * order. [Rivalry.key] names it; the app turns the key into "El Clásico" / "الكلاسيكو".
 */
enum class Rivalry(val a: String, val b: String) {
    EL_CLASICO("86", "83"),
    MADRID_DERBY("86", "1068"),
    SEVILLE_DERBY("243", "244"),
    NORTH_LONDON_DERBY("359", "367"),
    MANCHESTER_DERBY("382", "360"),
    MERSEYSIDE_DERBY("364", "368"),
    NORTH_WEST_DERBY("364", "360"),
    DER_KLASSIKER("132", "124"),
    REVIERDERBY("124", "133"),
    LE_CLASSIQUE("160", "176"),
    DERBY_DELLA_MADONNINA("110", "103"),
    DERBY_D_ITALIA("111", "110"),
    DERBY_DELLA_CAPITALE("104", "112"),
    RIYADH_DERBY("929", "817"),
    JEDDAH_DERBY("2276", "8346"),
    O_CLASSICO("437", "1929"),
    LISBON_DERBY("1929", "2250"),
    DE_KLASSIEKER("139", "142"),
    OLD_FIRM("256", "257"),
    INTERCONTINENTAL_DERBY("432", "436"),
    SUPERCLASICO("5", "16");

    fun matches(x: String, y: String) = (x == a && y == b) || (x == b && y == a)
}

/** A side's place in the league: [rank] and [points] (football only). */
data class TableSpot(val rank: Int, val points: Int? = null)

/** The last meetings: wins for the home side, draws, wins for the away side. */
data class HeadToHead(val homeWins: Int, val draws: Int, val awayWins: Int) {
    val games get() = homeWins + draws + awayWins
}

object BigGames {
    /** Both sides in the top [TOP] of their league: a top-of-the-table game counts as big. */
    const val TOP = 4

    /** The rivalry between two football clubs ("soccer:86", "soccer:83"), or null. */
    fun rivalry(homeId: String, awayId: String): Rivalry? {
        if (!homeId.startsWith("soccer:") || !awayId.startsWith("soccer:")) return null
        val h = homeId.removePrefix("soccer:")
        val a = awayId.removePrefix("soccer:")
        return Rivalry.entries.firstOrNull { it.matches(h, a) }
    }

    fun topClash(home: TableSpot?, away: TableSpot?) = home != null && away != null && home.rank <= TOP && away.rank <= TOP

    /** Points between the sides when both are known. */
    fun gap(home: TableSpot?, away: TableSpot?): Int? {
        val h = home?.points ?: return null
        val a = away?.points ?: return null
        return kotlin.math.abs(h - a)
    }
}
