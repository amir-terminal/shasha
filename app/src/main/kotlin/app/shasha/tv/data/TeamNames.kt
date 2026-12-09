package app.shasha.tv.data

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import app.shasha.core.sports.ShashaSports
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Teams' names in other languages (Wikidata through the sports proxy), kept on the TV for good: a guide in Arabic
 * or French names "الهلال" or "FC Barcelone", not ESPN's English name (ported from Aurora TV's TeamAliases).
 * [known] answers at once from what is stored; [learn] asks the proxy in the background for teams not stored yet,
 * so the next ranking uses them. A team the proxy couldn't look up is asked again next time.
 */
@Singleton
class TeamNames @Inject constructor(
    @ApplicationContext context: Context,
    private val sports: ShashaSports?,
) {
    private val store: DataStore<Preferences> = PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("team_names") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val asking = Mutex()

    /** Stored names for [teams] (team name → names); teams not stored yet are left out. */
    suspend fun known(teams: Collection<String>): Map<String, List<String>> {
        val prefs = runCatching { store.data.first() }.getOrNull() ?: return emptyMap()
        return teams.distinct().mapNotNull { t -> prefs[key(t)]?.let { v -> t to v.split(SEP).filter { it.isNotBlank() } } }.toMap()
    }

    /** Asks the proxy for the teams of [teams] not stored yet, in the background; one run at a time. */
    fun learn(teams: Collection<String>) {
        val proxy = sports ?: return
        scope.launch {
            if (!asking.tryLock()) return@launch
            try {
                val prefs = runCatching { store.data.first() }.getOrNull() ?: return@launch
                val missing = teams.distinct().filter { prefs[key(it)] == null }.take(MAX_PER_RUN)
                if (missing.isEmpty()) return@launch
                for (chunk in missing.chunked(ShashaSports.NAMES_PER_CALL)) {
                    val found = runCatching { proxy.otherNames(chunk) }
                        .onFailure { Log.w(TAG, "names not fetched: ${it.javaClass.simpleName}") }
                        .getOrNull() ?: break // offline or the proxy is down: next time
                    store.edit { p -> found.forEach { (team, names) -> p[key(team)] = names.joinToString(SEP) } }
                }
            } finally {
                asking.unlock()
            }
        }
    }

    private fun key(team: String) = stringPreferencesKey(team.trim().lowercase(Locale.ROOT))

    private companion object {
        const val TAG = "TeamNames"
        const val SEP = "\u001F"
        /** A day's teams; the rest come with the next refresh. */
        const val MAX_PER_RUN = 60
    }
}
