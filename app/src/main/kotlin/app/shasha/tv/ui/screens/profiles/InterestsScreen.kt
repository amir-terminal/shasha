package app.shasha.tv.ui.screens.profiles

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.service.Interest
import app.shasha.tv.R
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintBar
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.screens.onboarding.ToggleRow
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors

/** One interest tile: label, line and placeholder art. */
private data class InterestTile(val interest: Interest, @StringRes val name: Int, @StringRes val line: Int, @DrawableRes val art: Int)

/** The two kinds of Home ([app.shasha.core.service.HomeLead]): films and series first, or the game first. */
private val Tiles = listOf(
    InterestTile(Interest.MOVIES, R.string.interest_movies, R.string.interest_movies_line, R.drawable.poster_aurora),
    InterestTile(Interest.SPORTS, R.string.interest_sports, R.string.interest_sports_line, R.drawable.poster_stadium),
)

/** Older profiles may still hold News, Series… first: those read as a Movies Home. */
@StringRes fun interestName(i: Interest): Int = Tiles.firstOrNull { it.interest == i }?.name ?: R.string.interest_movies

/**
 * "What do you watch most?" — Films & series or Sport: the one picked leads Home, the other stays further
 * down. The line underneath shows the Home order it gives.
 */
@Composable
fun InterestsScreen(
    profileName: String,
    picks: List<Interest>,
    suggest: Boolean,
    step: String?,
    followsTeams: Boolean,
    onToggle: (Interest) -> Unit,
    onToggleSuggest: () -> Unit,
    onContinue: () -> Unit,
    onSkip: (() -> Unit)?,
    onBack: () -> Unit,
) {
    val first = remember { FocusRequester() }
    // Full-screen step over Edit profile: focus stays inside until Continue, Skip or Back.
    Box(
        Modifier.fillMaxSize().background(ShashaColors.Bg)
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup(),
    ) {
        // Ambient: the first pick's art, blurred and dark (API 31+ blurs; older devices just see it dimmed).
        val lead = Tiles.firstOrNull { it.interest == picks.firstOrNull() } ?: Tiles.first()
        Image(
            painterResource(lead.art), null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(60.dp).alpha(.35f),
        )
        Column(Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, top = 32.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(profileName, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp))
                step?.let { Text("· $it", color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp)) }
            }
            Spacer(Modifier.size(20.dp))
            Text(stringResource(R.string.interests_title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 36.sp))
            Spacer(Modifier.size(6.dp))
            Text(stringResource(R.string.interests_body), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 11.sp))
            Spacer(Modifier.size(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tiles.forEachIndexed { i, t ->
                    val rank = picks.indexOf(t.interest)
                    Tile(t, rank, { onToggle(t.interest) }, if (i == 0) Modifier.focusRequester(first) else Modifier)
                }
            }
            Spacer(Modifier.size(20.dp))
            // The Home order these picks give.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(stringResource(R.string.interests_home_starts), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
                if (picks.isEmpty()) {
                    OrderChip(stringResource(R.string.interests_home_general), false)
                } else {
                    val sport = picks.first() == Interest.SPORTS
                    OrderChip(stringResource(interestName(picks.first())), true)
                    Text("→", color = ShashaColors.TextFaint, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
                    OrderChip(stringResource(if (sport) R.string.interests_then_films else R.string.interests_then_games), false)
                }
            }
            Spacer(Modifier.size(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Box(Modifier.width(430.dp)) {
                    ToggleRow(
                        stringResource(R.string.interests_learn), suggest, { onToggleSuggest() },
                        subtitle = stringResource(R.string.interests_learn_sub), background = ShashaColors.White6,
                    )
                }
                if (Interest.SPORTS in picks && !followsTeams) {
                    Text("★  " + stringResource(R.string.interests_sports_next), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(bottom = 50.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                onSkip?.let { ShashaButton(stringResource(R.string.interests_skip), it, padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), radius = 15.dp) }
                ShashaButton(stringResource(R.string.interests_continue), onContinue, kind = ButtonKind.Primary, padding = PaddingValues(horizontal = 17.dp, vertical = 8.dp), radius = 15.dp)
            }
        }
        HintBar(
            listOf(
                Hint(HintKey.Ok, stringResource(R.string.interests_hint_pick)),
                Hint(HintKey.Back, stringResource(R.string.hint_back)),
            ),
            Modifier.align(Alignment.BottomStart),
        )
    }
    RemoteActions(options = emptyList())
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    BackHandler(onBack = onBack)
}

@Composable
private fun Tile(t: InterestTile, rank: Int, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val picked = rank >= 0
    val name = stringResource(t.name)
    val sat by animateFloatAsState(if (picked) 1f else .5f, label = "tile-sat")
    val shape = RoundedCornerShape(11.dp)
    val picked1 = stringResource(R.string.interests_leads)
    Box(
        modifier.size(280.dp, 170.dp).focusRing(interaction, 11.dp, scale = 1.04f).clip(shape)
            .then(if (picked) Modifier.border(1.5.dp, ShashaColors.Accent, shape) else Modifier.border(0.5.dp, ShashaColors.White10, shape))
            .clickable(interaction, indication = null, role = Role.Checkbox, onClick = onClick)
            .semantics { contentDescription = if (picked) "$name, $picked1" else name; selected = picked },
    ) {
        Image(
            painterResource(t.art), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(sat) }),
            alpha = if (picked) 1f else .75f,
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.2f to ShashaColors.Bg.copy(alpha = .05f), 1f to ShashaColors.Bg.copy(alpha = .92f))))
        if (picked) {
            Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp).background(ShashaColors.Accent, CircleShape), contentAlignment = Alignment.Center) {
                Text("✓", color = ShashaColors.OnAccent, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp))
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 10.dp, bottom = 11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(name, color = ShashaColors.TextPrimary, maxLines = 1, softWrap = false, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp))
            Text(stringResource(t.line), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp, lineHeight = 11.sp))
        }
    }
}

@Composable
private fun OrderChip(text: String, strong: Boolean) {
    Text(
        text, color = if (strong) ShashaColors.TextPrimary else ShashaColors.TextMuted,
        style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp),
        modifier = Modifier.background(if (strong) ShashaColors.CategoryOn else ShashaColors.White6, RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 5.dp),
    )
}
