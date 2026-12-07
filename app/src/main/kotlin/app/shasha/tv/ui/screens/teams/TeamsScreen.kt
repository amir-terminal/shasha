package app.shasha.tv.ui.screens.teams

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
 * Edit profile › Teams you follow: the 01-06 search and team cards on their own, over Edit profile. Done (or
 * Back) keeps the picks; they are saved straight away, not with the profile's Save.
 */
@Composable
fun TeamsScreen(profileName: String, picker: TeamPicker, onDone: () -> Unit) {
    val state by picker.state.collectAsStateWithLifecycle()
    val search = remember { FocusRequester() }
    Box(
        Modifier.fillMaxSize().background(ShashaColors.Bg)
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup(),
    ) {
        Column(Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, top = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(profileName, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.teams_title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 30.sp))
                    Text(stringResource(R.string.teams_body), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 11.sp))
                }
                ShashaButton(stringResource(R.string.teams_done), onDone, kind = ButtonKind.Primary, padding = PaddingValues(horizontal = 18.dp, vertical = 8.dp), radius = 15.dp)
            }
            // Opens on the search field: typing a name is the usual first step.
            Box(Modifier.width(420.dp).focusRequester(search).focusGroup()) {
                TvTextField(
                    state.query, { q -> picker.setQuery(q.take(30)) }, stringResource(R.string.ob_sports_search_label),
                    placeholder = stringResource(R.string.ob_sports_search), keyboardType = KeyboardType.Text,
                )
            }
            TeamGrid(state, picker::toggle)
        }
        HintBar(
            listOf(
                Hint(HintKey.Ok, stringResource(R.string.teams_hint_pick)),
                Hint(HintKey.Back, stringResource(R.string.hint_back)),
            ),
            Modifier.align(Alignment.BottomStart),
        )
    }
    RemoteActions(options = emptyList())
    LaunchedEffect(Unit) { runCatching { search.requestFocus() } }
    BackHandler(onBack = onDone)
}
