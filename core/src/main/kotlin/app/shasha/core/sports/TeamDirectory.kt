package app.shasha.core.sports

import app.shasha.core.service.NameNormalizer

/**
 * A team someone can follow; [id] is the same id games carry ("soccer:359"), so a followed team is found in any
 * game. [names]: other names it goes by, from the provider.
 */
data class TeamChoice(val id: String, val name: String, val detail: String?, val crestUrl: String?, val sport: SportKind, val names: List<String> = emptyList())

/**
 * Teams through the Shasha sports proxy: search by name and a league's teams. The proxy keeps answers a week, so
 * ESPN is asked once per name for everyone. Errors are thrown as [app.shasha.core.client.SourceException].
 */
class TeamDirectory(private val sports: ShashaSports?) {
    /** A country's top football league ("soccer/ksa.1"). */
    data class Region(val code: String, val country: String, val league: String)

    /** Teams named like [query] (3+ letters) in [kind] (any sport when null), names starting with it first. */
    suspend fun search(query: String, kind: SportKind? = null): List<TeamChoice> = sports?.searchTeams(query, kind).orEmpty()

    /** The clubs of [region]'s top league. */
    suspend fun league(region: Region): List<TeamChoice> = sports?.leagueTeams(region.league).orEmpty()

    companion object {
        /** Countries with a top league on ESPN. ESPN has no UAE, Qatar, Egypt or Morocco league: no region there. */
        val REGIONS = listOf(
            Region("SA", "Saudi Arabia", "soccer/ksa.1"),
            Region("GB", "England", "soccer/eng.1"), Region("ES", "Spain", "soccer/esp.1"), Region("DE", "Germany", "soccer/ger.1"),
            Region("IT", "Italy", "soccer/ita.1"), Region("FR", "France", "soccer/fra.1"), Region("NL", "Netherlands", "soccer/ned.1"),
            Region("PT", "Portugal", "soccer/por.1"), Region("TR", "Turkey", "soccer/tur.1"), Region("BE", "Belgium", "soccer/bel.1"),
            Region("US", "USA", "soccer/usa.1"), Region("SC", "Scotland", "soccer/sco.1"),
        )

        /** A followed team as saved (id, name, detail): its sport from the id, a football club's crest at ESPN's usual address. */
        fun saved(id: String, name: String, detail: String?): TeamChoice {
            val sport = FollowCatalog.sportOfId(id) ?: SportKind.FOOTBALL
            val n = id.substringAfterLast(':').toLongOrNull()
            val crest = if (id.startsWith("soccer:") && n != null) "https://a.espncdn.com/i/teamlogos/soccer/500/$n.png" else null
            return TeamChoice(id, name, detail, crest, sport)
        }

        fun region(code: String?): Region? = code?.uppercase()?.let { c -> REGIONS.firstOrNull { it.code == c } }

        /**
         * "Popular in your region": teams in today's big games first (the feed lists the big competitions first),
         * then teams playing today in the viewer's country's league, then the clubs of that league.
         */
        fun popular(today: List<Game>, region: Region?, leagueTeams: List<TeamChoice>, sports: Set<SportKind> = setOf(SportKind.FOOTBALL), bigGames: Int = 3, limit: Int = 12): List<TeamChoice> {
            fun choices(g: Game) = listOf(g.home, g.away).map { TeamChoice(it.id, it.name, g.competition.ifBlank { null }, it.crestUrl, g.sport, it.names) }
            val games = today.filter { it.sport in sports }
            val big = games.take(bigGames).flatMap(::choices)
            val home = region?.let { r -> games.filter { it.competitionId == r.league }.flatMap(::choices) }.orEmpty()
            return (big + home + leagueTeams).distinctBy { it.id }.take(limit)
        }

        /**
         * The new id of a team followed with the first provider's id, from a search by its old name. Names are
         * compared by their meaningful words (without "Al", "FC" and the like): "Al-Hilal Saudi FC" finds "Al Hilal".
         * The clear best match wins if it shares at least half its words; a tie or a weak match gives null, and the
         * profile is asked to pick that team again.
         */
        fun match(oldName: String, found: List<TeamChoice>): TeamChoice? {
            val want = words(oldName)
            if (want.isEmpty()) return null
            val scored = found.map { t ->
                t to (listOf(t.name) + t.names).maxOf { n ->
                    val have = words(n)
                    if (have.isEmpty()) 0.0 else (want intersect have).size.toDouble() / (want union have).size
                }
            }.sortedByDescending { it.second }
            val best = scored.firstOrNull() ?: return null
            if (best.second < 0.5) return null
            if (scored.getOrNull(1)?.second == best.second) return null
            return best.first
        }

        private val FILLER = setOf("al", "el", "fc", "cf", "afc", "sc", "ac", "cd", "ud", "sv", "fk", "sk", "club", "de", "the", "saudi")

        private fun words(name: String): Set<String> =
            NameNormalizer.searchKey(name).split(' ').filter { it.isNotBlank() && it !in FILLER }.toSet()
    }
}

/** The team as games draw it: initials, a stable tone and the crest. */
fun TeamChoice.asTeam(): Team = Teams.make(id, name, null, null, crestUrl, names)
