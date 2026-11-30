package app.shasha.tv.platform

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import androidx.core.content.edit
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * The app language picked in 01-02. Android 13+ uses the per-app language API (also shown in system
 * settings); older versions store the tag and wrap the base context. Both recreate the activity, which
 * mirrors the layout immediately for Arabic.
 */
object LocaleController {
    /** Languages with a tile in 01-02, in design order. Only en and ar are translated so far. */
    val offered: List<String> = listOf("en", "ar", "fr", "es", "de", "tr", "pt", "it")
    val translated: Set<String> = setOf("en", "ar")

    private const val PREFS = "locale"
    private const val KEY = "tag"

    /** The picked tag, or null to follow the system. */
    fun current(context: Context): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val list = context.getSystemService(LocaleManager::class.java).applicationLocales
            return if (list.isEmpty) null else list[0].toLanguageTag()
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
    }

    /** The language the UI is showing now (picked or system), as an ISO 639-1 code. */
    fun effective(context: Context): String =
        (current(context)?.let(Locale::forLanguageTag) ?: context.resources.configuration.locales[0]).language

    fun set(activity: Activity, tag: String) {
        if (current(activity) == tag) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        } else {
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY, tag) }
            activity.recreate()
        }
    }

    /** For attachBaseContext below Android 13. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = base.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return base
        val locale = Locale.forLanguageTag(tag)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
