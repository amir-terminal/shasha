package app.shasha.tv.ui.screens.teams

import android.util.Log
import app.shasha.core.client.SourceException
import app.shasha.core.sports.SportKind
import app.shasha.core.sports.SportsFeed
import app.shasha.core.sports.TeamChoice
import app.shasha.core.sports.TeamDirectory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Why a search came back empty-handed; the screen names it. */
enum class TeamProblem { BUSY, FAILED }

data class TeamPickerState(
    val query: String = "",
    val popular: List<TeamChoice> = emptyList(),
    val popularLoading: Boolean = true,
    /** Search answers; null while no search is on (blank or under three letters). */
    val results: List<TeamChoice>? = null,
    val searching: Boolean = false,
    val problem: TeamProblem? = null,
    /** Followed teams in the order picked. */
    val picked: List<TeamChoice> = emptyList(),
) {
    val pickedIds: Set<String> get() = picked.mapTo(HashSet()) { it.id }

    /** What the grid shows: search answers, or followed teams first and then the popular ones. */
    val shown: List<TeamChoice> get() = results ?: (picked + popular).distinctBy { it.id }
}

/**
 * Team search and "Popular in your region" for the Teams step (01-06) and Edit profile › Teams you follow.
 * Searches wait until typing pauses, need three letters, and cover football plus the other sports picked
 * that the provider has teams for.
 */
class TeamPicker(
    private val scope: CoroutineScope,
    private val feed: SportsFeed,
    private val directory: TeamDirectory,
    private val regionCode: () -> String?,
) {
    private val _state = MutableStateFlow(TeamPickerState())
    val state: StateFlow<TeamPickerState> = _state.asStateFlow()

    private var sports: Set<SportKind> = setOf(SportKind.FOOTBALL)
    private var search: Job? = null
    private var popularJob: Job? = null

    fun start(picked: List<TeamChoice>) {
        _state.update { it.copy(picked = picked, query = "", results = null, searching = false, problem = null) }
        loadPopular()
    }

    fun setSports(kinds: Set<SportKind>) {
        val k = kinds + SportKind.FOOTBALL
        if (k == sports) return
        sports = k
        loadPopular()
        if (_state.value.results != null) setQuery(_state.value.query, force = true)
    }

    fun toggle(team: TeamChoice) = _state.update { s ->
        s.copy(picked = if (s.picked.any { it.id == team.id }) s.picked.filterNot { it.id == team.id } else s.picked + team)
    }

    fun setQuery(q: String, force: Boolean = false) {
        if (!force && q == _state.value.query) return
        search?.cancel()
        val text = q.trim()
        if (text.length < 3) {
            _state.update { it.copy(query = q, results = null, searching = false, problem = null) }
            return
        }
        _state.update { it.copy(query = q, searching = true, problem = null) }
        search = scope.launch {
            delay(SEARCH_PAUSE_MS)
            var problem: TeamProblem? = null
            val found = ArrayList<TeamChoice>()
            for (kind in sports) {
                val sport = TeamDirectory.TeamSport.forKind(kind) ?: continue
                try {
                    found += directory.search(text, sport)
                } catch (e: SourceException) {
                    Log.w(TAG, "Team search failed: ${e.javaClass.simpleName}")
                    problem = if (e is SourceException.Http && e.code == 429) TeamProblem.BUSY else problem ?: TeamProblem.FAILED
                }
            }
            // Teams from the viewer's country first ("hilal" in Saudi Arabia means Al-Hilal Saudi FC).
            val country = region()?.country
            val ranked = found.distinctBy { t -> t.id }.sortedBy { t -> if (country != null && t.detail?.startsWith(country, ignoreCase = true) == true) 0 else 1 }
            _state.update { it.copy(results = ranked, searching = false, problem = problem.takeIf { found.isEmpty() }) }
        }
    }

    private fun region() = TeamDirectory.region(regionCode() ?: Locale.getDefault().country)

    private fun loadPopular() {
        popularJob?.cancel()
        _state.update { it.copy(popularLoading = it.popular.isEmpty()) }
        popularJob = scope.launch {
            val zone = ZoneId.systemDefault()
            val day = LocalDate.now(zone)
            val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val games = runCatching { feed.games(from, to) }.getOrDefault(emptyList())
            val region = region()
            val league = region?.let { r ->
                runCatching { directory.league(r) }.onFailure { Log.w(TAG, "League teams failed: ${it.javaClass.simpleName}") }.getOrDefault(emptyList())
            }.orEmpty()
            _state.update { it.copy(popular = TeamDirectory.popular(games, region, league, sports), popularLoading = false) }
        }
    }

    private companion object {
        const val TAG = "TeamPicker"
        const val SEARCH_PAUSE_MS = 700L
    }
}

/** The setup step's sport chips that have teams on the provider. */
fun sportKindOf(key: String): SportKind? = when (key) {
    "football" -> SportKind.FOOTBALL
    "basketball" -> SportKind.BASKETBALL
    else -> null
}
