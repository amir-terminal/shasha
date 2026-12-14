package app.shasha.tv.data

import android.util.Log
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.TeamDirectory
import app.shasha.tv.data.db.ShashaDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Moves follows saved with old ids to the ones the sports feed uses now: API-Sports ids ("af:541", "as-hockey:57")
 * to ESPN's, and boxers by Boxerbook number to their slug. Competitions convert through [FollowCatalog.FROM_API_SPORTS] (the dropped leagues are removed); teams are
 * looked up by name. A team the search can't place is removed and its name lands in [unmatched], so the app can
 * ask the viewer to pick it again. A failed search (offline, proxy down) keeps the row for the next start.
 */
@Singleton
class FollowMigration @Inject constructor(
    private val db: ShashaDatabase,
    private val directory: TeamDirectory,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _unmatched = MutableStateFlow<List<String>>(emptyList())

    /** Team names that could not be moved; shown once, then [shown] clears it. */
    val unmatched: StateFlow<List<String>> = _unmatched

    fun shown() { _unmatched.value = emptyList() }

    fun start() {
        scope.launch { runCatching { run() }.onFailure { Log.w(TAG, "follow conversion failed: ${it.javaClass.simpleName}") } }
    }

    private suspend fun run() {
        val teams = db.teams()
        val lost = ArrayList<String>()
        for (p in db.profiles().all()) {
            val comps = teams.competitionsOf(p.id).filter { FollowCatalog.isOldId(it.competitionId) }
            for (c in comps) {
                teams.removeCompetition(p.id, c.competitionId)
                val id = FollowCatalog.FROM_API_SPORTS[c.competitionId] ?: continue
                val name = FollowCatalog.byId(id)?.name ?: c.name
                teams.upsertCompetitions(listOf(c.copy(competitionId = id, name = name)))
            }
            val current = teams.of(p.id)
            val have = current.map { it.teamId }.toMutableSet()
            for (t in current.filter { FollowCatalog.isOldId(it.teamId) }) {
                val boxer = t.teamId.startsWith("boxing/")
                val found = try { directory.search(t.name, oldSport(t.teamId)) } catch (e: Exception) { continue } // retry next start
                    .filter { !boxer || it.id.startsWith("boxing/") } // a boxer stays a boxer (Adesanya also fights in the UFC)
                val hit = TeamDirectory.match(t.name, found)
                teams.removeTeam(p.id, t.teamId)
                if (hit == null) { lost += t.name; continue }
                if (hit.id in have) continue // already followed under the new id
                have += hit.id
                teams.upsertAll(listOf(t.copy(teamId = hit.id, name = hit.name)))
            }
        }
        if (lost.isNotEmpty()) _unmatched.value = lost.distinct()
    }

    private companion object {
        const val TAG = "FollowMigration"

        /** The sport an old id was saved under, so "Barcelona" the hockey team isn't swapped for the football club. */
        fun oldSport(id: String): app.shasha.core.sports.SportKind? = when (id.substringBefore(':')) {
            "af" -> app.shasha.core.sports.SportKind.FOOTBALL
            "as-basketball" -> app.shasha.core.sports.SportKind.BASKETBALL
            "as-hockey" -> app.shasha.core.sports.SportKind.ICE_HOCKEY
            "as-handball" -> app.shasha.core.sports.SportKind.HANDBALL
            "as-volleyball" -> app.shasha.core.sports.SportKind.VOLLEYBALL
            "boxing/pro" -> app.shasha.core.sports.SportKind.FIGHT
            else -> null
        }
    }
}
