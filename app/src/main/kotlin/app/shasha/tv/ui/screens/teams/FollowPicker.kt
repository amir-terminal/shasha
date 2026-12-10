package app.shasha.tv.ui.screens.teams

import app.shasha.core.sports.CompetitionChoice
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.FollowMode
import app.shasha.core.sports.FollowTab
import app.shasha.core.sports.SportKind
import app.shasha.core.sports.TeamChoice
import app.shasha.core.sports.TeamDirectory
import app.shasha.tv.data.db.FollowedCompetitionEntity
import app.shasha.tv.data.db.FollowedTeamEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A followed league or tournament with how much of it the viewer wants. */
data class CompetitionFollow(val choice: CompetitionChoice, val mode: FollowMode, val alerts: Boolean = true)

data class FollowState(
    val tab: FollowTab = FollowTab.FOOTBALL,
    /** In the order followed. */
    val competitions: List<CompetitionFollow> = emptyList(),
    /** Teams whose goal alerts are off (alerts are on by default). */
    val mutedTeams: Set<String> = emptySet(),
    /** League and tournament answers for the search box (teams come from [TeamPicker]). */
    val competitionResults: List<CompetitionChoice>? = null,
) {
    fun follow(id: String) = competitions.firstOrNull { it.choice.id == id }
}

/**
 * Step 1.6 "What gets you excited?" and Edit profile › Sports you follow: leagues and tournaments from
 * [FollowCatalog] with a mode and alerts each, teams through [teams] (provider search and popular).
 * Fighters wait for an MMA source; the MMA tab says so.
 */
class FollowPicker(val teams: TeamPicker, private val regionCode: () -> String?) {
    private val _state = MutableStateFlow(FollowState())
    val state: StateFlow<FollowState> = _state.asStateFlow()

    fun start(competitions: List<FollowedCompetitionEntity>, teamRows: List<FollowedTeamEntity>) {
        _state.value = FollowState(
            competitions = competitions.mapNotNull { r ->
                val c = FollowCatalog.byId(r.competitionId) ?: return@mapNotNull null
                CompetitionFollow(c, runCatching { FollowMode.valueOf(r.mode) }.getOrDefault(c.defaultMode), r.alerts)
            },
            mutedTeams = teamRows.filterNot { it.alerts }.mapTo(HashSet()) { it.teamId },
        )
        // Search and popular cover every sport with teams on the provider; each tab shows its own.
        teams.setSports(setOf(SportKind.FOOTBALL, SportKind.BASKETBALL))
        teams.start(teamRows.map { TeamDirectory.saved(it.teamId, it.name, it.competition) })
    }

    fun setTab(tab: FollowTab) = _state.update { it.copy(tab = tab) }

    fun setQuery(q: String) {
        teams.setQuery(q)
        _state.update { it.copy(competitionResults = if (q.trim().length >= 2) FollowCatalog.search(q) else null) }
    }

    fun toggle(c: CompetitionChoice) = _state.update { s ->
        s.copy(competitions = if (s.follow(c.id) != null) s.competitions.filterNot { it.choice.id == c.id } else s.competitions + CompetitionFollow(c, c.defaultMode))
    }

    /** Hold OK › All games / Big games only / My teams only: follows the league too when it wasn't yet. */
    fun setMode(c: CompetitionChoice, mode: FollowMode) = _state.update { s ->
        val existing = s.follow(c.id)
        s.copy(competitions = if (existing == null) s.competitions + CompetitionFollow(c, mode) else s.competitions.map { if (it.choice.id == c.id) it.copy(mode = mode) else it })
    }

    fun setAlerts(c: CompetitionChoice, on: Boolean) = _state.update { s ->
        s.copy(competitions = s.competitions.map { if (it.choice.id == c.id) it.copy(alerts = on) else it })
    }

    fun toggleTeam(t: TeamChoice) = teams.toggle(t)

    fun setTeamAlerts(t: TeamChoice, on: Boolean) = _state.update { s -> s.copy(mutedTeams = if (on) s.mutedTeams - t.id else s.mutedTeams + t.id) }

    fun leagues(tab: FollowTab): List<CompetitionChoice> = when (tab) {
        FollowTab.FOOTBALL -> FollowCatalog.football(TeamDirectory.region(regionCode()))
        FollowTab.BASKETBALL -> FollowCatalog.BASKETBALL
        FollowTab.EVENTS -> FollowCatalog.EVENTS
        FollowTab.MMA -> FollowCatalog.MMA
        FollowTab.TENNIS -> FollowCatalog.TENNIS
        FollowTab.MOTORSPORT -> FollowCatalog.MOTORSPORT
        FollowTab.GOLF -> FollowCatalog.GOLF
    }

    /** How many follows a tab holds (its badge). */
    fun count(tab: FollowTab): Int {
        val s = _state.value
        return s.competitions.count { it.choice.tab == tab } + teams.state.value.picked.count { FollowCatalog.tabOf(it.sport) == tab }
    }

    val total: Int get() = _state.value.competitions.size + teams.state.value.picked.size

    fun teamRows(profileId: Long): List<FollowedTeamEntity> =
        teams.state.value.picked.map { FollowedTeamEntity(profileId, it.id, it.name, it.detail, alerts = it.id !in _state.value.mutedTeams) }

    fun competitionRows(profileId: Long): List<FollowedCompetitionEntity> {
        val now = System.currentTimeMillis()
        return _state.value.competitions.mapIndexed { i, f -> FollowedCompetitionEntity(profileId, f.choice.id, f.choice.name, f.mode.name, f.alerts, now + i) }
    }

    /** Sport keys for settings (the old 01-06 chips' keys), main sport first. */
    fun sportKeys(): Set<String> =
        FollowCatalog.sports(teams.state.value.picked.map { it.sport }, _state.value.competitions.map { it.choice.id })
            .mapTo(LinkedHashSet()) { it.name.lowercase() }
}
