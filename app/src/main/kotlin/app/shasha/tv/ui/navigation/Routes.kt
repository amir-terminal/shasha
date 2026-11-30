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

/** Where a profile opens after Who's watching (02-03). Screens that arrive later open their placeholder. */
fun startRouteFor(start: app.shasha.tv.data.db.StartScreen): Any = when (start) {
    app.shasha.tv.data.db.StartScreen.HOME -> HomeRoute
    app.shasha.tv.data.db.StartScreen.LAST_CHANNEL,
    app.shasha.tv.data.db.StartScreen.KIDS_CHANNELS,
    app.shasha.tv.data.db.StartScreen.CHANNEL_GROUP -> LiveRoute
    app.shasha.tv.data.db.StartScreen.SPORTS -> SportsRoute
    app.shasha.tv.data.db.StartScreen.DISCOVER -> DiscoverRoute
    app.shasha.tv.data.db.StartScreen.TV_GUIDE -> GuideRoute
}
