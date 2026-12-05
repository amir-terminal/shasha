package app.shasha.core.sports

import app.shasha.core.service.NameNormalizer

/**
 * The channel families that usually show a competition, as words to look for in the user's own channel names
 * and groups ("bein sports" finds "AR| beIN SPORTS 1 HD"). A match makes a channel *Likely* for the game when
 * the guide doesn't name it. Rights change by country and season: this lists the well-known holders across
 * regions, and a channel only matches if it is in the user's sources. VERIFY each season.
 *
 * Hints are written as search keys: lowercase letters and digits, words separated by single spaces.
 */
object Broadcasters {
    private val UEFA = listOf("bein sports", "tnt sports", "cbs sports", "paramount", "canal", "dazn", "movistar", "sky sport", "amazon prime")

    /** API-Football league id → hints. */
    private val FOOTBALL: Map<Int, List<String>> = mapOf(
        // International
        1 to listOf("bein sports", "fox sports", "telemundo", "tsn", "bbc", "itv"), // World Cup
        4 to listOf("bein sports", "bbc", "itv", "fox sports", "rai", "tf1", "m6", "ard", "zdf"), // Euro
        9 to listOf("bein sports", "fox sports", "tsn", "espn"), // Copa America
        6 to listOf("bein sports", "supersport", "canal", "new world tv"), // Africa Cup of Nations
        2 to UEFA, 3 to UEFA, 848 to UEFA,
        17 to listOf("ssc", "bein sports", "shahid"), // AFC Champions League
        12 to listOf("bein sports", "supersport", "on time sports", "on sport"), // CAF Champions League
        // Big five
        39 to listOf("sky sports", "tnt sports", "bein sports", "nbc", "usa network", "peacock", "canal", "supersport", "fubo", "stan sport", "dazn"),
        140 to listOf("movistar", "laliga", "dazn", "espn", "premier sports", "bein sports", "starzplay"),
        135 to listOf("dazn", "sky sport", "cbs sports", "paramount", "bein sports", "starzplay"),
        78 to listOf("sky sport", "dazn", "espn", "sport1", "bein sports"),
        61 to listOf("ligue 1", "bein sports", "dazn"),
        // Arab and North African leagues
        307 to listOf("ssc", "thmanyah", "shahid"), // Saudi Pro League
        233 to listOf("on time sports", "on sport", "ontime"), // Egypt
        200 to listOf("arryadia", "al aoula"), // Morocco Botola
        202 to listOf("watania", "el watania"), // Tunisia
        186 to listOf("eptv", "canal algerie", "programme national"), // Algeria
        // Cups
        45 to listOf("tnt sports", "bbc", "espn", "bein sports"), // FA Cup
        143 to listOf("movistar", "rtve", "bein sports"), // Copa del Rey
        137 to listOf("mediaset", "italia 1", "canale 5"), // Coppa Italia
        81 to listOf("sky sport", "ard", "zdf", "sport1"), // DFB-Pokal
        66 to listOf("bein sports", "france tv", "france 2", "france 3"), // Coupe de France
        // Others
        88 to listOf("espn"), // Eredivisie
        94 to listOf("sport tv", "dazn"), // Primeira Liga
        253 to listOf("mls", "apple tv", "fox sports"), // MLS
    )

    fun football(leagueId: Int): List<String> = FOOTBALL[leagueId].orEmpty()

    /** Other sports: league id (API-Sports, per sport) → hints, plus the sport's general channels. */
    private val OTHER: Map<SportKind, Pair<Map<Int, List<String>>, List<String>>> = mapOf(
        SportKind.BASKETBALL to (mapOf(
            12 to listOf("nba", "espn", "abc", "tnt", "sky sports", "bein sports", "sport tv", "dazn"), // NBA
            120 to listOf("euroleague", "dazn", "bein sports", "cosmote sport", "sport tv"), // EuroLeague
            117 to listOf("movistar", "dazn"), // Liga ACB
        ) to listOf("basket")),
        SportKind.ICE_HOCKEY to (mapOf(
            57 to listOf("nhl", "espn", "tnt", "sportsnet", "tsn", "viaplay", "sky sport"), // NHL
            35 to listOf("khl", "match"), // KHL
            47 to listOf("shl", "tv4", "c more"), // SHL
            16 to listOf("liiga", "c more", "mtv"), // Liiga
        ) to listOf("hockey")),
        SportKind.RUGBY to (mapOf(
            76 to listOf("premier sports", "rte", "tg4", "s4c", "supersport", "viaplay"), // United Rugby Championship
            16 to listOf("canal", "bein sports", "france tv"), // Top 14
            13 to listOf("tnt sports", "itv"), // Premiership Rugby
            112 to listOf("sevens", "supersport", "sky sport"), 128 to listOf("sevens", "supersport", "sky sport"), // Sevens
        ) to listOf("rugby")),
        SportKind.BASEBALL to (mapOf(1 to listOf("mlb", "espn", "fox sports", "tbs")) to listOf("mlb")),
        SportKind.HANDBALL to (emptyMap<Int, List<String>>() to listOf("ehf", "handball")),
        SportKind.VOLLEYBALL to (emptyMap<Int, List<String>>() to listOf("volley", "volleyball")),
    )

    fun forLeague(kind: SportKind, leagueId: Int): List<String> =
        if (kind == SportKind.FOOTBALL) football(leagueId) else OTHER[kind]?.let { (leagues, general) -> leagues[leagueId].orEmpty() + general }.orEmpty()

    /** A channel name or group as a search key; playlists often write a ball for the o ("beIN Sp⚽rts"). */
    fun key(text: String): String = NameNormalizer.searchKey(text.replace('⚽', 'o'))

    /**
     * Does [hint] appear as whole words in [text] (already a search key)? A trailing number may be stuck to
     * the last word ("ssc1"), and long hints also match with the spaces left out ("beinsports 2").
     */
    fun matches(hint: String, text: String): Boolean {
        if (hint.isBlank() || text.isBlank()) return false
        val words = text.split(' ')
        val want = hint.split(' ')
        for (i in 0..words.size - want.size) {
            val ok = want.indices.all { j ->
                val w = words[i + j]
                w == want[j] || (j == want.lastIndex && w.startsWith(want[j]) && w.length > want[j].length && w.substring(want[j].length).all(Char::isDigit))
            }
            if (ok) return true
        }
        val compact = hint.replace(" ", "")
        return compact.length >= 8 && want.size > 1 && words.any { it.startsWith(compact) && it.substring(compact.length).all(Char::isDigit) }
    }
}
