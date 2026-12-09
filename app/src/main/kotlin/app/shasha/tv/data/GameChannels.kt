package app.shasha.tv.data

import app.shasha.core.service.ChannelGenre
import app.shasha.core.service.ChannelGenres
import app.shasha.core.service.DisplayNames
import app.shasha.core.sports.ChannelForGame
import app.shasha.core.sports.EventImportance
import app.shasha.core.sports.Follows
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameChannelRanker
import app.shasha.core.sports.GuideSlot
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.ui.screens.vod.GameChannel
import app.shasha.tv.ui.screens.vod.GameItem
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Finds the channels that may show each game (Home's game cards and the Sports screen): channels from sports
 * groups, whose guide may name the game, plus every channel named after a broadcaster of the games' leagues.
 */
@Singleton
class GameChannels @Inject constructor(
    private val live: LiveRepository,
    private val db: ShashaDatabase,
    private val indexer: ChannelIndexer,
) {
    @Volatile private var genreCache: Triple<Long?, Int, Map<ChannelGenre, List<LiveChannel>>>? = null

    /** [games] with their ranked channels, in the same order. */
    suspend fun items(p: ProfileEntity?, follows: Follows, games: List<Game>): List<GameItem> {
        if (games.isEmpty()) return emptyList()
        val genres = runCatching { channelsByGenre(p, indexer.version.value) }.getOrDefault(emptyMap())
        // "AR| THMANYAH ⚽" is not called a sports group: channels named after a broadcaster count wherever they're filed.
        val fromGroups = genres[ChannelGenre.SPORTS].orEmpty().take(80)
        val words = games.flatMap { it.broadcasterHints }.map { it.substringBefore(' ') }.distinct().take(30)
        val byBroadcaster = words.flatMap { w -> runCatching { live.named(w, p) }.getOrDefault(emptyList()) }
            .filterNot { it.name.trimStart().startsWith("#") } // "##### THMANYAH #####" separator rows
        val sports = (fromGroups + byBroadcaster).distinctBy { it.key }
        val from = games.minOf { it.kickoffMs } - HOUR
        val to = games.maxOf { it.kickoffMs } + HOUR
        // Guide for every candidate: a broadcaster channel filed outside a sports group may still name the game.
        val guide = live.programmes(sports.mapNotNull { it.epgId }.distinct(), from, to)
        val candidates = sports.map { c ->
            ChannelForGame(c.key, c.name, c.group, guide[c.epgId].orEmpty().map { GuideSlot(it.title, it.startMs, it.stopMs) })
        }
        val sourceNames = runCatching { db.sources().all().associate { it.id to it.name } }.getOrDefault(emptyMap())
        val byKey = sports.associateBy { it.key }.mapValues { (_, c) -> DisplayNames.channel(c.name).let { n -> c.copy(name = n.text) to n.tags } }
        val prepared = GameChannelRanker.prepare(candidates)
        val ranked = GameChannelRanker.rankAll(games, prepared)
        return games.map { g ->
            val channels = ranked[g.id].orEmpty().mapNotNull { r ->
                byKey[r.key]?.let { (c, tags) -> GameChannel(c, r.confidence, tags, sourceNames[c.sourceId]) }
            }
            GameItem(g, channels, EventImportance.followed(g, follows), setOf(g.home.id, g.away.id).intersect(follows.teams))
        }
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
    }
}
