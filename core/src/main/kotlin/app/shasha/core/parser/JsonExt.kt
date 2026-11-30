package app.shasha.core.parser

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * Tolerant JSON readers. Xtream panels and addons are inconsistent: numbers arrive as strings,
 * booleans as "0"/"1", empty values as "", null, [] or {}.
 */

internal fun JsonObject.str(key: String): String? = this[key].asString()

internal fun JsonElement?.asString(): String? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    val s = p.content.trim()
    return if (s.isEmpty() || s.equals("null", ignoreCase = true)) null else s
}

internal fun JsonObject.long(key: String): Long? = this[key].asString()?.let { s ->
    s.toLongOrNull() ?: s.toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }?.toLong()
}

internal fun JsonObject.int(key: String): Int? = long(key)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()

internal fun JsonObject.bool(key: String): Boolean? = when (this[key].asString()?.lowercase()) {
    null -> null
    "1", "true", "yes" -> true
    "0", "false", "no" -> false
    else -> null
}

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

internal fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

/** Strings from a JSON array, or a single string split by commas. */
internal fun JsonObject.strings(key: String): List<String> = when (val v = this[key]) {
    is JsonArray -> v.mapNotNull { it.asString() }
    is JsonPrimitive -> v.asString()?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
    else -> emptyList()
}

internal fun JsonArray.objects(): List<JsonObject> = mapNotNull { it as? JsonObject }
