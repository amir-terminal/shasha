package app.shasha.tv.ui.screens.teams

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintBar
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.screens.onboarding.TvTextField
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors

/**
 * Edit profile › Sports you follow: the 1.6 follow list and summary on their own, over Edit profile. Done (or
 * Back) keeps the picks; they are saved straight away, not with the profile's Save.
 */
@Composable
fun TeamsScreen(profileName: String, picker: FollowPicker, onDone: () -> Unit) {
    val first = remember { FocusRequester() }
    val host = app.shasha.tv.ui.components.LocalRemoteActions.current
    Box(
        Modifier.fillMaxSize().background(ShashaColors.Bg)
            // Keeps focus off Edit profile underneath, but lets the options menu (Hold OK) take it.
            .focusProperties { onExit = { if (host.menu == null) cancelFocusChange() } }
            .focusGroup(),
    ) {
        Column(Modifier.padding(start = 48.dp, end = 48.dp, top = 27.dp).width(580.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(profileName, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp))
            Text(stringResource(R.string.teams_title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp))
            Text(stringResource(R.string.teams_body), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 10.sp))
        }
        ShashaButton(
            stringResource(R.string.teams_done), onDone, Modifier.align(Alignment.TopEnd).padding(end = 48.dp, top = 30.dp),
            kind = ButtonKind.Primary, padding = PaddingValues(horizontal = 18.dp, vertical = 8.dp), radius = 15.dp,
        )
        FollowList(picker, first, Modifier.padding(start = 48.dp, top = 100.dp, bottom = 36.dp).width(600.dp).focusGroup())
        FollowSummary(picker, Modifier.align(Alignment.TopEnd).padding(end = 48.dp, top = 74.dp, bottom = 40.dp).width(240.dp).fillMaxHeight())
        HintBar(
            listOf(
                Hint(HintKey.Ok, stringResource(R.string.teams_hint_pick)),
                Hint(HintKey.Back, stringResource(R.string.hint_back)),
            ),
            Modifier.align(Alignment.BottomStart),
        )
    }
    RemoteActions(options = emptyList())
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(64)
        runCatching { first.requestFocus() }
    }
    BackHandler(onBack = onDone)
}
