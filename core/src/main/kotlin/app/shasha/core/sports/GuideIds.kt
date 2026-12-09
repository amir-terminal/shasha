package app.shasha.core.sports

/**
 * A channel's guide id in the community (iptv-org) form most providers use: `beINSports1En.qa`, `SkySportsFootball.uk`,
 * `canalplussport.fr@HD`. The part after the dot is the country the feed is made for; the part before names the
 * channel. Ids without a country (`12345`, `bein1`) give null.
 */
data class GuideId(val base: String, val country: String) {
    companion object {
        private val FORM = Regex("""^([A-Za-z0-9+_-]{3,60})\.([a-z]{2})(?:@.*)?$""", RegexOption.IGNORE_CASE)
        private val LANGUAGE_SUFFIX = Regex("""\d(en|ar|fr|es|tr|de)$""")

        fun parse(id: String?): GuideId? {
            val m = FORM.matchEntire(id?.trim() ?: return null) ?: return null
            val base = m.groupValues[1].lowercase().replace("+", "plus").replace(Regex("[^a-z0-9]"), "")
            return GuideId(base, m.groupValues[2].lowercase())
        }

        /** A language written into the id ("beINSports1En" → en), else the country's main language. */
        fun languageOf(g: GuideId): String? {
            LANGUAGE_SUFFIX.find(g.base)?.groupValues?.get(1)?.let { return it }
            return COUNTRY_LANGUAGE[g.country]
        }

        private val COUNTRY_LANGUAGE = mapOf(
            "qa" to "ar", "ae" to "ar", "sa" to "ar", "eg" to "ar", "kw" to "ar", "bh" to "ar", "om" to "ar", "jo" to "ar", "lb" to "ar",
            "iq" to "ar", "ma" to "ar", "dz" to "ar", "tn" to "ar", "ly" to "ar",
            "fr" to "fr", "es" to "es", "it" to "it", "de" to "de", "at" to "de", "tr" to "tr", "pt" to "pt", "nl" to "nl", "pl" to "pl",
            "uk" to "en", "gb" to "en", "us" to "en", "ie" to "en", "au" to "en", "il" to "he", "ru" to "ru", "gr" to "el",
        )
    }
}

/**
 * Who shows a competition in a country, as guide id families (the start of the id: `beinsports`, `skysports`). With a
 * guide id this is sharper than [Broadcasters]' name words: beIN France doesn't show the Premier League (Canal+
 * does), beIN MENA does. Rights change by season: this is the 2026–27 picture, **VERIFY** each summer. A country
 * not listed for a competition gives [Rights.Verdict.UNKNOWN], and the name words decide as before.
 */
object Rights {
    enum class Verdict { YES, NO, UNKNOWN }

    /** beIN MENA, Thmanyah, SSC and Alkass feeds carry .qa/.sa/.ae ids; they all serve the whole region. */
    private val MENA = setOf("qa", "sa", "ae", "eg", "kw", "bh", "om", "jo", "lb", "iq", "ma", "dz", "tn", "ly")
    private val UK = setOf("uk", "gb")

    /** Ids that are a family's but never show games: news, cinema, other sports. */
    private val NOT_GAMES = listOf(
        "news", "haber", "cinema", "docs", "dokument", "kids", "series", "seriale", "film", "boxoffice", "grandecran", "reality",
        "justice", "f1", "golf", "tennis", "cricket", "racing", "motogp", "motorsport", "rugby", "nba", "blitz", "psl", "sport24",
    )

    private val BEIN = listOf("beinsports")
    private val EUROPE_CUPS = listOf("soccer/uefa.champions", "soccer/uefa.europa", "soccer/uefa.europa.conf")

    /** region → competition → families. */
    private val TABLE: List<Triple<Set<String>, List<String>, List<String>>> = listOf(
        // Middle East and North Africa
        Triple(MENA, listOf(
            "soccer/eng.1", "soccer/esp.1", "soccer/ita.1", "soccer/ger.1", "soccer/fra.1", "soccer/tur.1", "soccer/eng.fa", "soccer/eng.league_cup",
            "soccer/esp.copa_del_rey", "soccer/ita.coppa_italia", "soccer/ger.dfb_pokal", "soccer/fra.coupe_de_france", "soccer/fifa.world",
            "soccer/uefa.euro", "soccer/uefa.nations", "soccer/caf.nations", "soccer/caf.champions", "soccer/conmebol.libertadores", "basketball/nba",
        ) + EUROPE_CUPS, BEIN),
        Triple(MENA, listOf("soccer/ksa.1", "soccer/ksa.kings.cup"), listOf("thmanyah", "ssc")),
        // France
        Triple(setOf("fr"), listOf("soccer/eng.1", "rugby/270559") + EUROPE_CUPS, listOf("canalplus")),
        Triple(setOf("fr"), listOf("soccer/esp.1", "soccer/ita.1", "soccer/ger.1", "basketball/nba"), BEIN),
        Triple(setOf("fr"), listOf("soccer/fra.1"), listOf("ligue1", "beinsports")),
        // United Kingdom
        Triple(UK, listOf("soccer/eng.1"), listOf("skysports", "tntsports")),
        Triple(UK, listOf("soccer/ger.1", "soccer/eng.league_cup", "soccer/eng.2", "basketball/nba"), listOf("skysports")),
        Triple(UK, listOf("soccer/ita.1", "soccer/eng.fa") + EUROPE_CUPS, listOf("tntsports")),
        Triple(UK, listOf("soccer/esp.1"), listOf("premiersports")),
        // United States
        Triple(setOf("us"), listOf("soccer/eng.1"), listOf("nbc", "usanetwork", "peacock")),
        Triple(setOf("us"), listOf("soccer/ita.1") + EUROPE_CUPS, listOf("cbs", "paramountplus")),
        Triple(setOf("us"), listOf("soccer/esp.1", "soccer/ger.1"), listOf("espn")),
        // Germany, Italy, Spain, Turkey, Portugal, the Netherlands, Poland, Africa
        Triple(setOf("de", "at"), listOf("soccer/ger.1", "soccer/eng.1"), listOf("skysport", "dazn")),
        Triple(setOf("de", "at"), EUROPE_CUPS, listOf("dazn", "primevideo", "amazon")),
        Triple(setOf("it"), listOf("soccer/ita.1"), listOf("dazn", "skysport")),
        Triple(setOf("it"), listOf("soccer/eng.1") + EUROPE_CUPS, listOf("skysport", "primevideo", "amazon")),
        Triple(setOf("es"), listOf("soccer/esp.1"), listOf("movistar", "dazn", "laliga")),
        Triple(setOf("es"), EUROPE_CUPS, listOf("movistar")),
        Triple(setOf("tr"), listOf("soccer/tur.1", "soccer/eng.1"), BEIN),
        Triple(setOf("pt"), listOf("soccer/por.1"), listOf("sporttv", "dazn")),
        Triple(setOf("nl"), listOf("soccer/ned.1"), listOf("espn")),
        Triple(setOf("pl"), listOf("soccer/eng.1") + EUROPE_CUPS, listOf("canalplus")),
        Triple(setOf("za", "ng", "ke", "gh"), listOf("soccer/eng.1", "soccer/esp.1"), listOf("supersport")),
    )

    private val byKey: Map<Pair<String, String>, List<String>> = buildMap<Pair<String, String>, MutableList<String>> {
        for ((countries, competitions, families) in TABLE) for (c in countries) for (comp in competitions) getOrPut(c to comp) { ArrayList() } += families
    }

    /** Does the channel with guide id [g] show [competitionId] ("soccer/eng.1") in its country? */
    fun verdict(competitionId: String?, g: GuideId?): Verdict {
        if (competitionId == null || g == null) return Verdict.UNKNOWN
        val families = byKey[g.country to competitionId] ?: return Verdict.UNKNOWN
        if (NOT_GAMES.any { it in g.base }) return Verdict.NO
        return if (families.any { g.base.startsWith(it) }) Verdict.YES else Verdict.NO
    }

}
