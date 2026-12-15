package app.shasha.tv.ui.navigation

import app.shasha.tv.ui.components.RailDest
import kotlinx.serialization.Serializable

/** Type-safe Navigation Compose routes. One route per rail destination so each keeps its own back-stack entry. */
@Serializable data object WelcomeRoute
@Serializable data object ProfilesRoute
/** 02-03 Edit profile; [profileId] 0 = Add profile. */
@Serializable data class ProfileEditRoute(val profileId: Long)
@Serializable data object StyleGuideRoute
@Serializable data object LaunchRoute
@Serializable data object TourRoute
/** 05-01 full-screen player on a channel (merge key); [replayStartMs] > 0 replays that programme from its archive. */
@Serializable data class PlayerRoute(val channelKey: String, val replayStartMs: Long = 0L)
/** Multiview (05-06), opened from the player on [channelKey]. */
@Serializable data class MultiviewRoute(
    val channelKey: String? = null,
    /** 3.3 clash: the other game's channel. With it, Multiview opens just these two side by side. */
    val second: String? = null,
    /** The tile that plays sound first. */
    val audio: Int = 0,
)
/** 04-03 Catch-up, opened on a channel (merge key) or the last focused one. */
@Serializable data class CatchupRoute(val channelKey: String? = null)
/** 03-04 Details of a movie or series ([ref] = encoded TitleRef). */
@Serializable data class DetailsRoute(val ref: String)
/**
 * Movie or episode full screen. [season]/[episode] -1 = the one to resume (or the first);
 * [streamIndex] -1 = best stream; [fromStart] ignores the saved position.
 */
@Serializable data class VodPlayerRoute(val ref: String, val season: Int = -1, val episode: Int = -1, val streamIndex: Int = -1, val fromStart: Boolean = false)
/** A trailer in YouTube's embedded player. */
@Serializable data class TrailerRoute(val youTubeId: String, val title: String)
/** 02-05 Stremio sign-in and Install all. */
@Serializable data object StremioLoginRoute

/** First-run setup (section 1). One graph so all steps share one OnboardingViewModel. */
@Serializable data object OnboardingGraph
@Serializable data object ObLanguageRoute
@Serializable data object ObSourcesRoute
@Serializable data object ObStremioRoute
@Serializable data object ObProfilesRoute
@Serializable data object ObSportsRoute
@Serializable data object ObInterestsRoute
@Serializable data object ObPrefsRoute
@Serializable data object ObBuildingRoute
@Serializable data object ObDoneRoute

@Serializable data object HomeRoute
@Serializable data object SearchRoute
@Serializable data object LiveRoute
@Serializable data object SportsRoute
@Serializable data object MatchDayRoute
@Serializable data object SportsWeekRoute
@Serializable data object EditHomeRoute
/** League page: a competition id as in games ("soccer/esp.1"). */
@Serializable data class LeaguePageRoute(val competitionId: String)
/** Team page: the team as the screen that opened it knew it, so the header shows at once. */
@Serializable data class TeamPageRoute(val teamId: String, val name: String, val short: String, val color: Long, val crest: String? = null)
@Serializable data object GuideRoute
@Serializable data object MoviesRoute
@Serializable data object SeriesRoute
@Serializable data object DiscoverRoute
@Serializable data object MyListRoute
@Serializable data object SourcesRoute
@Serializable data object SettingsRoute

fun RailDest.route(): Any = when (this) {
    RailDest.Home -> HomeRoute
    RailDest.Search -> SearchRoute
    RailDest.Live -> LiveRoute
    RailDest.Sports -> SportsRoute
    RailDest.Guide -> GuideRoute
    RailDest.Movies -> MoviesRoute
    RailDest.Series -> SeriesRoute
    RailDest.Discover -> DiscoverRoute
    RailDest.MyList -> MyListRoute
    RailDest.Sources -> SourcesRoute
    RailDest.Settings -> SettingsRoute
}

/** Milestone that brings each rail destination (CLAUDE.md › Milestones), shown on its placeholder. */
val RailDest.milestone: Int
    get() = when (this) {
        RailDest.Home, RailDest.Discover, RailDest.Movies, RailDest.Series -> 7
        RailDest.Search, RailDest.MyList -> 8
        RailDest.Live -> 5
        RailDest.Sports -> 9
        RailDest.Guide -> 6
        RailDest.Sources -> 3
        RailDest.Settings -> 13
    }

/**
 * Where a profile opens after Who's watching (02-03). "Last channel" plays it full screen over Live TV,
 * or opens Live TV when the profile has not watched anything yet ([lastChannel] null).
 */
fun startRouteFor(start: app.shasha.tv.data.db.StartScreen, lastChannel: String? = null): Any = when (start) {
    app.shasha.tv.data.db.StartScreen.HOME -> HomeRoute
    app.shasha.tv.data.db.StartScreen.LAST_CHANNEL -> lastChannel?.let { PlayerRoute(it) } ?: LiveRoute
    app.shasha.tv.data.db.StartScreen.KIDS_CHANNELS,
    app.shasha.tv.data.db.StartScreen.CHANNEL_GROUP -> LiveRoute
    app.shasha.tv.data.db.StartScreen.SPORTS -> SportsRoute
    app.shasha.tv.data.db.StartScreen.DISCOVER -> DiscoverRoute
    app.shasha.tv.data.db.StartScreen.TV_GUIDE -> GuideRoute
}
