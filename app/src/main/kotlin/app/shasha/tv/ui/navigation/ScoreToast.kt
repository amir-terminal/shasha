package app.shasha.tv.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.tv.material3.Text
import app.shasha.core.sports.ScoreAlertKind
import app.shasha.tv.R
import app.shasha.tv.playback.ScoreAlertEngine
import app.shasha.tv.playback.ScoreToast
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class ScoreAlertViewModel @Inject constructor(
    private val engine: ScoreAlertEngine,
    private val migration: app.shasha.tv.data.FollowMigration,
) : ViewModel() {
    val current: StateFlow<ScoreToast?> = engine.current
    /** Followed teams the move to the new sports feed couldn't place; the viewer picks them again. */
    val lostTeams: StateFlow<List<String>> = migration.unmatched
    fun lostTeamsShown() = migration.shown()
    fun shown() = engine.shown()
    fun hidden() = engine.hidden()
    fun dismiss() = engine.dismiss()
    suspend fun switchTo(t: ScoreToast): String? = engine.switchTo(t)
}

private const val SHOW_MS = 15_000L

/**
 * The score toast (05-04), top centre over whatever is on screen: GOAL badge, the score, minute · scorer ·
 * channel; Switch (focused) plays the game's best channel, Dismiss or Back closes it. Full time: the result,
 * Dismiss only (not on the board: the same toast in white). Closes by itself after [SHOW_MS].
 */
@Composable
fun BoxScope.ScoreToastCard(t: ScoreToast, onOpening: () -> Unit, onSwitch: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    var inCard by remember { mutableStateOf(false) }
    val goal = t.alert.kind == ScoreAlertKind.GOAL
    val accent = if (goal) ShashaColors.ScoreToastGoal else ShashaColors.ScoreToastFullTime
    val shape = RoundedCornerShape(10.dp)
    val g = t.game
    val sep = stringResource(R.string.alert_sep)
    val sub = if (goal) {
        listOfNotNull(
            t.alert.minute?.let { stringResource(R.string.alert_minute, it) },
            t.alert.player?.let { if (t.alert.penalty) stringResource(R.string.alert_penalty, it) else it },
            t.channel?.let { stringResource(R.string.alert_on_channel, it.number, it.name) } ?: stringResource(R.string.alert_no_channel),
        ).joinToString(sep)
    } else when {
        t.alert.homeScore > t.alert.awayScore -> stringResource(R.string.alert_win, g.home.name)
        t.alert.awayScore > t.alert.homeScore -> stringResource(R.string.alert_win, g.away.name)
        else -> stringResource(R.string.alert_draw)
    }
    Row(
        Modifier.align(Alignment.TopCenter).padding(top = 24.dp).widthIn(max = 640.dp)
            .shadow(16.dp, shape, ambientColor = ShashaColors.ScoreToastShadow, spotColor = ShashaColors.ScoreToastShadow)
            .background(ShashaColors.ScoreToastBg, shape)
            .border(1.5.dp, accent, shape)
            .padding(start = 12.dp, top = 8.dp, end = 9.dp, bottom = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(if (goal) R.string.alert_goal else R.string.alert_full_time),
            Modifier.background(accent, RoundedCornerShape(3.5.dp)).padding(horizontal = 5.dp, vertical = 3.dp),
            style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = .14.em, color = ShashaColors.ScoreToastBadgeText),
        )
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Text(
                stringResource(R.string.alert_score, g.home.name, t.alert.homeScore, t.alert.awayScore, g.away.name),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = ShashaColors.TextPrimary),
            )
            Text(
                sub, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp, color = ShashaColors.TextOnVideo),
            )
        }
        Row(Modifier.onFocusChanged { inCard = it.hasFocus }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val pad = PaddingValues(horizontal = 9.dp, vertical = 6.dp)
            if (goal && t.channel != null) {
                ShashaButton(stringResource(R.string.alert_switch), onSwitch, Modifier.focusRequester(first), kind = ButtonKind.Primary, padding = pad, fontSize = 8f, radius = 6.dp)
                ShashaButton(stringResource(R.string.alert_dismiss), onDismiss, padding = pad, fontSize = 8f, radius = 6.dp)
            } else {
                ShashaButton(stringResource(R.string.alert_dismiss), onDismiss, Modifier.focusRequester(first), padding = pad, fontSize = 8f, radius = 6.dp)
            }
        }
    }
    BackHandler(onBack = onDismiss)
    LaunchedEffect(t.id) {
        onOpening()
        runCatching { first.requestFocus() }
        // A page still starting asks for its own first focus a little later: take it back (as the reminder card does).
        repeat(10) {
            kotlinx.coroutines.delay(100)
            if (!inCard) runCatching { first.requestFocus() }
        }
        kotlinx.coroutines.delay(SHOW_MS - 1_000)
        onDismiss()
    }
}
