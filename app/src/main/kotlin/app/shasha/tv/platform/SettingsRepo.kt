package app.shasha.tv.platform

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import app.shasha.core.service.CleanupChoices
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

enum class ClockFormat { AUTO, H12, H24 }

/** App-wide settings (no secrets — those are in [SecretStore]; the UI language is in [LocaleController]). Defaults follow the onboarding designs. */
data class AppSettings(
    val onboardingDone: Boolean = false,
    val tourDone: Boolean = false,
    /** ISO country; null = automatic. */
    val region: String? = null,
    val clock: ClockFormat = ClockFormat.AUTO,
    /** Content languages for channel cleanup and audio/subtitle preference (ISO 639-1). */
    val contentLanguages: Set<String> = emptySet(),
    val genres: Set<String> = emptySet(),
    val hideAdult: Boolean = true,
    val hideLoops: Boolean = true,
    val hideOtherLanguages: Boolean = true,
    val sports: Set<String> = emptySet(),
    val goalAlerts: Boolean = true,
    val matchDayAutoSwitch: Boolean = false,
    /** Match day's "Switch when" ([app.shasha.core.sports.SwitchTrigger] names); null = the board's defaults. */
    val matchDayTriggers: Set<String>? = null,
    val autoPlayNext: Boolean = true,
    val instantSwitching: Boolean = true,
    val matchFrameRate: Boolean = true,
    val casting: Boolean = true,
    val askBeforeCast: Boolean = true,
    val ambientMode: Boolean = false,
    val nightlyDeadCheck: Boolean = true,
    val crashReports: Boolean = false,
    val lastSyncMs: Long? = null,
    /** Show Who's watching on every start (Settings › Profiles). Off = open [lastProfileId] directly. */
    val askWhoIsWatching: Boolean = true,
    val lastProfileId: Long? = null,
    /** Subtitle look (05-03): 0 small, 1 medium, 2 large. */
    val subtitleSize: Int = 1,
    /** 0 outline, 1 box, 2 yellow. */
    val subtitleStyle: Int = 0,
    /** Turn subtitles on by themselves in the profile's language when the audio is another language. */
    val subtitlesAuto: Boolean = true,
) {
    /** Match day's settings for the rules. */
    val matchDay: app.shasha.core.sports.MatchDaySettings
        get() = app.shasha.core.sports.MatchDaySettings(
            autoSwitch = matchDayAutoSwitch,
            triggers = matchDayTriggers?.mapNotNullTo(HashSet()) { n -> app.shasha.core.sports.SwitchTrigger.entries.firstOrNull { it.name == n } }
                ?: app.shasha.core.sports.MatchDaySettings.DEFAULT_TRIGGERS,
        )

    val cleanup: CleanupChoices
        get() = CleanupChoices(hideAdult, hideLoops, hideOtherLanguages, contentLanguages)
}

@Singleton
class SettingsRepo @Inject constructor(@ApplicationContext context: Context) {
    private val store: DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }

    val settings: Flow<AppSettings> = store.data.map(::read)

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(change: (AppSettings) -> AppSettings) {
        store.edit { prefs -> write(prefs, change(read(prefs))) }
    }

    private fun read(p: Preferences) = AppSettings(
        onboardingDone = p[K.onboardingDone] ?: false,
        tourDone = p[K.tourDone] ?: false,
        region = p[K.region],
        clock = p[K.clock]?.let { runCatching { ClockFormat.valueOf(it) }.getOrNull() } ?: ClockFormat.AUTO,
        contentLanguages = p[K.languages] ?: emptySet(),
        genres = p[K.genres] ?: emptySet(),
        hideAdult = p[K.hideAdult] ?: true,
        hideLoops = p[K.hideLoops] ?: true,
        hideOtherLanguages = p[K.hideOther] ?: true,
        sports = p[K.sports] ?: emptySet(),
        goalAlerts = p[K.goalAlerts] ?: true,
        matchDayAutoSwitch = p[K.matchDay] ?: false,
        matchDayTriggers = p[K.matchDayTriggers],
        autoPlayNext = p[K.autoPlay] ?: true,
        instantSwitching = p[K.instant] ?: true,
        matchFrameRate = p[K.frameRate] ?: true,
        casting = p[K.casting] ?: true,
        askBeforeCast = p[K.askCast] ?: true,
        ambientMode = p[K.ambient] ?: false,
        nightlyDeadCheck = p[K.deadCheck] ?: true,
        crashReports = p[K.crash] ?: false,
        lastSyncMs = p[K.lastSync],
        askWhoIsWatching = p[K.askWho] ?: true,
        lastProfileId = p[K.lastProfile],
        subtitleSize = p[K.subSize] ?: 1,
        subtitleStyle = p[K.subStyle] ?: 0,
        subtitlesAuto = p[K.subAuto] ?: true,
    )

    private fun write(p: MutablePreferences, s: AppSettings) {
        p[K.onboardingDone] = s.onboardingDone
        p[K.tourDone] = s.tourDone
        if (s.region != null) p[K.region] = s.region else p.remove(K.region)
        p[K.clock] = s.clock.name
        p[K.languages] = s.contentLanguages
        p[K.genres] = s.genres
        p[K.hideAdult] = s.hideAdult
        p[K.hideLoops] = s.hideLoops
        p[K.hideOther] = s.hideOtherLanguages
        p[K.sports] = s.sports
        p[K.goalAlerts] = s.goalAlerts
        p[K.matchDay] = s.matchDayAutoSwitch
        s.matchDayTriggers?.let { p[K.matchDayTriggers] = it } ?: p.remove(K.matchDayTriggers)
        p[K.autoPlay] = s.autoPlayNext
        p[K.instant] = s.instantSwitching
        p[K.frameRate] = s.matchFrameRate
        p[K.casting] = s.casting
        p[K.askCast] = s.askBeforeCast
        p[K.ambient] = s.ambientMode
        p[K.deadCheck] = s.nightlyDeadCheck
        p[K.crash] = s.crashReports
        if (s.lastSyncMs != null) p[K.lastSync] = s.lastSyncMs else p.remove(K.lastSync)
        p[K.askWho] = s.askWhoIsWatching
        if (s.lastProfileId != null) p[K.lastProfile] = s.lastProfileId else p.remove(K.lastProfile)
        p[K.subSize] = s.subtitleSize
        p[K.subStyle] = s.subtitleStyle
        p[K.subAuto] = s.subtitlesAuto
    }

    private object K {
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val tourDone = booleanPreferencesKey("tour_done")
        val region = stringPreferencesKey("region")
        val clock = stringPreferencesKey("clock")
        val languages = stringSetPreferencesKey("content_languages")
        val genres = stringSetPreferencesKey("genres")
        val hideAdult = booleanPreferencesKey("hide_adult")
        val hideLoops = booleanPreferencesKey("hide_loops")
        val hideOther = booleanPreferencesKey("hide_other_languages")
        val sports = stringSetPreferencesKey("sports")
        val goalAlerts = booleanPreferencesKey("goal_alerts")
        val matchDay = booleanPreferencesKey("match_day_auto_switch")
        val matchDayTriggers = stringSetPreferencesKey("match_day_triggers")
        val autoPlay = booleanPreferencesKey("auto_play_next")
        val instant = booleanPreferencesKey("instant_switching")
        val frameRate = booleanPreferencesKey("match_frame_rate")
        val casting = booleanPreferencesKey("casting")
        val askCast = booleanPreferencesKey("ask_before_cast")
        val ambient = booleanPreferencesKey("ambient_mode")
        val deadCheck = booleanPreferencesKey("nightly_dead_check")
        val crash = booleanPreferencesKey("crash_reports")
        val lastSync = longPreferencesKey("last_sync_ms")
        val askWho = booleanPreferencesKey("ask_who_is_watching")
        val lastProfile = longPreferencesKey("last_profile_id")
        val subSize = intPreferencesKey("subtitle_size")
        val subStyle = intPreferencesKey("subtitle_style")
        val subAuto = booleanPreferencesKey("subtitles_auto")
    }
}
