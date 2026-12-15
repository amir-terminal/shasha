package app.shasha.tv.ui.screens.edithome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.service.HomeContext
import app.shasha.core.service.HomeLayout
import app.shasha.core.service.HomeLayouts
import app.shasha.core.service.HomeOrderer
import app.shasha.core.service.HomeRowId
import app.shasha.core.service.HomeRowPref
import app.shasha.core.service.Interest
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.SportKind
import app.shasha.tv.data.ProfileSession
import app.shasha.tv.data.db.FollowedCompetitionEntity
import app.shasha.tv.data.db.FollowedTeamEntity
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ShashaDatabase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A sport row's follows, for its line ("Premier League, La Liga + 4 teams"). */
data class SportFollows(val leagues: List<String>, val teams: Int)

data class EditHomeState(
    val loaded: Boolean = false,
    val rows: List<HomeRowPref> = emptyList(),
    val layout: HomeLayout = HomeLayout(),
    /** The profile's main sport (its row can't be... it can, but it is marked MAIN SPORT). */
    val main: SportKind? = null,
    val follows: Map<SportKind, SportFollows> = emptyMap(),
    val teams: List<FollowedTeamEntity> = emptyList(),
)

/**
 * 10.5 Edit Home: the profile's rows in Home's order (or its saved one), each with when it shows, and the hero
 * switches. Every change is saved at once; Home follows it through the profile.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class EditHomeViewModel @Inject constructor(
    private val db: ShashaDatabase,
    session: ProfileSession,
) : ViewModel() {
    private val profile = session.activeId.flatMapLatest { id -> id?.let { db.profiles().observe(it) } ?: flowOf(null) }

    val state: StateFlow<EditHomeState> = profile.flatMapLatest { p ->
        if (p == null) flowOf(EditHomeState(loaded = true))
        else combine(db.teams().observe(p.id), db.teams().observeCompetitions(p.id)) { t, c -> build(p, t, c) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, EditHomeState())

    private var current: ProfileEntity? = null

    private fun build(p: ProfileEntity, teams: List<FollowedTeamEntity>, comps: List<FollowedCompetitionEntity>): EditHomeState {
        current = p
        val layout = HomeLayout.decode(p.homeLayout)
        val sports = FollowCatalog.sports(teams.mapNotNull { FollowCatalog.sportOfId(it.teamId) }, comps.map { it.competitionId })
        val ctx = HomeContext(Interest.decode(p.interests), kids = p.kids, followsTeams = teams.isNotEmpty())
        // Sports Home has no follows for still get a row to switch on (Football first, as Home's main sport).
        val all = (sports.ifEmpty { listOf(SportKind.FOOTBALL) } + SHOWN_SPORTS).distinct()
        val defaults = HomeLayouts.defaults(HomeOrderer.chapters(ctx), all).map { d ->
            // A sport nobody follows starts hidden: it has nothing to show until a follow.
            if (d.id is HomeRowId.Sport && (d.id as HomeRowId.Sport).sport !in sports && sports.isNotEmpty()) d.copy(show = app.shasha.core.service.RowShow.HIDDEN) else d
        }
        val follows = all.associateWith { s ->
            SportFollows(
                leagues = comps.filter { FollowCatalog.sportOfId(it.competitionId) == s }.map { it.name },
                teams = teams.count { FollowCatalog.sportOfId(it.teamId) == s },
            )
        }
        return EditHomeState(true, HomeLayouts.merge(layout.rows, defaults), layout, sports.firstOrNull(), follows, teams)
    }

    private fun save(rows: List<HomeRowPref>, layout: HomeLayout) {
        val p = current ?: return
        viewModelScope.launch { db.profiles().setHomeLayout(p.id, layout.copy(rows = rows).encode()) }
    }

    fun move(index: Int, delta: Int) { val s = state.value; save(HomeLayouts.move(s.rows, index, delta), s.layout) }

    fun cycle(index: Int) {
        val s = state.value
        val r = s.rows.getOrNull(index) ?: return
        save(s.rows.toMutableList().also { it[index] = r.copy(show = r.show.next(r.id is HomeRowId.Sport)) }, s.layout)
    }

    fun toggle(change: (HomeLayout) -> HomeLayout) { val s = state.value; save(s.rows, change(s.layout)) }

    /** Back to Home's own order, modes and switches. */
    fun reset() { val p = current ?: return; viewModelScope.launch { db.profiles().setHomeLayout(p.id, null) } }

    /** The next followed team becomes the pinned one (after the last: none). */
    fun nextPinned() {
        val s = state.value
        val p = current ?: return
        val i = s.teams.indexOfFirst { it.pinned }
        val next = s.teams.getOrNull(i + 1)
        viewModelScope.launch { if (next == null) db.teams().unpinAll(p.id) else db.teams().pinOnly(p.id, next.teamId) }
    }

    private companion object {
        /** Sports with a source of games today, offered even without follows. */
        val SHOWN_SPORTS = listOf(SportKind.FOOTBALL, SportKind.BASKETBALL, SportKind.FIGHT)
    }
}
