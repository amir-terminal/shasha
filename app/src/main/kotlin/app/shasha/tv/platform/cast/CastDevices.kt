package app.shasha.tv.platform.cast

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Paired phones. Only the SHA-256 of each device token is kept (docs/CASTING.md: hashed at rest), so the file
 * holds nothing a phone could reuse. Listing and revoking arrive with the Cast hub (08-01).
 */
@Singleton
class CastDevices @Inject constructor(@ApplicationContext context: Context) {

    @Serializable
    data class Device(val tokenHash: String, val name: String, val pairedAtMs: Long)

    private val prefs = context.getSharedPreferences("cast_devices", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(Device.serializer())

    @Synchronized
    fun all(): List<Device> = prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()

    fun hashes(): List<String> = all().map { it.tokenHash }

    @Synchronized
    fun add(tokenHash: String, name: String) {
        val list = (all() + Device(tokenHash, name.take(40), System.currentTimeMillis())).takeLast(MAX_DEVICES)
        prefs.edit { putString(KEY, json.encodeToString(serializer, list)) }
    }

    private companion object {
        const val KEY = "devices"
        const val MAX_DEVICES = 20
    }
}
