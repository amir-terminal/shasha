package app.shasha.tv.ui.screens.teams

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.TeamChoice
import app.shasha.core.sports.asTeam
import app.shasha.tv.R
import app.shasha.tv.ui.screens.onboarding.ObColors
import app.shasha.tv.ui.screens.onboarding.ObSectionLabel
import app.shasha.tv.ui.screens.onboarding.SelectCard
import app.shasha.tv.ui.screens.vod.Crest
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors

/**
 * The team cards of 01-06: crest, name and league or country, ✓ when followed. Followed teams come first,
 * then the popular ones; while searching, the answers. At most [max] cards (three rows of four).
 */
@Composable
fun TeamGrid(state: TeamPickerState, onToggle: (TeamChoice) -> Unit, max: Int = 12) {
    val searching = state.results != null || state.searching
    ObSectionLabel(stringResource(if (searching) R.string.teams_results else R.string.ob_sports_popular))
    val status = when {
        state.searching -> stringResource(R.string.teams_searching)
        state.problem == TeamProblem.BUSY -> stringResource(R.string.teams_busy)
        state.problem == TeamProblem.FAILED -> stringResource(R.string.teams_failed)
        state.results?.isEmpty() == true -> stringResource(R.string.ob_sports_none)
        state.query.isNotBlank() && state.query.trim().length < 3 -> stringResource(R.string.teams_short)
        !searching && state.popularLoading -> stringResource(R.string.teams_loading)
        !searching && state.shown.isEmpty() -> stringResource(R.string.teams_popular_none)
        else -> null
    }
    status?.let { Text(it, color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp)) }
    if (state.searching) return
    val picked = state.pickedIds
    state.shown.take(max).chunked(4).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            row.forEach { t -> TeamCard(t, t.id in picked, { onToggle(t) }, Modifier.weight(1f)) }
            repeat(4 - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun TeamCard(t: TeamChoice, on: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val team = remember(t) { t.asTeam() }
    SelectCard(
        on, onClick, modifier, radius = 8.dp, role = androidx.compose.ui.semantics.Role.Checkbox,
        selectedBg = ObColors.TeamSelected, ringColor = ShashaColors.Success,
        description = listOfNotNull(t.name, t.detail).joinToString(", "),
    ) {
        Row(Modifier.padding(7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Crest(team, 18.dp)
                if (on) {
                    Box(Modifier.align(Alignment.BottomEnd).size(9.dp).background(ShashaColors.Success, CircleShape), contentAlignment = Alignment.Center) {
                        Image(painterResource(R.drawable.ic_check), null, Modifier.size(6.dp), colorFilter = ColorFilter.tint(ShashaColors.Bg))
                    }
                }
            }
            Column {
                Text(t.name, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.sp))
                t.detail?.let { Text(it, color = ShashaColors.TextMuted, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp)) }
            }
        }
    }
}
