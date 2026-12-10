package app.shasha.tv.ui.navigation

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.navigation
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shasha.tv.ui.screens.onboarding.BuildingStep
import app.shasha.tv.ui.screens.onboarding.DoneStep
import app.shasha.tv.ui.screens.onboarding.InterestsStep
import app.shasha.tv.ui.screens.onboarding.LanguageStep
import app.shasha.tv.ui.screens.onboarding.OnboardingViewModel
import app.shasha.tv.ui.screens.onboarding.PrefsStep
import app.shasha.tv.ui.screens.onboarding.ProfilesStep
import app.shasha.tv.ui.screens.onboarding.SourcesStep
import app.shasha.tv.ui.screens.onboarding.SportsStep
import app.shasha.tv.ui.screens.onboarding.StremioStep
import app.shasha.tv.ui.screens.onboarding.TourOverlay
import app.shasha.tv.ui.screens.sync.LaunchScreen
import app.shasha.tv.ui.screens.sources.SourcesScreen
import app.shasha.tv.ui.screens.live.LiveScreen
import app.shasha.tv.ui.screens.player.PlayerScreen
import app.shasha.tv.ui.screens.multiview.MultiviewScreen
import app.shasha.tv.R
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.GlassPanel
import app.shasha.tv.ui.components.LocalRemoteActions
import app.shasha.tv.ui.components.OptionsMenu
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteActionHost
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.screens.placeholder.PlaceholderScreen
import app.shasha.tv.ui.screens.search.SearchScreen
import app.shasha.tv.ui.screens.mylist.MyListScreen
import app.shasha.tv.ui.screens.vod.BrowseScreen
import app.shasha.tv.ui.screens.vod.DetailsScreen
import app.shasha.tv.ui.screens.vod.DiscoverScreen
import app.shasha.tv.ui.screens.vod.HomeScreen
import app.shasha.tv.ui.screens.vodplayer.TrailerScreen
import app.shasha.tv.ui.screens.vodplayer.VodPlayerScreen
import app.shasha.tv.ui.screens.stremio.StremioLoginScreen
import app.shasha.tv.data.TitleRef
import app.shasha.core.model.VodType
import androidx.navigation.toRoute
import app.shasha.tv.ui.screens.profiles.EditProfileScreen
import app.shasha.tv.ui.screens.profiles.WhoScreen
import app.shasha.tv.ui.components.LocalRailProfile
import app.shasha.tv.ui.components.RailProfile
import app.shasha.tv.ui.components.profileColors
import app.shasha.tv.ui.components.profileInitial
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.platform.LocaleController
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import app.shasha.tv.ui.screens.catchup.CatchupScreen
import app.shasha.tv.ui.screens.guide.GuideScreen
import app.shasha.tv.ui.screens.styleguide.StyleGuideScreen
import app.shasha.tv.ui.screens.welcome.WelcomeScreen
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaTheme
import app.shasha.tv.ui.theme.ShashaType
import app.shasha.tv.ui.theme.Tokens

/**
 * App root: theme, remote-action host, navigation and the app-level overlays (options menu, exit confirm).
 * Back order: overlay → rail → previous page → exit confirm on the start screen.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ShashaApp(
    host: RemoteActionHost,
    onExit: () -> Unit,
    watchNext: app.shasha.tv.platform.WatchNextLink? = null,
    onWatchNextHandled: () -> Unit = {},
) {
    var forceRtl by rememberSaveable { mutableStateOf(false) }
    var reduceMotion by rememberSaveable { mutableStateOf(false) }
    var confirmExit by rememberSaveable { mutableStateOf(false) }
    val nav = rememberNavController()
    val pageFocus = remember { FocusRequester() }
    val context = LocalContext.current
    val notReady = { Toast.makeText(context, R.string.not_ready, Toast.LENGTH_SHORT).show() }

    // Overlays take focus; remember where it was on the page and put it back when they close.
    host.onMenuOpening = { pageFocus.saveFocusedChild() }
    val restorePage = { if (!pageFocus.restoreFocusedChild()) pageFocus.requestFocus() }

    val reminders: ReminderViewModel = hiltViewModel()
    val reminder by reminders.current.collectAsStateWithLifecycle()
    val appScope = rememberCoroutineScope()
    val scoreAlerts: ScoreAlertViewModel = hiltViewModel()
    val scoreToast by scoreAlerts.current.collectAsStateWithLifecycle()
    val lostTeams by scoreAlerts.lostTeams.collectAsStateWithLifecycle()
    val lostText = androidx.compose.ui.res.stringResource(R.string.follows_lost, lostTeams.joinToString(", "))
    LaunchedEffect(lostTeams) {
        if (lostTeams.isNotEmpty()) {
            Toast.makeText(context, lostText, Toast.LENGTH_LONG).show()
            scoreAlerts.lostTeamsShown()
        }
    }
    // Score alerts poll while the app is on screen; leaving it forgets the scores so nothing missed replays.
    androidx.lifecycle.compose.LifecycleStartEffect(Unit) {
        scoreAlerts.shown()
        onStopOrDispose { scoreAlerts.hidden() }
    }
    val backStack by nav.currentBackStackEntryAsState()
    // In the app proper: a profile in use, past Welcome, onboarding, the tour and Who's watching.
    fun inApp(d: androidx.navigation.NavDestination?) = d != null && reminders.hasProfile && !d.hasRoute<WelcomeRoute>() && !d.hasRoute<LaunchRoute>() &&
        !d.hasRoute<TourRoute>() && !d.hasRoute<ProfilesRoute>() && !d.hasRoute<ProfileEditRoute>() &&
        d.parent?.hasRoute<OnboardingGraph>() != true
    // GUIDE key: the TV guide from any page once a profile is in use.
    host.onUnhandled = { action ->
        if (action == app.shasha.tv.platform.RemoteAction.Guide && inApp(nav.currentDestination)) {
            nav.navigate(GuideRoute) { popUpTo(HomeRoute) { saveState = true }; launchSingleTop = true; restoreState = true }
            true
        } else false
    }

    val direction = if (forceRtl) LayoutDirection.Rtl else LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides direction, LocalRemoteActions provides host) {
        ShashaTheme(reduceMotion = reduceMotion) {
            Box(Modifier.fillMaxSize().background(ShashaColors.Bg)) {
                Box(Modifier.fillMaxSize().focusRequester(pageFocus).focusGroup()) {
                    AppNavHost(
                        nav = nav,
                        onNotReady = notReady,
                        onStartScreenBack = { pageFocus.saveFocusedChild(); confirmExit = true },
                        forceRtl = forceRtl, onForceRtl = { forceRtl = it },
                        reduceMotion = reduceMotion, onReduceMotion = { reduceMotion = it },
                        watchNext = watchNext, onWatchNextHandled = onWatchNextHandled,
                    )
                }
                host.menu?.let { options ->
                    OptionsMenu(options, onDismiss = { host.closeMenu(); restorePage() })
                }
                if (confirmExit) ExitConfirm(onLeave = onExit, onStay = { confirmExit = false; restorePage() })
                reminder?.takeIf { host.menu == null && !confirmExit }?.let { r ->
                    ReminderCard(
                        r,
                        onOpening = { pageFocus.saveFocusedChild() },
                        onWatch = {
                            appScope.launch {
                                val key = reminders.watch()
                                if (key != null) nav.navigate(PlayerRoute(key)) { launchSingleTop = true } else restorePage()
                            }
                        },
                        onDismiss = { reminders.dismiss(); restorePage() },
                    )
                }
                scoreToast?.takeIf { host.menu == null && !confirmExit && reminder == null && inApp(backStack?.destination) }?.let { t ->
                    ScoreToastCard(
                        t,
                        onOpening = { pageFocus.saveFocusedChild() },
                        onSwitch = {
                            appScope.launch {
                                val key = scoreAlerts.switchTo(t)
                                if (key != null) nav.navigate(PlayerRoute(key)) { launchSingleTop = true } else restorePage()
                            }
                        },
                        onDismiss = { scoreAlerts.dismiss(); restorePage() },
                    )
                }
            }
        }
    }
}

@Composable
private fun AppNavHost(
    nav: NavHostController,
    onNotReady: () -> Unit,
    onStartScreenBack: () -> Unit,
    forceRtl: Boolean,
    onForceRtl: (Boolean) -> Unit,
    reduceMotion: Boolean,
    onReduceMotion: (Boolean) -> Unit,
    watchNext: app.shasha.tv.platform.WatchNextLink?,
    onWatchNextHandled: () -> Unit,
) {
    val goTo: (RailDest) -> Unit = { dest ->
        // Home is the bottom of the stack: just go back down to it. Navigating to it with saveState/restoreState
        // restored the screen we had just left (profiles that start on Sports, Last channel… never reached Home).
        if (dest == RailDest.Home) {
            if (!nav.popBackStack(HomeRoute, inclusive = false)) nav.navigate(HomeRoute) { popUpTo(nav.graph.id) { inclusive = true } }
        } else nav.navigate(dest.route()) {
            // Rail destinations sit one level above Home, so Back from any of them returns to Home.
            popUpTo(HomeRoute) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    // Single top: a second request (start effect, Launch auto-continue, a key press) never stacks Who's watching twice.
    val profiles = { nav.navigate(ProfilesRoute) { launchSingleTop = true } }
    val openSearch = { goTo(RailDest.Search) }
    val openTeam: (app.shasha.core.sports.Team) -> Unit = { t -> nav.navigate(TeamPageRoute(t.id, t.name, t.short, t.color, t.crestUrl)) { launchSingleTop = true } }
    val styleGuide = { nav.navigate(StyleGuideRoute) }
    val playVod: (TitleRef, Int, Int) -> Unit = { ref, season, episode -> nav.navigate(VodPlayerRoute(ref.encode(), season, episode)) }
    val openDetails: (TitleRef) -> Unit = { ref -> nav.navigate(DetailsRoute(ref.encode())) }
    val startVm: StartViewModel = hiltViewModel()
    val start by startVm.start.collectAsStateWithLifecycle()
    val active by startVm.activeProfile.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    // A Watch Next row opened from the TV home plays once its profile is the one watching (after Who's watching
    // and its PIN, if any); another profile picked drops it.
    LaunchedEffect(watchNext, active?.id) {
        val link = watchNext ?: return@LaunchedEffect
        val id = active?.id ?: return@LaunchedEffect
        kotlinx.coroutines.delay(400)
        if (id == link.profileId) playVod(link.ref, link.season, link.episode)
        onWatchNextHandled()
    }
    val scope = rememberCoroutineScope()

    /** After Who's watching: the profile's language, then its start screen one level above Home. */
    val openProfile: (ProfileEntity) -> Unit = { p ->
        scope.launch {
            val last = if (p.start == app.shasha.tv.data.db.StartScreen.LAST_CHANNEL) startVm.lastChannel(p.id) else null
            val route = startRouteFor(p.start, last)
            if (!nav.popBackStack(HomeRoute, inclusive = false)) {
                nav.navigate(HomeRoute) { popUpTo(nav.graph.id) { inclusive = true } }
            }
            if (route is PlayerRoute) {
                // Back from the player lands on Live TV.
                nav.navigate(LiveRoute) { popUpTo(HomeRoute); launchSingleTop = true }
                nav.navigate(route)
            } else if (route != HomeRoute) {
                nav.navigate(route) { popUpTo(HomeRoute); launchSingleTop = true }
            }
        }
        val tag = p.language
        if (tag != null && activity != null) LocaleController.set(activity, tag)
    }
    // Who's watching, or straight to the last profile when "Ask who's watching" is off.
    val askWho = { scope.launch { startVm.profileWithoutAsking()?.let(openProfile) ?: profiles() } }
    // Clears everything behind Home, then asks who's watching.
    val enterApp = {
        nav.navigate(HomeRoute) { popUpTo(nav.graph.id) { inclusive = true } }
        askWho()
        Unit
    }
    val startRoute = start ?: run {
        Box(Modifier.fillMaxSize().background(ShashaColors.Bg))
        return
    }
    var askedWho by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(startRoute) {
        if (startRoute == HomeRoute && !askedWho) { askedWho = true; askWho() }
    }
    val railProfile = active?.let { RailProfile(it.name, profileInitial(it.name), profileColors(it.colorIndex).first) } ?: LocalRailProfile.current

    CompositionLocalProvider(LocalRailProfile provides railProfile) {
    NavHost(
        navController = nav,
        startDestination = startRoute,
        enterTransition = { fadeIn(androidx.compose.animation.core.tween(Tokens.Motion.PanelMs)) },
        exitTransition = { fadeOut(androidx.compose.animation.core.tween(Tokens.Motion.PanelMs)) },
    ) {
        composable<WelcomeRoute> {
            WelcomeScreen(onGetStarted = { nav.navigate(OnboardingGraph) }, onNotReady = onNotReady)
            BackHandler(onBack = onStartScreenBack)
        }
        onboardingGraph(nav, enterApp)
        composable<LaunchRoute> {
            LaunchScreen(hiltViewModel(), onContinue = { if (nav.currentDestination?.hasRoute<LaunchRoute>() == true) enterApp() })
        }
        composable<TourRoute> {
            TourOverlay(
                home = { HomeScreen(hiltViewModel(), goTo, profiles, onPlay = { _, _, _ -> }, onDetails = {}, onChannel = {}, onSearch = {}) },
                onFinish = { startVm.tourDone(); enterApp() },
            )
        }
        composable<HomeRoute> {
            HomeScreen(
                hiltViewModel(), goTo, profiles,
                onPlay = playVod, onDetails = openDetails,
                onChannel = { key -> nav.navigate(PlayerRoute(key)) { launchSingleTop = true } },
                onSearch = openSearch,
                onEditHome = { nav.navigate(EditHomeRoute) { launchSingleTop = true } },
                onMultiview = { a, b, audio -> nav.navigate(MultiviewRoute(a, b, audio)) { launchSingleTop = true } },
            )
            BackHandler(onBack = onStartScreenBack)
        }
        composable<EditHomeRoute> {
            app.shasha.tv.ui.screens.edithome.EditHomeScreen(hiltViewModel(), onDone = { nav.popBackStack() })
        }
        RailDest.entries.filter { it != RailDest.Home }.forEach { dest ->
            when (dest) {
                RailDest.Search -> composable<SearchRoute> {
                    SearchScreen(
                        hiltViewModel(), goTo, profiles,
                        onChannel = { key -> nav.navigate(PlayerRoute(key)) { launchSingleTop = true } },
                        onDetails = openDetails,
                    )
                }
                RailDest.Live -> composable<LiveRoute> {
                    LiveScreen(
                        hiltViewModel(), goTo, profiles,
                        onOpenPlayer = { key -> nav.navigate(PlayerRoute(key)) { launchSingleTop = true } },
                        onSources = { goTo(RailDest.Sources) },
                        onGuide = { goTo(RailDest.Guide) },
                        onCatchup = { key -> nav.navigate(CatchupRoute(key)) { launchSingleTop = true } },
                        onNotReady = onNotReady,
                    )
                }
                RailDest.Sports -> composable<SportsRoute> {
                    app.shasha.tv.ui.screens.sports.SportsScreen(
                        hiltViewModel(), goTo, profiles,
                        onChannel = { key -> nav.navigate(PlayerRoute(key)) { launchSingleTop = true } },
                        onSearch = openSearch,
                        onEditProfile = { id -> nav.navigate(ProfileEditRoute(id)) },
                        onMatchDay = { nav.navigate(MatchDayRoute) { launchSingleTop = true } },
                        onWeek = { nav.navigate(SportsWeekRoute) { launchSingleTop = true } },
                        onLeague = { id -> nav.navigate(LeaguePageRoute(id)) { launchSingleTop = true } },
                        onTeam = openTeam,
                    )
                }
                RailDest.Guide -> composable<GuideRoute> {
                    GuideScreen(
                        hiltViewModel(), goTo, profiles,
                        onOpenLive = { key -> nav.navigate(PlayerRoute(key)) { launchSingleTop = true } },
                        onOpenReplay = { key, start -> nav.navigate(PlayerRoute(key, start)) { launchSingleTop = true } },
                        onOpenCatchup = { key -> nav.navigate(CatchupRoute(key)) { launchSingleTop = true } },
                        onSources = { goTo(RailDest.Sources) },
                    )
                }
                RailDest.Movies -> composable<MoviesRoute> {
                    BrowseScreen(hiltViewModel(), VodType.MOVIE, goTo, profiles, onPlay = { playVod(it, -1, -1) }, onDetails = openDetails, onSearch = openSearch)
                }
                RailDest.Series -> composable<SeriesRoute> {
                    BrowseScreen(hiltViewModel(), VodType.SERIES, goTo, profiles, onPlay = { playVod(it, -1, -1) }, onDetails = openDetails, onSearch = openSearch)
                }
                RailDest.Discover -> composable<DiscoverRoute> {
                    DiscoverScreen(
                        hiltViewModel(), goTo, profiles,
                        onPlay = { playVod(it, -1, -1) }, onDetails = openDetails,
                        onGetAddons = { nav.navigate(StremioLoginRoute) { launchSingleTop = true } },
                        onSearch = openSearch,
                    )
                }
                RailDest.MyList -> composable<MyListRoute> {
                    MyListScreen(
                        hiltViewModel(), goTo, profiles,
                        onChannel = { key -> nav.navigate(PlayerRoute(key)) { launchSingleTop = true } },
                        onPlay = playVod, onDetails = openDetails,
                        onReplay = { key, start -> nav.navigate(PlayerRoute(key, start)) { launchSingleTop = true } },
                    )
                }
                RailDest.Sources -> composable<SourcesRoute> { SourcesScreen(hiltViewModel(), goTo, profiles, onNotReady, onStremioAccount = { nav.navigate(StremioLoginRoute) { launchSingleTop = true } }) }
                RailDest.Settings -> composable<SettingsRoute> { PlaceholderScreen(dest, goTo, profiles, styleGuide, onNotReady, onStremioAccount = { nav.navigate(StremioLoginRoute) { launchSingleTop = true } }) }
                RailDest.Home -> Unit
            }
        }
        composable<PlayerRoute> {
            // Back returns to the page that opened the player (Live TV, the guide, Catch-up, Home, Search, My list), else Live TV.
            val leave: () -> Unit = {
                val previous = nav.previousBackStackEntry?.destination
                if (previous != null && (previous.hasRoute<LiveRoute>() || previous.hasRoute<GuideRoute>() || previous.hasRoute<CatchupRoute>() || previous.hasRoute<HomeRoute>() || previous.hasRoute<SearchRoute>() || previous.hasRoute<MyListRoute>() || previous.hasRoute<SportsRoute>() || previous.hasRoute<MatchDayRoute>() || previous.hasRoute<SportsWeekRoute>() || previous.hasRoute<LeaguePageRoute>() || previous.hasRoute<TeamPageRoute>())) nav.popBackStack()
                else nav.navigate(LiveRoute) { popUpTo(HomeRoute); launchSingleTop = true }
            }
            PlayerScreen(
                hiltViewModel(), onBack = leave, onGuide = { goTo(RailDest.Guide) }, onNotReady = onNotReady,
                // Multiview replaces the player: Back there plays a tile full screen, then Back leaves as before.
                onMultiview = { key -> nav.navigate(MultiviewRoute(key)) { popUpTo<PlayerRoute> { inclusive = true }; launchSingleTop = true } },
            )
        }
        composable<MultiviewRoute> {
            MultiviewScreen(hiltViewModel()) { key ->
                if (key != null) nav.navigate(PlayerRoute(key)) { popUpTo<MultiviewRoute> { inclusive = true } }
                else nav.popBackStack()
            }
        }
        composable<DetailsRoute> {
            DetailsScreen(
                hiltViewModel(), goTo, profiles,
                onPlay = { ref, season, episode, stream -> nav.navigate(VodPlayerRoute(ref.encode(), season, episode, stream)) },
                onTrailer = { id, title -> nav.navigate(TrailerRoute(id, title)) },
            )
        }
        composable<VodPlayerRoute> {
            VodPlayerScreen(
                hiltViewModel(),
                onBack = { nav.popBackStack() },
                onDetails = { ref ->
                    // Back to the Details page that opened the player, else open it in the player's place.
                    if (nav.previousBackStackEntry?.destination?.hasRoute<DetailsRoute>() == true) nav.popBackStack()
                    else nav.navigate(DetailsRoute(ref.encode())) { popUpTo<VodPlayerRoute> { inclusive = true } }
                },
            )
        }
        composable<TrailerRoute> {
            val r = it.toRoute<TrailerRoute>()
            TrailerScreen(r.youTubeId, r.title, onBack = { nav.popBackStack() })
        }
        composable<StremioLoginRoute> {
            StremioLoginScreen(hiltViewModel(), goTo, profiles, onDone = { nav.popBackStack() })
        }
        composable<CatchupRoute> {
            CatchupScreen(
                hiltViewModel(), goTo, profiles,
                onOpenLive = { key -> nav.navigate(PlayerRoute(key)) { launchSingleTop = true } },
                onOpenReplay = { key, start -> nav.navigate(PlayerRoute(key, start)) { launchSingleTop = true } },
            )
        }
        composable<ProfilesRoute> {
            WhoScreen(
                hiltViewModel(),
                onOpen = openProfile,
                onEdit = { nav.navigate(ProfileEditRoute(it)) },
                onAdd = { nav.navigate(ProfileEditRoute(0)) },
                onSettings = onNotReady,
                onBack = { nav.popBackStack() },
            )
        }
        composable<SportsWeekRoute> {
            app.shasha.tv.ui.screens.sportsweek.SportsWeekScreen(
                hiltViewModel(), goTo, profiles,
                onBack = { nav.popBackStack() },
                onChannel = { key -> nav.navigate(PlayerRoute(key)) { launchSingleTop = true } },
                onEditProfile = { id -> nav.navigate(ProfileEditRoute(id)) },
            )
        }
        composable<LeaguePageRoute> {
            app.shasha.tv.ui.screens.league.LeaguePageScreen(
                hiltViewModel(), goTo, profiles,
                onBack = { nav.popBackStack() },
                onChannel = { key -> nav.navigate(PlayerRoute(key)) { launchSingleTop = true } },
                onTeam = openTeam,
            )
        }
        composable<TeamPageRoute> {
            app.shasha.tv.ui.screens.team.TeamPageScreen(
                hiltViewModel(), goTo, profiles,
                onBack = { nav.popBackStack() },
                onChannel = { key -> nav.navigate(PlayerRoute(key)) { launchSingleTop = true } },
                onEditProfile = { id -> nav.navigate(ProfileEditRoute(id)) },
            )
        }
        composable<MatchDayRoute> {
            app.shasha.tv.ui.screens.matchday.MatchDayScreen(
                hiltViewModel(), goTo, profiles,
                onChannel = { key -> nav.navigate(PlayerRoute(key)) { launchSingleTop = true } },
            )
        }
        composable<ProfileEditRoute> {
            EditProfileScreen(hiltViewModel(), goTo, profiles, onDone = { nav.popBackStack() })
        }
        composable<StyleGuideRoute> {
            StyleGuideScreen(forceRtl, onForceRtl, reduceMotion, onReduceMotion)
        }
    }
    }
}

/** Section 1: nine steps sharing one [OnboardingViewModel] scoped to the graph. Back walks the steps. */
private fun NavGraphBuilder.onboardingGraph(nav: NavHostController, enterApp: () -> Unit) {
    navigation<OnboardingGraph>(startDestination = ObLanguageRoute) {
        val back: () -> Unit = { nav.popBackStack() }
        fun step(next: Any): () -> Unit = { nav.navigate(next) }
        composable<ObLanguageRoute> { LanguageStep(nav.onboardingVm(it), back, step(ObSourcesRoute)) }
        composable<ObSourcesRoute> { SourcesStep(nav.onboardingVm(it), back, step(ObStremioRoute)) }
        composable<ObStremioRoute> { StremioStep(nav.onboardingVm(it), back, step(ObProfilesRoute)) }
        composable<ObProfilesRoute> { ProfilesStep(nav.onboardingVm(it), back, step(ObSportsRoute)) }
        composable<ObSportsRoute> { SportsStep(nav.onboardingVm(it), back, step(ObInterestsRoute)) }
        composable<ObInterestsRoute> { InterestsStep(nav.onboardingVm(it), back, step(ObPrefsRoute)) }
        composable<ObPrefsRoute> { PrefsStep(nav.onboardingVm(it), back, step(ObBuildingRoute)) }
        composable<ObBuildingRoute> { BuildingStep(hiltViewModel(), back, step(ObDoneRoute)) }
        composable<ObDoneRoute> {
            DoneStep(
                hiltViewModel(), onStart = enterApp,
                onTour = { nav.navigate(TourRoute) { popUpTo(nav.graph.id) { inclusive = true } } },
                onBack = back,
            )
        }
    }
}

@Composable
private fun NavHostController.onboardingVm(entry: NavBackStackEntry): OnboardingViewModel {
    val parent = remember(entry) { getBackStackEntry<OnboardingGraph>() }
    return hiltViewModel(parent)
}

/** A reminder set in the TV guide, a minute before the start: Watch or Dismiss (Back). */
@Composable
private fun BoxScope.ReminderCard(r: app.shasha.tv.data.db.ReminderEntity, onOpening: () -> Unit, onWatch: () -> Unit, onDismiss: () -> Unit) {
    val watch = remember { FocusRequester() }
    var inCard by remember { mutableStateOf(false) }
    GlassPanel(
        Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 44.dp).width(240.dp),
        tint = ShashaColors.GlassRailOpen, radius = Tokens.Radius.Dialog, padding = androidx.compose.foundation.layout.PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.tv.material3.Text(stringResource(R.string.reminder_title), color = ShashaColors.Accent, style = ShashaType.Meta)
            androidx.tv.material3.Text(stringResource(R.string.reminder_body, r.title, r.channelName), color = ShashaColors.TextPrimary, style = ShashaType.ItemTitle, maxLines = 2)
            Row(Modifier.onFocusChanged { inCard = it.hasFocus }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShashaButton(stringResource(R.string.reminder_watch), onWatch, Modifier.focusRequester(watch), kind = ButtonKind.Primary)
                ShashaButton(stringResource(R.string.reminder_dismiss), onDismiss)
            }
        }
    }
    BackHandler(onBack = onDismiss)
    LaunchedEffect(r) {
        onOpening()
        runCatching { watch.requestFocus() }
        // A page that is still starting (e.g. after the activity is recreated) asks for its own first
        // focus a little later; take it back so OK lands on the card, not on the page underneath.
        repeat(10) {
            kotlinx.coroutines.delay(100)
            if (!inCard) runCatching { watch.requestFocus() }
        }
        kotlinx.coroutines.delay(29_000)
        onDismiss()
    }
}

@Composable
private fun ExitConfirm(onLeave: () -> Unit, onStay: () -> Unit) {
    val stay = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().background(ShashaColors.Bg.copy(alpha = .8f)), contentAlignment = Alignment.Center) {
        GlassPanel(Modifier.width(260.dp), tint = ShashaColors.GlassRailOpen, radius = Tokens.Radius.Dialog, padding = androidx.compose.foundation.layout.PaddingValues(20.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                androidx.tv.material3.Text(stringResource(R.string.exit_title), color = ShashaColors.TextPrimary, style = ShashaType.ScreenTitle)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShashaButton(stringResource(R.string.exit_cancel), onStay, Modifier.focusRequester(stay), kind = ButtonKind.Primary)
                    ShashaButton(stringResource(R.string.exit_confirm), onLeave)
                }
            }
        }
    }
    BackHandler(onBack = onStay)
    LaunchedEffect(Unit) { stay.requestFocus() }
}
