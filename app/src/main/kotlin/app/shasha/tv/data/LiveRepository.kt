package app.shasha.tv.data

import androidx.room.withTransaction
import app.shasha.core.service.ChannelHabit
import app.shasha.core.service.ChannelHabits
import app.shasha.core.model.SourceConfig
import app.shasha.core.model.SourceKind
import app.shasha.core.model.StreamCandidate
import app.shasha.core.model.StreamFormat
import app.shasha.core.model.StreamKind
import app.shasha.core.security.SecretTemplate
import app.shasha.core.service.CatchupRules
import app.shasha.core.service.CatchupUrls
import app.shasha.core.service.FallbackPlan
import app.shasha.core.service.GuideGrid
import app.shasha.core.service.KidsPolicy
import app.shasha.core.service.LiveIndex
import app.shasha.core.service.SearchIndex
import app.shasha.core.service.StreamHistory
import app.shasha.core.service.StreamRanker
import app.shasha.tv.data.db.FavouriteEntity
import app.shasha.tv.data.db.LiveChannelRow
import app.shasha.tv.data.db.NowRow
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.data.db.ProgrammeEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.data.db.StreamStatsEntity
import app.shasha.tv.platform.SettingsRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the merged channel list in step with the sources: merge key, primary row, number and order for
 * every committed channel (core [LiveIndex]). Runs after each sync, after a source is removed and once
 * after the 2 → 3 migration.
 */
@Singleton
class ChannelIndexer @Inject constructor(private val db: ShashaDatabase, private val logos: ChannelLogos) {
    private val lock = Mutex()
    private val _version = MutableStateFlow(0)
    /** Bumped after every rebuild so open lists reload. */
    val version: StateFlow<Int> = _version.asStateFlow()

    suspend fun ensure() {
        if (db.live().needsIndex()) rebuild() else logos.refreshIfStale()
    }

    suspend fun rebuild() = lock.withLock {
        withContext(Dispatchers.IO) {
            db.withTransaction {
                val all = db.live().indexRows()
                val rows = all.map { r ->
                    LiveIndex.Row(r.rowId, r.mergeKey.ifEmpty { LiveIndex.mergeKey(r.tvgId, r.name, r.groupName) }, r.number)
                }
                val keys = rows.associate { it.id to it.mergeKey }
                val guide = GuideLinks.of(all, keys, db.live().guideChannels())
                for (e in LiveIndex.index(rows)) {
                    val key = keys.getValue(e.id)
                    db.live().setIndex(e.id, key, e.primary, e.number, e.ordinal, guide.epg[key], guide.archive[key] ?: 0)
                }
            }
        }
        _version.value++
        logos.refreshIfStale()
    }
}

/** Which list Live TV shows. */
sealed interface LiveGroup {
    data object Favourites : LiveGroup
    /** [name] is "" for channels without a group. */
    data class Named(val name: String) : LiveGroup
}

data class LiveGroupInfo(val group: LiveGroup, val count: Int)

enum class LiveSort { NUMBER, NAME, SOURCE }

/** A channel as Live TV and the player show it. */
data class LiveChannel(
    val key: String,
    val number: Int,
    val name: String,
    val group: String?,
    val logo: String?,
    val tvgId: String?,
    val sourceId: String,
    /** Days of replay (0 = no catch-up). */
    val catchupDays: Int,
    /** Matched guide channel id; null = no guide. */
    val epgId: String? = null,
)

/** A guide show found by Search (03-05), on the channel that shows it. */
data class FoundShow(val channel: LiveChannel, val title: String, val startMs: Long, val stopMs: Long) {
    fun onAt(nowMs: Long) = startMs <= nowMs && nowMs < stopMs
}

/** What is on now; [progress] is 0..1. */
data class OnNow(val title: String, val startMs: Long, val stopMs: Long) {
    fun progress(nowMs: Long): Float = ((nowMs - startMs).toFloat() / (stopMs - startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
}

/** A stream to try for a channel, with what the Stream error screen shows about it. */
data class PlayAttempt(val candidate: StreamCandidate, val sourceName: String, val sourceKind: SourceKind)

/**
 * Live TV data for the active profile: groups, channels, what's on, favourites, last channel and the
 * streams to try (ranked, with fallbacks). Cleanup choices and Kids limits apply everywhere.
 */
@Singleton
class LiveRepository @Inject constructor(
    private val db: ShashaDatabase,
    private val settings: SettingsRepo,
    private val sources: SourceRepository,
    val indexer: ChannelIndexer,
    private val logos: ChannelLogos,
    private val stremio: dagger.Lazy<StremioRepository>,
) {
    private data class Filters(val adult: Boolean, val loops: Boolean, val other: Boolean, val keep: List<String>)

    private suspend fun filters(profile: ProfileEntity?): Filters {
        val c = settings.current().cleanup
        val keep = c.keepLanguages.toList()
        return Filters(c.hideAdult || profile?.kids == true, c.hideLoops, c.hideOtherLanguages && keep.isNotEmpty(), keep.ifEmpty { listOf("") })
    }

    /** Kids profiles see only kids groups and their own chosen group (decided for M5). */
    private fun allowed(profile: ProfileEntity?, group: String?): Boolean =
        profile?.kids != true || (group != null && (KidsPolicy.isKidsGroup(group) || group == profile.channelGroup))

    suspend fun groups(profile: ProfileEntity?): List<LiveGroupInfo> {
        indexer.ensure()
        val f = filters(profile)
        val named = db.live().groups(f.adult, f.loops, f.other, f.keep).filter { allowed(profile, it.name.ifEmpty { null }) }
        val favs = profile?.let { channels(LiveGroup.Favourites, it, LiveSort.NUMBER).size } ?: 0
        return listOf(LiveGroupInfo(LiveGroup.Favourites, favs)) + named.map { LiveGroupInfo(LiveGroup.Named(it.name), it.count) }
    }

    suspend fun channels(group: LiveGroup, profile: ProfileEntity?, sort: LiveSort): List<LiveChannel> {
        val f = filters(profile)
        val rows = when (group) {
            LiveGroup.Favourites -> profile?.let { db.live().favourites(it.id, sort.ordinal, f.adult, f.loops, f.other, f.keep) }.orEmpty()
            is LiveGroup.Named ->
                if (!allowed(profile, group.name.ifEmpty { null })) emptyList()
                else if (group.name.isEmpty()) db.live().ungrouped(sort.ordinal, f.adult, f.loops, f.other, f.keep)
                else db.live().inGroup(group.name, sort.ordinal, f.adult, f.loops, f.other, f.keep)
        }
        return rows.filter { allowed(profile, it.groupName) }.map { it.toChannel() }
    }

    suspend fun sourceCount(): Int = db.live().sourceCount()

    suspend fun channel(key: String): LiveChannel? = db.live().byKey(key)?.toChannel()

    /** Quick zap matches for the typed digits, shortest number first. */
    suspend fun byNumber(prefix: String, profile: ProfileEntity?, limit: Int = 3): List<LiveChannel> {
        val p = prefix.trimStart('0')
        if (p.isEmpty()) return emptyList()
        val f = filters(profile)
        return db.live().byNumberPrefix(p, limit * 10, f.adult, f.loops, f.other, f.keep)
            .filter { allowed(profile, it.groupName) }.take(limit).map { it.toChannel() }
    }

    /** Channels whose name or group contains [word], for matching games to a league's broadcasters. */
    suspend fun named(word: String, profile: ProfileEntity?, limit: Int = 40): List<LiveChannel> {
        if (word.length < 3) return emptyList()
        val f = filters(profile)
        return db.live().named(word, limit, f.adult, f.loops, f.other, f.keep).filter { allowed(profile, it.groupName) }.map { it.toChannel() }
    }

    /**
     * Search (03-05): channels whose name words start like the query, best match first; typed digits
     * also find channel numbers (first). Hidden and (for kids) disallowed channels never show.
     */
    suspend fun search(q: SearchIndex.Query, profile: ProfileEntity?, limit: Int = 20): List<LiveChannel> {
        indexer.ensure()
        val f = filters(profile)
        val byNumber = q.text.takeIf { t -> t.isNotEmpty() && t.all(Char::isDigit) }?.let { byNumber(it, profile, limit) }.orEmpty()
        val rows = db.live().search(SearchIndex.likePattern(q), SEARCH_ROWS, f.adult, f.loops, f.other, f.keep)
            .filter { allowed(profile, it.row.groupName) }
        val named = SearchIndex.rank(rows, q) { it.searchKey }.map { it.row.toChannel() }
        return (byNumber + named).distinctBy { it.key }.take(limit)
    }

    /** Search: guide shows on now or in the next 24 h whose title matches, on now first, then by start. */
    suspend fun searchGuide(q: SearchIndex.Query, profile: ProfileEntity?, nowMs: Long, limit: Int = 20): List<FoundShow> {
        val shows = db.live().searchProgrammes(SearchIndex.likePattern(q), nowMs, nowMs + GUIDE_AHEAD_MS, SEARCH_ROWS)
            .filter { SearchIndex.matches(it.searchKey, q) }
        if (shows.isEmpty()) return emptyList()
        val f = filters(profile)
        val channels = HashMap<String, LiveChannel>()
        shows.map { it.channelId }.distinct().chunked(500).forEach { ids ->
            db.live().byEpgIds(ids, f.adult, f.loops, f.other, f.keep).filter { allowed(profile, it.groupName) }
                .forEach { row -> row.epgId?.let { id -> channels.putIfAbsent(id, row.toChannel()) } }
        }
        return shows.mapNotNull { s -> channels[s.channelId]?.let { FoundShow(it, s.title, s.startMs, s.stopMs) } }
            .distinctBy { it.channel.key to it.startMs }
            .sortedWith(compareBy({ if (it.onAt(nowMs)) 0 else 1 }, { it.startMs }))
            .take(limit)
    }

    /** What's on now for each channel matched to the guide. */
    suspend fun onNow(channels: List<LiveChannel>, nowMs: Long): Map<String, OnNow> {
        val byId = channels.mapNotNull { c -> c.epgId?.let { it to c.key } }.groupBy({ it.first }, { it.second })
        val out = HashMap<String, OnNow>()
        byId.keys.chunked(500).forEach { ids ->
            val next = db.live().nextStarts(ids, nowMs).associate { it.channelId to it.startMs }
            val last = db.live().lastStarts(ids, nowMs).associate { it.channelId to it.startMs }
            db.live().nowPlaying(ids, nowMs).groupBy { it.channelId }.forEach { (id, rows) ->
                // Overlapping shows: the same pick as the guide grid (GuideGrid.schedule). The latest start
                // and the next one stand in for the shows around now that aren't on now.
                val spans = rows.map { Triple<Long, Long, NowRow?>(it.startMs, it.stopMs, it) } +
                    listOfNotNull(
                        last[id]?.let { Triple<Long, Long, NowRow?>(it, it + 1, null) },
                        next[id]?.let { Triple<Long, Long, NowRow?>(it, it + GuideGrid.SLOT_MS, null) },
                    )
                val on = GuideGrid.onAt(spans, nowMs) ?: return@forEach
                val r = on.item ?: return@forEach
                byId[id]?.forEach { key -> out[key] = OnNow(r.title, on.startMs, on.stopMs) }
            }
        }
        return out
    }

    /** Now, next and later for one channel, with overlaps resolved as in the guide grid. */
    suspend fun upcoming(channel: LiveChannel, nowMs: Long): List<ProgrammeEntity> {
        val id = channel.epgId ?: return emptyList()
        // From the latest start: a show that began before it is cut there, so it can't be on now.
        val from = db.live().lastStarts(listOf(id), nowMs).firstOrNull()?.startMs
        val list = if (from != null) db.live().startingFrom(id, from, UPCOMING_LOOKAHEAD) else db.live().upcoming(id, nowMs, UPCOMING_LOOKAHEAD)
        return GuideGrid.schedule(list.map { Triple(it.startMs, it.stopMs, it) })
            .filter { it.stopMs > nowMs }
            .mapNotNull { b -> b.item?.let { if (it.stopMs == b.stopMs) it else it.copy(stopMs = b.stopMs) } }
            .take(3)
    }

    /** Channels that keep past shows (04-03), for the profile. */
    suspend fun withArchive(profile: ProfileEntity?): List<LiveChannel> {
        indexer.ensure()
        val f = filters(profile)
        return db.live().withArchive(f.adult, f.loops, f.other, f.keep).filter { allowed(profile, it.groupName) }.map { it.toChannel() }
    }

    /** Programmes of these channels' guides overlapping [fromMs] … [toMs], by guide channel id. */
    /**
     * Every guide entry between [fromMs] and [toMs] whose title or description contains one of [words], or whose
     * title contains one of [titleWords] (search keys), on any guide channel, at most [limit]. One pass over the
     * window instead of one query per team.
     */
    suspend fun programmesNaming(
        words: Collection<String>, fromMs: Long, toMs: Long, titleWords: Collection<String> = emptyList(), limit: Int = 4000,
    ): List<app.shasha.tv.data.db.GameProgrammeRow> {
        fun usable(w: String) = w.length >= 4 && '%' !in w && '_' !in w
        val both = words.filter(::usable).distinct().take(MAX_NAMING_WORDS)
        val titles = titleWords.filter(::usable).distinct().filter { it !in both }.take(MAX_NAMING_WORDS - both.size)
        if (both.isEmpty() && titles.isEmpty()) return emptyList()
        val like = (both.map { "searchKey LIKE ? OR description LIKE ?" } + titles.map { "searchKey LIKE ?" }).joinToString(" OR ")
        val args = ArrayList<Any>()
        args += fromMs; args += toMs
        both.forEach { w -> args += "%$w%"; args += "%$w%" }
        titles.forEach { w -> args += "%$w%" }
        args += limit
        val sql = "SELECT channelId, title, substr(description, 1, 300) AS description, startMs, stopMs FROM programmes " +
            "WHERE staged = 0 AND stopMs > ? AND startMs < ? AND ($like) LIMIT ?"
        return db.live().programmesNaming(androidx.sqlite.db.SimpleSQLiteQuery(sql, args.toTypedArray()))
    }

    /** Channels matched to these guide ids, with the profile's filters (whole-guide game search). */
    suspend fun byEpgIds(epgIds: Collection<String>, profile: ProfileEntity?): List<LiveChannel> {
        val f = filters(profile)
        return epgIds.distinct().chunked(500).flatMap { ids ->
            db.live().byEpgIds(ids, f.adult, f.loops, f.other, f.keep).filter { allowed(profile, it.groupName) }.map { it.toChannel() }
        }
    }

    suspend fun programmes(epgIds: Collection<String>, fromMs: Long, toMs: Long): Map<String, List<ProgrammeEntity>> {
        if (epgIds.isEmpty()) return emptyMap()
        val out = HashMap<String, MutableList<ProgrammeEntity>>()
        epgIds.distinct().chunked(400).forEach { ids ->
            // Several guides can list the same channel: keep the first programme per start time.
            db.live().programmes(ids, fromMs, toMs).forEach { p ->
                val list = out.getOrPut(p.channelId) { ArrayList() }
                if (list.lastOrNull()?.startMs != p.startMs) list += p
            }
        }
        return out
    }

    suspend fun programmeAt(channel: LiveChannel, startMs: Long): ProgrammeEntity? =
        channel.epgId?.let { db.live().programmeAt(it, startMs) }

    /**
     * The ways to replay a programme: every source of the channel with a supported archive that reaches
     * back to [startMs], in source order (core [CatchupUrls]). Links hold logins: never log them.
     */
    suspend fun replayAttempts(key: String, startMs: Long, stopMs: Long, nowMs: Long = System.currentTimeMillis()): List<PlayAttempt> {
        val configs = sources.configs().associateBy { it.id }
        val zones = db.sources().all().associate { it.id to it.serverTimezone }
        val request = CatchupUrls.Request(startMs, stopMs, nowMs)
        return db.live().archiveMembers(key).flatMap { m ->
            val c = configs[m.sourceId] ?: return@flatMap emptyList()
            if (!CatchupRules.canReplay(startMs, nowMs, m.catchupDays, null)) return@flatMap emptyList()
            val template = m.catchupSource?.let { SecretTemplate.open(it, c.secrets) }
            val agent = (c as? SourceConfig.M3u)?.userAgent ?: (c as? SourceConfig.Xtream)?.userAgent
            val mode = if (c is SourceConfig.Xtream) "xtream" else m.catchupMode
            StreamSealer.decode(m.streams, c.id, c.kind, c.secrets)
                .filter { it.kind == StreamKind.DIRECT && it.url != null }
                .mapNotNull { s ->
                    val url = CatchupUrls.build(mode, s.url!!, template, request, zones[c.id]) ?: return@mapNotNull null
                    val headers = if (agent.isNullOrBlank() || s.headers.keys.any { it.equals("User-Agent", true) }) s.headers else s.headers + ("User-Agent" to agent)
                    s.copy(url = url, format = StreamFormat.fromUrl(url), headers = headers, label = s.label)
                }
                .distinctBy { it.url }
                .map { PlayAttempt(it, c.name, c.kind) }
        }
    }

    fun favouriteKeys(profileId: Long?): Flow<List<String>> = profileId?.let { db.live().favouriteKeys(it) } ?: flowOf(emptyList())

    suspend fun setFavourite(profileId: Long, key: String, on: Boolean) =
        if (on) db.live().addFavourite(FavouriteEntity(profileId, key, System.currentTimeMillis(), db.myList().nextFavouritePosition(profileId)))
        else { db.live().removeFavourite(profileId, key); db.myList().removeFromAllLists(profileId, key) }

    suspend fun watched(profileId: Long, key: String) = db.live().tuned(profileId, key, System.currentTimeMillis())

    /** Credits [ms] of real watching to a channel; [countDay] marks today as a day it was watched. */
    suspend fun keptWatching(profileId: Long, key: String, ms: Long, countDay: Boolean) =
        db.live().credit(profileId, key, ms, java.time.LocalDate.now().toEpochDay(), countDay)

    /** Channels the profile keeps coming back to ([ChannelHabits]), most days first; channels that are gone are skipped. */
    suspend fun mostWatched(profileId: Long, limit: Int): List<LiveChannel> {
        val habits = db.live().habits(profileId).map { it.channelKey to ChannelHabit(it.lastDay, it.dayBits, it.watchedMs) }
        val out = ArrayList<LiveChannel>(limit)
        for (key in ChannelHabits.row(habits, java.time.LocalDate.now().toEpochDay())) {
            channel(key)?.let(out::add)
            if (out.size >= limit) break
        }
        return out
    }

    /** The last channels the profile watched, newest first, that still exist. */
    suspend fun recent(profileId: Long, limit: Int = 2): List<LiveChannel> =
        db.live().recent(profileId, limit + 3).mapNotNull { channel(it) }.take(limit)

    /**
     * Every way to play the channel, in the order to try them: each source's streams ranked by core
     * [StreamRanker] (source order, quality, past success, startup time), then the other Xtream format.
     */
    suspend fun attempts(key: String): List<PlayAttempt> {
        val members = db.live().members(key)
        if (members.isEmpty()) return emptyList()
        val configs = sources.configs().associateBy { it.id }
        val order = db.sources().all().sortedWith(compareBy({ it.position }, { it.addedAtMs })).map { it.id }
        val candidates = members.flatMap { m ->
            val c: SourceConfig = configs[m.sourceId] ?: return@flatMap emptyList()
            val agent = (c as? SourceConfig.M3u)?.userAgent ?: (c as? SourceConfig.Xtream)?.userAgent
            StreamSealer.decode(m.streams, c.id, c.kind, c.secrets).flatMap { s ->
                // A Stremio TV channel's links come from its addon, asked now (core StremioChannels).
                if (s.kind == StreamKind.LOOKUP) stremio.get().channelStreams(s)
                // The source's User-Agent applies unless the playlist set one for this stream.
                else if (agent.isNullOrBlank() || s.headers.keys.any { it.equals("User-Agent", true) }) listOf(s)
                else listOf(s.copy(headers = s.headers + ("User-Agent" to agent)))
            }
        }
        val history = history(candidates)
        return FallbackPlan.attempts(StreamRanker(order, history).rank(candidates)).map { s ->
            val c = configs.getValue(s.sourceId)
            PlayAttempt(s, c.name, c.kind)
        }
    }

    /** Past results of [candidates] for [StreamRanker] (movies and episodes use it too). */
    suspend fun history(candidates: List<StreamCandidate>): StreamHistory {
        val stats = db.live().stats(candidates.map { statKey(it) }).associateBy { it.key }
        return object : StreamHistory {
            override fun successScore(historyKey: String): Int = stats[hash(historyKey)]?.let { it.successes - it.failures } ?: 0
            override fun averageStartupMs(historyKey: String): Long? =
                stats[hash(historyKey)]?.takeIf { it.successes > 0 }?.let { it.startupMsTotal / it.successes }
        }
    }

    /** Remembers how a stream did, for ranking next time. Only a hash of its key is stored. */
    suspend fun recordResult(candidate: StreamCandidate, ok: Boolean, startupMs: Long?) {
        val key = statKey(candidate)
        val old = db.live().stat(key) ?: StreamStatsEntity(key, 0, 0, 0, 0)
        db.live().putStat(
            if (ok) old.copy(successes = old.successes + 1, startupMsTotal = old.startupMsTotal + (startupMs ?: 0), updatedAtMs = System.currentTimeMillis())
            else old.copy(failures = old.failures + 1, updatedAtMs = System.currentTimeMillis()),
        )
    }

    /** Xtream accounts that allow 2+ streams at once (instant zapping may preload). */
    suspend fun allowsPreload(sourceId: String): Boolean {
        val s = db.sources().get(sourceId) ?: return false
        return s.kind == SourceKind.XTREAM.name && (s.maxConnections ?: 0) >= 2
    }

    private fun statKey(c: StreamCandidate) = hash(c.historyKey)

    /** A sharper community logo (when one matched) wins over the playlist's. */
    private fun LiveChannelRow.toChannel() = LiveChannel(mergeKey, displayNumber, name, groupName, logos.forName(name) ?: logo, tvgId, sourceId, catchupDays, epgId)

    private companion object {
        /** Rows read for now/next/later: enough to resolve a few overlaps. */
        const val UPCOMING_LOOKAHEAD = 12
        /** Rows the database hands Search before ranking (the longest word already narrows them). */
        const val SEARCH_ROWS = 300
        const val GUIDE_AHEAD_MS = 24 * 3_600_000L
        /** At most two SQL arguments per word: stays under the 999 that older Android SQLite allows. */
        const val MAX_NAMING_WORDS = 400

        fun hash(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

/**
 * What Live TV and the player share while the app runs: the list being zapped through (the group the
 * user came from, in its sort order), the last group per profile and the channel to focus on return.
 */
@Singleton
class LiveSession @Inject constructor() {
    @Volatile var list: List<LiveChannel> = emptyList()
    @Volatile var focusKey: String? = null
    /** The group [list] came from (the player's channel list title). */
    @Volatile var listGroup: LiveGroup? = null
    private val groups = HashMap<Long, LiveGroup>()

    fun group(profileId: Long?): LiveGroup? = profileId?.let { synchronized(groups) { groups[it] } }
    fun setGroup(profileId: Long?, group: LiveGroup) { if (profileId != null) synchronized(groups) { groups[profileId] = group } }
}
