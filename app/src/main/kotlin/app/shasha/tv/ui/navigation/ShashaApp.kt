package app.shasha.tv.ui.navigation

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.navigation.compose.rememberNavController
import app.shasha.tv.R
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.GlassPanel
import app.shasha.tv.ui.components.LocalRemoteActions
import app.shasha.tv.ui.components.OptionsMenu
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteActionHost
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.screens.placeholder.PlaceholderScreen
import app.shasha.tv.ui.screens.placeholder.ProfilesPlaceholder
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
fun ShashaApp(host: RemoteActionHost, onExit: () -> Unit) {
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
                    )
                }
                host.menu?.let { options ->
                    OptionsMenu(options, onDismiss = { host.closeMenu(); restorePage() })
                }
                if (confirmExit) ExitConfirm(onLeave = onExit, onStay = { confirmExit = false; restorePage() })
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
) {
    val goTo: (RailDest) -> Unit = { dest ->
        nav.navigate(dest.route()) {
            // Rail destinations sit one level above Home, so Back from any of them returns to Home.
            popUpTo(HomeRoute) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val profiles = { nav.navigate(ProfilesRoute) }
    val styleGuide = { nav.navigate(StyleGuideRoute) }

    NavHost(
        navController = nav,
        startDestination = WelcomeRoute,
        enterTransition = { fadeIn(androidx.compose.animation.core.tween(Tokens.Motion.PanelMs)) },
        exitTransition = { fadeOut(androidx.compose.animation.core.tween(Tokens.Motion.PanelMs)) },
    ) {
        composable<WelcomeRoute> {
            WelcomeScreen(
                onGetStarted = { nav.navigate(HomeRoute) { popUpTo(WelcomeRoute) { inclusive = true } } },
                onNotReady = onNotReady,
            )
            BackHandler(onBack = onStartScreenBack)
        }
        composable<HomeRoute> {
            PlaceholderScreen(RailDest.Home, goTo, profiles, styleGuide, onNotReady)
            BackHandler(onBack = onStartScreenBack)
        }
        RailDest.entries.filter { it != RailDest.Home }.forEach { dest ->
            when (dest) {
                RailDest.Search -> composable<SearchRoute> { PlaceholderScreen(dest, goTo, profiles, styleGuide, onNotReady) }
                RailDest.Live -> composable<LiveRoute> { PlaceholderScreen(dest, goTo, profiles, styleGuide, onNotReady) }
                RailDest.Sports -> composable<SportsRoute> { PlaceholderScreen(dest, goTo, profiles, styleGuide, onNotReady) }
                RailDest.Guide -> composable<GuideRoute> { PlaceholderScreen(dest, goTo, profiles, styleGuide, onNotReady) }
                RailDest.Movies -> composable<MoviesRoute> { PlaceholderScreen(dest, goTo, profiles, styleGuide, onNotReady) }
                RailDest.Series -> composable<SeriesRoute> { PlaceholderScreen(dest, goTo, profiles, styleGuide, onNotReady) }
                RailDest.Discover -> composable<DiscoverRoute> { PlaceholderScreen(dest, goTo, profiles, styleGuide, onNotReady) }
                RailDest.MyList -> composable<MyListRoute> { PlaceholderScreen(dest, goTo, profiles, styleGuide, onNotReady) }
                RailDest.Sources -> composable<SourcesRoute> { PlaceholderScreen(dest, goTo, profiles, styleGuide, onNotReady) }
                RailDest.Settings -> composable<SettingsRoute> { PlaceholderScreen(dest, goTo, profiles, styleGuide, onNotReady) }
                RailDest.Home -> Unit
            }
        }
        composable<ProfilesRoute> { ProfilesPlaceholder(onBack = { nav.popBackStack() }) }
        composable<StyleGuideRoute> {
            StyleGuideScreen(forceRtl, onForceRtl, reduceMotion, onReduceMotion)
        }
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
