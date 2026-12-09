package app.shasha.tv.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameChannelRanker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** A profile's remembered channels: per game and per competition (core `ChannelPrefs`). */
data class Picks(val games: Map<String, String>, val leagues: Map<String, String>)

/**
 * The channel a profile settled on for a game: stayed on it for [GameChannelRanker]'s ranking to learn from. The game's
 * pick puts it first for that game; the competition's pick leads its confidence level for the next games
 * (ported from Aurora TV's match channel memory). Kept per profile, game picks pruned to the latest [MAX_GAMES].
 */
@Singleton
class GamePicks @Inject constructor(@ApplicationContext context: Context) {
    private val store: DataStore<Preferences> = PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("game_picks") }

    suspend fun of(profileId: Long?): Picks {
        val all = runCatching { store.data.first().asMap() }.getOrDefault(emptyMap())
        val games = HashMap<String, String>()
        val leagues = HashMap<String, String>()
        val prefix = "${profileId ?: 0}|"
        for ((k, v) in all) {
            if (!k.name.startsWith(prefix)) continue
            val rest = k.name.removePrefix(prefix)
            val channel = (v as? String)?.substringBefore('|') ?: continue
            when {
                rest.startsWith("g|") -> games[rest.removePrefix("g|")] = channel
                rest.startsWith("l|") -> leagues[rest.removePrefix("l|")] = channel
            }
        }
        return Picks(games, leagues)
    }

    suspend fun settle(profileId: Long?, game: Game, channelKey: String, nowMs: Long = System.currentTimeMillis()) {
        val p = "${profileId ?: 0}|"
        runCatching {
            store.edit { prefs ->
                prefs[stringPreferencesKey(p + "g|" + game.id)] = "$channelKey|$nowMs"
                prefs[stringPreferencesKey(p + "l|" + GameChannelRanker.leagueKey(game))] = "$channelKey|$nowMs"
                val games = prefs.asMap().entries.filter { it.key.name.startsWith(p + "g|") }
                if (games.size > MAX_GAMES) {
                    games.sortedBy { (it.value as? String)?.substringAfterLast('|')?.toLongOrNull() ?: 0 }
                        .take(games.size - MAX_GAMES).forEach { prefs.remove(it.key) }
                }
            }
        }
    }

    private companion object { const val MAX_GAMES = 100 }
}
