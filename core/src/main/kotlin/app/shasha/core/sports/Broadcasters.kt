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

    /** ESPN league ("soccer/eng.1") → hints. */
    private val LEAGUES: Map<String, List<String>> = mapOf(
        // International
        "soccer/fifa.world" to listOf("bein sports", "fox sports", "telemundo", "tsn", "bbc", "itv"),
        "soccer/uefa.euro" to listOf("bein sports", "bbc", "itv", "fox sports", "rai", "tf1", "m6", "ard", "zdf"),
        "soccer/caf.nations" to listOf("bein sports", "supersport", "canal", "new world tv"),
        "soccer/afc.asian.cup" to listOf("bein sports", "ssc", "shahid"),
        "soccer/global.gulf_cup" to listOf("ssc", "alkass", "al kass", "dubai sports", "abu dhabi sports", "kuwait sport", "oman sport", "bahrain sport"),
        "soccer/uefa.champions" to UEFA, "soccer/uefa.europa" to UEFA, "soccer/uefa.europa.conf" to UEFA, "soccer/uefa.nations" to UEFA,
        "soccer/afc.champions" to listOf("ssc", "bein sports", "shahid"),
        "soccer/caf.champions" to listOf("bein sports", "supersport", "on time sports", "on sport"),
        "soccer/fifa.cwc" to listOf("dazn", "bein sports"),
        // Big five
        "soccer/eng.1" to listOf("sky sports", "tnt sports", "bein sports", "nbc", "usa network", "peacock", "canal", "supersport", "fubo", "stan sport", "dazn"),
        "soccer/esp.1" to listOf("movistar", "laliga", "dazn", "espn", "premier sports", "bein sports", "starzplay"),
        "soccer/ita.1" to listOf("dazn", "sky sport", "cbs sports", "paramount", "bein sports", "starzplay"),
        "soccer/ger.1" to listOf("sky sport", "dazn", "espn", "sport1", "bein sports"),
        "soccer/fra.1" to listOf("ligue 1", "bein sports", "dazn"),
        // Saudi
        "soccer/ksa.1" to listOf("ssc", "thmanyah", "shahid"),
        "soccer/ksa.kings.cup" to listOf("ssc", "thmanyah", "shahid"),
        // Cups
        "soccer/eng.fa" to listOf("tnt sports", "bbc", "espn", "bein sports"),
        "soccer/eng.league_cup" to listOf("sky sports", "bein sports"),
        "soccer/esp.copa_del_rey" to listOf("movistar", "rtve", "bein sports"),
        "soccer/ita.coppa_italia" to listOf("mediaset", "italia 1", "canale 5"),
        "soccer/ger.dfb_pokal" to listOf("sky sport", "ard", "zdf", "sport1"),
        "soccer/fra.coupe_de_france" to listOf("bein sports", "france tv", "france 2", "france 3"),
        // Others
        "soccer/eng.2" to listOf("sky sports"),
        "soccer/ned.1" to listOf("espn"),
        "soccer/por.1" to listOf("sport tv", "dazn"),
        "soccer/tur.1" to listOf("bein sports"),
        "soccer/usa.1" to listOf("mls", "apple tv", "fox sports"),
        "soccer/conmebol.libertadores" to listOf("bein sports", "espn", "paramount"),
        // Other sports
        "basketball/nba" to listOf("nba", "espn", "abc", "tnt", "sky sports", "bein sports", "sport tv", "dazn"),
        "basketball/euroleague" to listOf("euroleague", "dazn", "bein sports", "cosmote sport", "sport tv"),
        "hockey/nhl" to listOf("nhl", "espn", "tnt", "sportsnet", "tsn", "viaplay", "sky sport"),
        "baseball/mlb" to listOf("mlb", "espn", "fox sports", "tbs"),
        "football/nfl" to listOf("nfl", "espn", "fox", "cbs", "nbc", "sky sports", "dazn"),
        "rugby/270557" to listOf("premier sports", "rte", "tg4", "s4c", "supersport", "viaplay"),
        "rugby/270559" to listOf("canal", "bein sports", "france tv"),
        "rugby/267979" to listOf("tnt sports", "itv"),
        "rugby/180659" to listOf("bbc", "itv", "france tv", "rte", "virgin media"),
        "mma/ufc" to listOf("ufc", "espn", "tnt sports", "bein sports", "paramount"),
    )

    /** Each sport's general channel words, for leagues without their own list. */
    private val SPORT_WORDS = mapOf(
        "basketball" to listOf("basket"), "hockey" to listOf("hockey"), "baseball" to listOf("mlb"),
        "football" to listOf("nfl"), "rugby" to listOf("rugby"), "mma" to listOf("ufc", "mma"),
    )

    /** Hints for an ESPN league ("soccer/eng.1"), plus the sport's general words. */
    fun forLeague(leagueId: String): List<String> =
        (LEAGUES[leagueId].orEmpty() + SPORT_WORDS[leagueId.substringBefore('/')].orEmpty()).distinct()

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
