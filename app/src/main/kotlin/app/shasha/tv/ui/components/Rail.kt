package app.shasha.tv.ui.components

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.LocalReduceMotion
import app.shasha.tv.ui.theme.ShashaAnim
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaMotion
import app.shasha.tv.ui.theme.Tokens

/** Rail destinations, in rail order (Rail.dc.html). */
enum class RailDest(@StringRes val label: Int, @DrawableRes val icon: Int, val bottom: Boolean = false) {
    Home(R.string.nav_home, R.drawable.ic_rail_home),
    Search(R.string.nav_search, R.drawable.ic_rail_search),
    Live(R.string.nav_live, R.drawable.ic_rail_live),
    Sports(R.string.nav_sports, R.drawable.ic_rail_sports),
    Guide(R.string.nav_guide, R.drawable.ic_rail_guide),
    Movies(R.string.nav_movies, R.drawable.ic_rail_movies),
    Series(R.string.nav_series, R.drawable.ic_rail_series),
    Discover(R.string.nav_discover, R.drawable.ic_rail_discover),
    MyList(R.string.nav_mylist, R.drawable.ic_rail_mylist),
    Sources(R.string.nav_sources, R.drawable.ic_rail_sources, bottom = true),
    Settings(R.string.nav_settings, R.drawable.ic_rail_settings, bottom = true),
}

data class RailProfile(val name: String, val initial: String, val color: Color)

/**
 * Collapsing menu rail (09-02): 96 px icons only at .55 glass; focus entering it widens it to 320 px
 * over the content (no reflow) with labels at .96. Entering lands on the active item. Back or
 * D-pad towards the content hands focus to [contentFocus].
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Rail(
    active: RailDest,
    profile: RailProfile,
    onSelect: (RailDest) -> Unit,
    onProfile: () -> Unit,
    contentFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    var wide by remember { mutableStateOf(false) }
    val reduce = LocalReduceMotion.current
    val width by animateDpAsState(
        if (wide) Tokens.Space.RailExpanded else Tokens.Space.RailCollapsed,
        ShashaAnim.slide(ShashaMotion.RailExpandMs, reduce), label = "railWidth",
    )
    val bg by animateColorAsState(
        if (wide) ShashaColors.GlassRailOpen else ShashaColors.GlassRailRest,
        ShashaAnim.fade(ShashaMotion.RailExpandMs, reduce), label = "railBg",
    )
    val activeItem = remember { FocusRequester() }
    val towardsContent = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Key.DirectionLeft else Key.DirectionRight

    Column(
        modifier
            .fillMaxHeight()
            .width(width)
            .background(bg)
            .onFocusChanged { wide = it.hasFocus }
            .focusRestorer(activeItem)
            .focusGroup()
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key == towardsContent) {
                    contentFocus.requestFocus(); true
                } else false
            }
            .padding(start = 8.dp, end = 8.dp, top = 23.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Avatar(profile, wide, onProfile)
        Spacer(Modifier.height(9.dp))
        RailDest.entries.filter { !it.bottom }.forEach { dest ->
            RailItem(dest, dest == active, wide, { onSelect(dest) }, if (dest == active) Modifier.focusRequester(activeItem) else Modifier)
        }
        Spacer(Modifier.weight(1f))
        RailDest.entries.filter { it.bottom }.forEach { dest ->
            RailItem(dest, dest == active, wide, { onSelect(dest) }, if (dest == active) Modifier.focusRequester(activeItem) else Modifier)
        }
    }
    // Back while in the rail returns to the page instead of leaving it.
    BackHandler(enabled = wide) { contentFocus.requestFocus() }
}

@Composable
private fun Avatar(profile: RailProfile, wide: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val switchLabel = stringResource(R.string.nav_switch_profile)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "${profile.name}, $switchLabel" }
            .padding(start = 2.dp), // 56 px avatar centred in the 96 px rail
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            Modifier
                .size(28.dp)
                .focusRing(interaction, 14.dp)
                .border(1.dp, Color(0x40FFFFFF), CircleShape)
                .padding(1.dp)
                .background(profile.color, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(profile.initial, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp))
        }
        AnimatedVisibility(wide, enter = fadeIn(), exit = fadeOut()) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(profile.name, color = ShashaColors.TextRail, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
                Text(switchLabel, color = Color(0xFFB6C2CE), maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
            }
        }
    }
}

@Composable
private fun RailItem(dest: RailDest, on: Boolean, wide: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val fg = when {
        on -> ShashaColors.Accent
        wide -> ShashaColors.TextRail
        else -> Color(0xFFB6C2CE)
    }
    val shape = RoundedCornerShape(7.dp)
    Box(modifier.fillMaxWidth().height(29.dp)) {
        if (on) {
            // 4×26 px accent mark on the rail's start edge.
            Box(Modifier.offset(x = (-8).dp, y = 8.dp).size(2.dp, 13.dp).background(ShashaColors.Accent))
        }
        Row(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .focusRing(interaction, 7.dp)
                .background(if (on && wide) ShashaColors.RowSelected else Color.Transparent, shape)
                .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
                .semantics { selected = on }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Image(
                painterResource(dest.icon),
                contentDescription = if (wide) null else stringResource(dest.label),
                colorFilter = ColorFilter.tint(fg),
                modifier = Modifier.size(14.dp),
            )
            if (wide) {
                Text(
                    stringResource(dest.label), color = fg, maxLines = 1,
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, fontSize = 9.5.sp),
                )
            }
        }
    }
}
