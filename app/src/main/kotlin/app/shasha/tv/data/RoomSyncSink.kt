package app.shasha.tv.data

import app.shasha.core.service.QualityParser
import app.shasha.core.service.SearchIndex
import app.shasha.core.service.TitleKeys

import app.shasha.core.model.Channel
import app.shasha.core.model.EpgChannel
import app.shasha.core.model.Programme
import app.shasha.core.model.SourceConfig
import app.shasha.core.model.StremioAddon
import app.shasha.core.model.VodItem
import app.shasha.core.model.VodType
import app.shasha.core.model.XtreamAccount
import app.shasha.core.service.ContentFilters
import app.shasha.core.service.LiveIndex
import app.shasha.core.service.SyncJob
import app.shasha.core.service.SyncSink
import app.shasha.tv.data.db.AddonEntity
import app.shasha.tv.data.db.ChannelEntity
import app.shasha.tv.data.db.GuideChannelEntity
import app.shasha.tv.data.db.ProgrammeEntity
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.data.db.VodEntity
import java.util.concurrent.ConcurrentHashMap

/**
 * Writes a sync into Room. New rows are staged; [commit] with ok swaps them in, otherwise drops them so
 * the previous data stays. Links are sealed before they are written.
 */
class RoomSyncSink(
    private val db: ShashaDatabase,
    configs: List<SourceConfig>,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val onGuideUrls: (sourceId: String, urls: List<String>) -> Unit = { _, _ -> },
) : SyncSink {
    private val sealers = configs.associate { it.id to StreamSealer(it) }
    private val positions = ConcurrentHashMap<String, Int>()

    private fun sealer(sourceId: String) = sealers[sourceId] ?: StreamSealer(null)

    override fun begin(sourceId: String, job: SyncJob) {
        when (job) {
            SyncJob.LIVE -> { db.channels().dropStaged(sourceId); positions[sourceId] = 0 }
            SyncJob.VOD -> db.vod().dropStaged(sourceId)
            SyncJob.GUIDE -> db.guide().dropStaged(sourceId)
            else -> Unit
        }
    }

    override fun account(sourceId: String, account: XtreamAccount) {
        val row = db.sources().getBlocking(sourceId) ?: return
        db.sources().upsertBlocking(
            row.copy(
                accountStatus = account.status,
                accountExpiresMs = account.expiresAtSec?.times(1000),
                maxConnections = account.maxConnections,
                activeConnections = account.activeConnections,
                isTrial = account.isTrial,
                serverTimezone = account.serverTimezone,
            ),
        )
    }

    override fun channels(sourceId: String, batch: List<Channel>) {
        val sealer = sealer(sourceId)
        var pos = positions[sourceId] ?: 0
        db.channels().insertAll(
            batch.map { c ->
                val flags = ContentFilters.flags(c.group, c.name)
                ChannelEntity(
                    sourceId = sourceId,
                    staged = true,
                    key = "$sourceId:" + (c.tvgId?.takeIf { it.isNotBlank() } ?: c.name),
                    position = pos++,
                    name = c.name,
                    groupName = c.group,
                    tvgId = c.tvgId,
                    tvgName = c.tvgName,
                    logo = c.logo,
                    number = c.number,
                    catchupMode = c.catchup?.mode,
                    catchupDays = c.catchup?.days ?: 0,
                    catchupSource = c.catchup?.source?.let(sealer::seal),
                    tvgShiftHours = c.tvgShiftHours,
                    streams = sealer.encode(c.streams),
                    adult = flags.adult,
                    loop = flags.loop,
                    language = flags.language,
                    mergeKey = LiveIndex.mergeKey(c.tvgId, c.name, c.group),
                    displayNumber = 0,
                    searchKey = SearchIndex.key(c.name),
                )
            },
        )
        positions[sourceId] = pos
    }

    override fun vod(sourceId: String, batch: List<VodItem>) {
        val sealer = sealer(sourceId)
        db.vod().insertAll(
            batch.map { v ->
                val flags = ContentFilters.flags(v.group, v.title)
                val year = v.year ?: TitleKeys.yearOf(v.title)
                VodEntity(
                    sourceId = sourceId,
                    staged = true,
                    itemId = v.id,
                    type = v.type.name,
                    title = v.title,
                    year = year,
                    poster = v.poster,
                    backdrop = v.backdrop,
                    genres = v.genres.joinToString("|"),
                    plot = v.plot,
                    rating = v.rating,
                    imdbId = v.imdbId,
                    tmdbId = v.tmdbId,
                    groupName = v.group,
                    streams = sealer.encode(v.streams),
                    adult = flags.adult,
                    language = flags.language,
                    addedAt = v.addedAtMs,
                    quality = maxOf(QualityParser.parse(v.title).rank, v.streams.maxOfOrNull { it.quality.rank } ?: 0),
                    mergeKey = TitleKeys.mergeKey(v.type, v.imdbId, v.tmdbId, v.title, year),
                    searchKey = SearchIndex.key(v.title),
                )
            },
        )
    }

    override fun guideChannels(sourceId: String, guideId: String, batch: List<EpgChannel>) {
        db.guide().insertChannels(
            batch.map { GuideChannelEntity(sourceId = sourceId, guideId = guideId, staged = true, channelId = it.id, names = it.displayNames.joinToString("|"), icon = it.icon) },
        )
    }

    override fun programmes(sourceId: String, guideId: String, batch: List<Programme>) {
        db.guide().insertProgrammes(
            batch.map { p ->
                ProgrammeEntity(
                    sourceId = sourceId, guideId = guideId, staged = true, channelId = p.channelId,
                    startMs = p.startMs, stopMs = p.stopMs, title = p.title, subTitle = p.subTitle,
                    description = p.description, categories = p.categories.joinToString("|"),
                    season = p.episode?.season, episode = p.episode?.episode, icon = p.icon, hasArchive = p.hasArchive,
                    searchKey = SearchIndex.key(p.title),
                )
            },
        )
    }

    override fun addon(sourceId: String, addon: StremioAddon) {
        val m = addon.manifest
        db.addons().upsert(
            AddonEntity(
                sourceId = sourceId, addonId = m.id, name = m.name, version = m.version, description = m.description,
                logo = m.logo, types = m.types.joinToString("|"), catalogCount = m.catalogs.size,
                hasStreams = m.resources.any { it.name == "stream" },
                hasMeta = m.resources.any { it.name == "meta" },
                hasSubtitles = m.resources.any { it.name == "subtitles" },
            ),
        )
        db.sources().getBlocking(sourceId)?.let { db.sources().upsertBlocking(it.copy(addonName = m.name)) }
    }

    override fun guideUrls(sourceId: String, urls: List<String>) = onGuideUrls(sourceId, urls)

    override fun commit(sourceId: String, job: SyncJob, ok: Boolean) {
        val row = db.sources().getBlocking(sourceId)
        if (!ok) {
            when (job) {
                SyncJob.LIVE -> db.channels().dropStaged(sourceId)
                SyncJob.VOD -> db.vod().dropStaged(sourceId)
                SyncJob.GUIDE -> db.guide().dropStaged(sourceId)
                else -> Unit
            }
            row?.let { db.sources().upsertBlocking(it.copy(lastSyncMs = nowMs(), lastOk = false)) }
            return
        }
        val updated = when (job) {
            SyncJob.LIVE -> { db.channels().swap(sourceId); row?.copy(liveCount = db.channels().count(sourceId)) }
            SyncJob.VOD -> {
                db.vod().swap(sourceId)
                db.library().recomputePrimary()
                row?.copy(movieCount = db.vod().count(sourceId, VodType.MOVIE.name), seriesCount = db.vod().count(sourceId, VodType.SERIES.name))
            }
            SyncJob.GUIDE -> { db.guide().swap(sourceId); row?.copy(guideChannelCount = db.guide().channelCount(sourceId)) }
            else -> row
        }
        // SyncCoordinator clears lastOk before a run; a job that failed earlier in the run keeps it false.
        updated?.let { db.sources().upsertBlocking(it.copy(lastSyncMs = nowMs(), lastOk = it.lastOk != false)) }
    }
}
