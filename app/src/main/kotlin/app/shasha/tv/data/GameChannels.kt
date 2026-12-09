package app.shasha.tv.data

import app.shasha.core.service.ChannelGenre
import app.shasha.core.service.ChannelGenres
import app.shasha.core.service.DisplayNames
import app.shasha.core.service.NameNormalizer
import app.shasha.core.sports.ChannelForGame
import app.shasha.core.sports.ChannelPrefs
import app.shasha.core.sports.EventImportance
import app.shasha.core.sports.Follows
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameChannelRanker
import app.shasha.core.sports.GuideSlot
import app.shasha.core.sports.Team
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.platform.SettingsRepo
import app.shasha.tv.ui.screens.vod.GameChannel
import app.shasha.tv.ui.screens.vod.GameItem
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Finds the channels that may show each game (Home's game cards and the Sports screen), the way Aurora TV does:
 * - the whole guide is searched for entries naming the teams, on any channel, wherever it is filed;
 * - channels named after a game ("Arsenal vs Chelsea 20:00") are looked up by team name;
 * - channels from sports groups and channels named after a broadcaster of the games' leagues come as guesses;
 * - teams are also looked for by their names in other languages ([TeamNames], from Wikidata).
 * Then [GameChannelRanker] ranks them with the profile's languages and the channels it settled on before.
 */
@Singleton
class GameChannels @Inject constructor(
    private val live: LiveRepository,
    private val db: ShashaDatabase,
    private val indexer: ChannelIndexer,
    private val settings: SettingsRepo,
    private val picks: GamePicks,
    private val teamNames: TeamNames,
) {
    @Volatile private var genreCache: Triple<Long?, Int, Map<ChannelGenre, List<LiveChannel>>>? = null

    /** [shown] with their ranked channels, in the same order. */
    suspend fun items(p: ProfileEntity?, follows: Follows, shown: List<Game>): List<GameItem> {
        if (shown.isEmpty()) return emptyList()
        // Teams' names in other languages for non-English guides: those stored now, the rest fetched for next time.
        val teamList = shown.flatMap { listOf(it.home.name, it.away.name) }.distinct()
        val other = runCatching { teamNames.known(teamList) }.getOrDefault(emptyMap())
        teamNames.learn(teamList.filter { it !in other })
        fun Team.withNames() = other[name]?.takeIf { it.isNotEmpty() }?.let { copy(names = (names + it).distinct()) } ?: this
        val games = shown.map { g -> g.copy(home = g.home.withNames(), away = g.away.withNames()) }
        val genres = runCatching { channelsByGenre(p, indexer.version.value) }.getOrDefault(emptyMap())
        val fromGroups = genres[ChannelGenre.SPORTS].orEmpty().take(80)
        // "AR| THMANYAH ⚽" is not called a sports group: channels named after a broadcaster count wherever they're filed.
        val words = games.flatMap { it.broadcasterHints }.map { it.substringBefore(' ') }.distinct().take(30)
        val byBroadcaster = words.flatMap { w -> runCatching { live.named(w, p) }.getOrDefault(emptyList()) }
            .filterNot { it.name.trimStart().startsWith("#") } // "##### THMANYAH #####" separator rows
        val from = games.minOf { it.kickoffMs } - HOUR
        val to = games.maxOf { it.kickoffMs } + 2 * HOUR
        val teams = shown.flatMap { listOf(it.home, it.away) }.distinctBy { it.id }
        // ESPN's names, searched in guide titles and descriptions; other languages' names in titles only, a few per team.
        val ownKeys = teams.flatMap(GameChannelRanker::names)
        val otherKeys = teams.flatMap { t -> other[t.name].orEmpty().map(NameNormalizer::searchKey).filter { it.length >= 4 }.distinct().take(OTHER_NAMES_PER_TEAM) }
        // The whole guide: any channel whose guide names a team around these games (the ranker checks both teams).
        val fromGuide = runCatching {
            val hits = live.programmesNaming(ownKeys, from, to, titleWords = otherKeys)
            live.byEpgIds(hits.map { it.channelId }.distinct().take(MAX_GUIDE_CHANNELS), p)
        }.getOrDefault(emptyList())
        // Event channels named after a game: look them up by each team's name.
        val eventWords = teams.mapNotNull { t -> NameNormalizer.searchKey(t.name).takeIf { it.length >= 4 } }.distinct().take(60)
        val events = eventWords.flatMap { w -> runCatching { live.named(w, p, limit = 10) }.getOrDefault(emptyList()) }
        val sports = (fromGuide + events + fromGroups + byBroadcaster).distinctBy { it.key }
        val guide = live.programmes(sports.mapNotNull { it.epgId }.distinct(), from - HOUR, to)
        val candidates = sports.map { c ->
            ChannelForGame(c.key, c.name, c.group, guide[c.epgId].orEmpty().map { GuideSlot(it.title, it.startMs, it.stopMs, it.description) }, c.epgId ?: c.tvgId)
        }
        val sourceNames = runCatching { db.sources().all().associate { it.id to it.name } }.getOrDefault(emptyMap())
        val byKey = sports.associateBy { it.key }.mapValues { (_, c) -> DisplayNames.channel(c.name).let { n -> c.copy(name = n.text) to n.tags } }
        val prefs = prefs(p)
        val ranked = GameChannelRanker.rankAll(games, GameChannelRanker.prepare(candidates), prefs)
        return shown.map { g ->
            val channels = ranked[g.id].orEmpty().mapNotNull { r ->
                byKey[r.key]?.let { (c, tags) -> GameChannel(c, r.confidence, tags, sourceNames[c.sourceId]) }
            }
            GameItem(g, channels, EventImportance.followed(g, follows), setOf(g.home.id, g.away.id).intersect(follows.teams))
        }
    }

    /** The profile's languages (its own, the app's, then those kept by the cleanup choices) and its remembered channels. */
    private suspend fun prefs(p: ProfileEntity?): ChannelPrefs {
        val own = (p?.language ?: java.util.Locale.getDefault().toLanguageTag()).substringBefore('-').lowercase()
        val keep = runCatching { settings.current().cleanup.keepLanguages.toList() }.getOrDefault(emptyList())
        val remembered = picks.of(p?.id)
        return ChannelPrefs(listOf(own) + keep, remembered.games, remembered.leagues)
    }

    /** Channels by genre, from groups whose names say so; rebuilt after a sync. */
    private suspend fun channelsByGenre(p: ProfileEntity?, version: Int): Map<ChannelGenre, List<LiveChannel>> {
        genreCache?.takeIf { it.first == p?.id && it.second == version }?.let { return it.third }
        val out = HashMap<ChannelGenre, MutableList<LiveChannel>>()
        live.groups(p).mapNotNull { (it.group as? LiveGroup.Named)?.name }.forEach { name ->
            val g = ChannelGenres.of(name, "") ?: return@forEach
            val list = out.getOrPut(g) { ArrayList() }
            if (list.size < 120) list += live.channels(LiveGroup.Named(name), p, LiveSort.NUMBER).take(120 - list.size)
        }
        return out.also { genreCache = Triple(p?.id, version, it) }
    }

    private companion object {
        const val HOUR = 60 * 60_000L
        /** Guide channels the whole-guide search may add (a busy evening of games names a few dozen). */
        const val MAX_GUIDE_CHANNELS = 200
        const val OTHER_NAMES_PER_TEAM = 6
    }
}
