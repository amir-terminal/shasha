package app.shasha.tv.data

import android.content.Context
import androidx.room.withTransaction
import app.shasha.core.client.SourceTester
import app.shasha.core.model.SourceConfig
import app.shasha.core.model.SourceTestResult
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.data.db.SourceEntity
import app.shasha.tv.platform.AndroidLocalOpener
import app.shasha.tv.platform.SecretKeys
import app.shasha.tv.platform.SecretStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import okhttp3.OkHttpClient
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Adds, tests, lists and removes sources. Rows go to Room, links and logins to [SecretStore]. */
@Singleton
class SourceRepository @Inject constructor(
    private val db: ShashaDatabase,
    private val secrets: SecretStore,
    private val http: OkHttpClient,
    @ApplicationContext context: Context,
    private val indexer: ChannelIndexer,
) {
    val opener = AndroidLocalOpener(context)

    val sources: Flow<List<SourceEntity>> = db.sources().observeAll()

    fun newId(): String = UUID.randomUUID().toString()

    suspend fun test(config: SourceConfig): SourceTestResult = SourceTester(http, opener).test(config)

    /** Saves a new source or replaces one with the same id. */
    suspend fun save(config: SourceConfig, nowMs: Long = System.currentTimeMillis()) {
        val old = db.sources().get(config.id)
        secrets.put(SecretKeys.source(config.id), storeJson.encodeToString(config.toSecrets().copy(headerGuides = secretsOf(config.id)?.headerGuides.orEmpty())))
        db.sources().upsert(
            (old ?: SourceEntity(id = config.id, kind = config.kind.name, name = config.name, position = db.sources().nextPosition(), addedAtMs = nowMs))
                .copy(
                    name = config.name,
                    displayHost = config.displayHost(),
                    userAgent = (config as? SourceConfig.M3u)?.userAgent ?: (config as? SourceConfig.Xtream)?.userAgent,
                    shiftMinutes = (config as? SourceConfig.Xmltv)?.shiftMinutes ?: 0,
                ),
        )
    }

    suspend fun remove(id: String) {
        db.withTransaction {
            db.channels().deleteSource(id)
            db.vod().deleteSource(id)
            db.guide().deleteSourceChannels(id)
            db.guide().deleteSourceProgrammes(id)
            db.addons().delete(id)
            db.catalogs().deleteSource(id)
            db.sources().delete(id)
        }
        db.library().recomputePrimaryNow()
        secrets.remove(SecretKeys.source(id))
        indexer.rebuild()
    }

    suspend fun secretsOf(id: String): SourceSecrets? =
        secrets.get(SecretKeys.source(id))?.let { runCatching { storeJson.decodeFromString<SourceSecrets>(it) }.getOrNull() }

    suspend fun saveHeaderGuides(id: String, urls: List<String>) {
        val current = secretsOf(id) ?: return
        if (current.headerGuides != urls) secrets.put(SecretKeys.source(id), storeJson.encodeToString(current.copy(headerGuides = urls)))
    }

    /** Enabled sources whose secrets can be read. */
    suspend fun configs(): List<SourceConfig> =
        db.sources().all().filter { it.enabled }.mapNotNull { it.toConfig(secretsOf(it.id)) }
}
