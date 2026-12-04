package app.shasha.tv.data

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import app.shasha.core.service.CommunityLogos
import app.shasha.core.service.DisplayNames
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.data.work.CommunityLogoWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sharp channel logos from the iptv-org community database (owner-approved, channel logos only), matched to
 * the user's own channels by cleaned name and the provider's region prefix. Only the matches are kept
 * (raw channel name → logo URL, a few hundred KB) in app storage; refreshed weekly and after a sync adds
 * channels.
 */
@Singleton
class ChannelLogos @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: ShashaDatabase,
    private val http: OkHttpClient,
) {
    private val file = File(context.filesDir, "community-logos.json")
    private val stamp = File(context.filesDir, "community-logos.names")
    private val serializer = MapSerializer(String.serializer(), String.serializer())
    @Volatile private var map: Map<String, String>? = null

    /** The community logo for a channel's raw provider name, if one matched. */
    fun forName(name: String): String? = (map ?: load())[name]

    @Synchronized
    private fun load(): Map<String, String> = map ?: runCatching { Json.decodeFromString(serializer, file.readText()) }.getOrDefault(emptyMap()).also { map = it }

    /** Asks for a refresh when there is no index yet, it is a week old, or the channel list changed a lot. */
    suspend fun refreshIfStale() {
        val count = withContext(Dispatchers.IO) { runCatching { db.live().nameCount() }.getOrDefault(0) }
        if (count == 0) return
        val old = runCatching { stamp.readText().toInt() }.getOrNull()
        val age = System.currentTimeMillis() - file.lastModified()
        if (!file.exists() || age > TimeUnit.DAYS.toMillis(7) || old == null || kotlin.math.abs(count - old) > old / 10) enqueue(context)
    }

    /** Downloads both lists (streamed, never held whole) and keeps the logos of the user's channels. */
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        val names = db.live().allNames()
        if (names.isEmpty()) return@withContext true
        val keyed = names.map { n -> Triple(n, CommunityLogos.key(n), DisplayNames.channel(n).region) }
        val wanted = keyed.mapTo(HashSet()) { it.second }
        val candidates = fetch(CommunityLogos.CHANNELS_URL) { CommunityLogos.candidates(it, wanted) } ?: return@withContext false
        val picked = keyed.mapNotNull { (n, k, region) -> candidates[k]?.let { CommunityLogos.pick(it, region) }?.let { n to it.id } }
        val logos = fetch(CommunityLogos.LOGOS_URL) { CommunityLogos.best(it, picked.mapTo(HashSet()) { p -> p.second }) } ?: return@withContext false
        val out = picked.mapNotNull { (n, id) -> logos[id]?.let { n to it.url } }.toMap()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(Json.encodeToString(serializer, out))
        tmp.renameTo(file)
        stamp.writeText(names.size.toString())
        map = out
        Log.i(TAG, "community logos: ${out.size} of ${names.size} channels")
        true
    }

    private fun <T> fetch(url: String, read: (InputStream) -> T): T? = runCatching {
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) null else r.body.byteStream().use(read)
        }
    }.onFailure { Log.w(TAG, "community logos: ${it.javaClass.simpleName}") }.getOrNull()

    companion object {
        private const val TAG = "ChannelLogos"
        private const val WORK = "community-logos"

        fun enqueue(context: Context) {
            val network = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<CommunityLogoWorker>().setConstraints(network).build(),
            )
        }
    }
}
