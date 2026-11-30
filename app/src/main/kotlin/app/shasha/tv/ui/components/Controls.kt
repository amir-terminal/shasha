package app.shasha.tv.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.LocalReduceMotion
import app.shasha.tv.ui.theme.ShashaAnim
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaFocus
import app.shasha.tv.ui.theme.ShashaMotion
import app.shasha.tv.ui.theme.Tokens

/** Tab chip (Style guide "Tab on / Tab off"): 22 px radius pill, selected = white. */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(11.dp)
    var m = modifier.focusRing(interaction, 11.dp)
        .background(if (selected) ShashaColors.ButtonPrimaryBg else ShashaColors.GlassLight, shape)
    if (!selected) m = m.border(0.5.dp, Color(0x29FFFFFF), shape)
    Text(
        text,
        color = if (selected) ShashaColors.ButtonPrimaryFg else ShashaColors.TextPrimary,
        style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.sp),
        modifier = m
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/** Switch, 64×36 px: on = accent, off = switch.off, white 28 px knob. */
@Composable
fun ToggleSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: String, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val reduce = LocalReduceMotion.current
    val knob by animateDpAsState(if (checked) 16.dp else 2.dp, ShashaAnim.slide(ShashaMotion.PanelMs, reduce), label = "knob")
    Box(
        modifier
            .size(32.dp, 18.dp)
            .focusRing(interaction, 9.dp)
            .background(if (checked) ShashaColors.Accent else ShashaColors.SwitchOff, CircleShape)
            .toggleable(checked, interaction, indication = null, role = Role.Switch, onValueChange = onCheckedChange)
            .semantics { contentDescription = label },
    ) {
        Box(Modifier.offset { IntOffset(knob.roundToPx(), 2.dp.roundToPx()) }.size(14.dp).background(Color.White, CircleShape))
    }
}

enum class BadgeStyle { Live, Outline, NewEp, Replay, Source, Stremio }

/** 13 px bold label badge (Style guide › Badges). */
@Composable
fun Badge(text: String, style: BadgeStyle, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(3.dp)
    val (bg, fg) = when (style) {
        BadgeStyle.Live -> ShashaColors.Live to ShashaColors.OnLive
        BadgeStyle.Outline -> Color.Transparent to ShashaColors.TextPrimary
        BadgeStyle.NewEp -> ShashaColors.Stremio to ShashaColors.Bg
        BadgeStyle.Replay -> ShashaColors.Success to ShashaColors.Bg
        BadgeStyle.Source -> Color(0xBF05070A) to ShashaColors.TextPrimary
        BadgeStyle.Stremio -> Color(0xBF05070A) to ShashaColors.Stremio
    }
    var m = modifier.background(bg, shape)
    if (style == BadgeStyle.Outline) m = m.border(0.75.dp, Color(0x99FFFFFF), shape)
    Text(
        text, color = fg,
        style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp),
        modifier = m.padding(horizontal = if (style == BadgeStyle.Outline) 4.dp else 5.dp, vertical = 2.dp),
    )
}

/**
 * Artwork card (landscape or poster). Focus: accent ring + 1.04 scale; optional progress bar at the bottom.
 * Images are local placeholder artwork until Coil arrives with real sources.
 */
@Composable
fun ArtCard(
    @DrawableRes art: Int,
    contentDescription: String,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(Tokens.Radius.Card)
    Box(
        modifier
            .size(width, height)
            .focusRing(interaction, Tokens.Radius.Card, scale = ShashaFocus.CardScale)
            .clip(shape)
            .background(ShashaColors.PanelSolid)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
    ) {
        Image(painterResource(art), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (progress != null) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(ShashaColors.Track)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(ShashaColors.Accent))
            }
        }
    }
}
