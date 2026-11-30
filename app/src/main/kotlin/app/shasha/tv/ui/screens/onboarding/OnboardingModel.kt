package app.shasha.tv.ui.screens.onboarding

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import app.shasha.core.client.StremioAccountAddon
import app.shasha.core.model.SourceConfig
import app.shasha.tv.R
import app.shasha.tv.data.db.StartScreen
import app.shasha.tv.platform.ClockFormat

/** The 9 setup steps (ObSteps 09-04). */
enum class ObStep(@StringRes val label: Int, @DrawableRes val backdrop: Int, val minutesLeft: Int) {
    LANGUAGE(R.string.ob_step_language, R.drawable.backdrop_dunes, 3),
    SOURCES(R.string.ob_step_sources, R.drawable.backdrop_city, 3),
    STREMIO(R.string.ob_step_stremio, R.drawable.backdrop_space, 2),
    PROFILES(R.string.ob_step_profiles, R.drawable.backdrop_ocean, 2),
    SPORTS(R.string.ob_step_sports, R.drawable.backdrop_stadium, 1),
    INTERESTS(R.string.ob_step_interests, R.drawable.backdrop_aurora, 1),
    PREFERENCES(R.string.ob_step_preferences, R.drawable.backdrop_alps, 1),
    BUILDING(R.string.ob_step_building, R.drawable.backdrop_aurora, 0),
    DONE(R.string.ob_step_done, R.drawable.backdrop_dunes, 0);

    val number: Int get() = ordinal + 1
}

enum class SourceChoice { XTREAM, M3U, STREMIO, FILE }

/** Result of Test connection, already worded for the screen. */
sealed interface TestUi {
    data object Running : TestUi
    data class Ok(val text: String) : TestUi
    data class Failed(val text: String) : TestUi
}

data class SourceForm(
    val choice: SourceChoice = SourceChoice.XTREAM,
    /** Id of the source being added; a picked file is copied under this id. */
    val id: String,
    val server: String = "",
    val username: String = "",
    val password: String = "",
    val m3uUrl: String = "",
    val epgUrl: String = "",
    /** file:// copy of the picked playlist. */
    val fileLocation: String? = null,
    val fileName: String? = null,
    val test: TestUi? = null,
)

data class StremioUi(
    val showEmail: Boolean = false,
    val email: String = "",
    val password: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val connectedEmail: String? = null,
    val addons: List<StremioAccountAddon> = emptyList(),
)

data class DraftProfile(
    val key: Int,
    val name: String,
    val colorIndex: Int,
    val kids: Boolean = false,
    val start: StartScreen = StartScreen.HOME,
    val pin: Boolean = false,
    val owner: Boolean = false,
)

/** Everything picked in setup; applied in one go by Finish setup (01-08). */
data class OnboardingDraft(
    val region: String? = null,
    val clock: ClockFormat = ClockFormat.AUTO,
    val form: SourceForm,
    val sources: List<SourceConfig> = emptyList(),
    val stremio: StremioUi = StremioUi(),
    val profiles: List<DraftProfile>,
    val selectedProfile: Int = 0,
    val sports: Set<String> = setOf("football"),
    val teams: Set<String> = emptySet(),
    val teamQuery: String = "",
    val goalAlerts: Boolean = true,
    val matchDay: Boolean = false,
    val genres: Set<String> = emptySet(),
    val languages: Set<String>,
    val hideAdult: Boolean = true,
    val hideLoops: Boolean = true,
    val hideOther: Boolean = true,
    /** 01-08 toggles in design order. */
    val prefs: List<Boolean> = listOf(true, true, true, true, true, false, true, false),
)

/** Profile colours from ObProfiles/ProfileEdit (background, initial). */
val ProfileColors: List<Pair<Color, Color>> = listOf(
    Color(0xFF2F6FD6) to Color.White,
    Color(0xFFC8423A) to Color.White,
    Color(0xFFC99A1C) to Color(0xFF1A1405),
    Color(0xFF3FA34D) to Color.White,
    Color(0xFF6E56CF) to Color.White,
    Color(0xFF2A8F9C) to Color.White,
)

const val MAX_PROFILES = 8

/** Start screens offered in 01-05 (02-03 adds Channel group and TV Guide). */
val SetupStartScreens = listOf(StartScreen.HOME, StartScreen.LAST_CHANNEL, StartScreen.SPORTS, StartScreen.KIDS_CHANNELS, StartScreen.DISCOVER)

@StringRes
fun StartScreen.label(): Int = when (this) {
    StartScreen.HOME -> R.string.start_home
    StartScreen.LAST_CHANNEL -> R.string.start_last_channel
    StartScreen.SPORTS -> R.string.start_sports
    StartScreen.KIDS_CHANNELS -> R.string.start_kids
    StartScreen.DISCOVER -> R.string.start_discover
    StartScreen.CHANNEL_GROUP -> R.string.start_group
    StartScreen.TV_GUIDE -> R.string.start_guide
}

data class SportChoice(val key: String, @StringRes val label: Int)

val SetupSports = listOf(
    SportChoice("football", R.string.sport_football),
    SportChoice("basketball", R.string.sport_basketball),
    SportChoice("tennis", R.string.sport_tennis),
    SportChoice("motorsport", R.string.sport_motorsport),
    SportChoice("combat", R.string.sport_combat),
    SportChoice("cycling", R.string.sport_cycling),
)

/**
 * Placeholder teams from the 01-06 design until a sports provider is chosen (milestone 9, SportsFeed).
 * Bracketed names are design placeholders, not real clubs.
 */
data class PlaceholderTeam(val id: String, val name: String, val competition: String, val color: Color)

val PlaceholderTeams = listOf(
    PlaceholderTeam("riverside", "Riverside FC", "[League]", Color(0xFF2F6FD6)),
    PlaceholderTeam("northgate", "Northgate Utd", "[League]", Color(0xFFC8423A)),
    PlaceholderTeam("lakeside", "Lakeside", "[Cup]", Color(0xFFFFB547)),
    PlaceholderTeam("oldtown", "Old Town", "[League]", Color(0xFFC3A8FF)),
    PlaceholderTeam("eastport", "Eastport", "[League]", Color(0xFF3FA34D)),
    PlaceholderTeam("valley", "Valley Rovers", "[League]", Color(0xFFC99A1C)),
    PlaceholderTeam("westfield", "Westfield", "[League]", Color(0xFF6FD6E0)),
    PlaceholderTeam("southbank", "Southbank", "[League]", Color(0xFFFF8A80)),
    PlaceholderTeam("national", "National team", "Internationals", Color(0xFF7FD49B)),
    PlaceholderTeam("capital", "Capital Kings", "Basketball", Color(0xFFB6C2CE)),
    PlaceholderTeam("harbor", "Harbor City", "Basketball", Color(0xFFFFD27A)),
    PlaceholderTeam("league-all", "[League] · all", "Whole competition", Color(0xFF4CC2FF)),
)

data class GenreChoice(val key: String, @StringRes val label: Int, @DrawableRes val art: Int)

val SetupGenres = listOf(
    GenreChoice("action", R.string.genre_action, R.drawable.backdrop_canyon),
    GenreChoice("drama", R.string.genre_drama, R.drawable.backdrop_rain),
    GenreChoice("scifi", R.string.genre_scifi, R.drawable.backdrop_space),
    GenreChoice("comedy", R.string.genre_comedy, R.drawable.backdrop_dunes),
    GenreChoice("documentary", R.string.genre_documentary, R.drawable.backdrop_forest),
    GenreChoice("thriller", R.string.genre_thriller, R.drawable.backdrop_city),
    GenreChoice("family", R.string.genre_family, R.drawable.backdrop_ocean),
    GenreChoice("anime", R.string.genre_anime, R.drawable.backdrop_neon),
)

/** Channel languages offered in 01-07 (ISO 639-1), design order. */
val SetupChannelLanguages = listOf("ar", "fr", "en", "es", "tr", "de")
