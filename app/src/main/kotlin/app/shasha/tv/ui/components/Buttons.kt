package app.shasha.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.tv.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors

/**
 * Ghost = text only until focused ("Skip for now" in onboarding footers).
 * Dark / GhostOnLight sit on white cards (tour tips): dark filled, and grey text that darkens on focus.
 */
enum class ButtonKind { Primary, Secondary, Danger, Ghost, Dark, GhostOnLight, Warning }

/**
 * Remote-friendly button (Style guide 09-01): primary = white with dark text, secondary = translucent.
 * Focus = accent ring + 5 px gap; secondary also brightens.
 */
@Composable
fun ShashaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Secondary,
    padding: PaddingValues = PaddingValues(horizontal = 15.dp, vertical = 10.dp),
    fontSize: Float = 10f,
    radius: Dp = 8.dp,
    enabled: Boolean = true,
    leading: (@Composable RowScope.(Color) -> Unit)? = null,
    trailing: (@Composable RowScope.(Color) -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(radius)
    val (bg, fg) = when (kind) {
        ButtonKind.Primary -> ShashaColors.ButtonPrimaryBg to ShashaColors.ButtonPrimaryFg
        ButtonKind.Secondary ->
            (if (focused) ShashaColors.ButtonSecondaryFocusedBg else ShashaColors.ButtonSecondaryBg) to ShashaColors.TextPrimary
        ButtonKind.Danger -> ShashaColors.DangerBg to ShashaColors.DangerFg
        ButtonKind.Ghost ->
            (if (focused) ShashaColors.ButtonSecondaryFocusedBg else Color.Transparent) to
                (if (focused) ShashaColors.TextPrimary else ShashaColors.TextSecondary)
        ButtonKind.Dark -> ShashaColors.Bg to ShashaColors.TextPrimary
        // Amber pill ("Health · N dead" on Sources).
        ButtonKind.Warning -> ShashaColors.WarningSoft to ShashaColors.Warning
        ButtonKind.GhostOnLight -> (if (focused) ShashaColors.OnLightFocusBg else Color.Transparent) to ShashaColors.OnLightBody
    }
    var m = modifier
        // Style guide: primary also zooms 4 % on focus; secondary brightens instead.
        .focusRing(interaction, cornerRadius = radius, scale = if (kind == ButtonKind.Primary) 1.04f else 1f)
        .background(bg, shape)
    if (kind == ButtonKind.Secondary) {
        m = m.border(
            1.dp / 2,
            if (focused) ShashaColors.ButtonSecondaryFocusedBorder else ShashaColors.ButtonSecondaryBorder,
            shape,
        )
    }
    Row(
        modifier = m
            .graphicsLayer { alpha = if (enabled) 1f else .5f }
            // A disabled button stays focusable (focus never jumps away while e.g. a test runs); OK does nothing.
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) { if (enabled) onClick() }
            .semantics { if (!enabled) disabled() }
            .padding(padding),
        verticalAlignment = Alignment.CenterVertically,
        // Centred when the button is wider than its label (full-width buttons in 04-02 / 04-03).
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        leading?.invoke(this, fg)
        Text(
            text = text,
            color = fg,
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = BodyFamily,
                fontWeight = if (kind == ButtonKind.Primary || kind == ButtonKind.Dark) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = fontSize.sp,
            ),
        )
        trailing?.invoke(this, fg)
    }
}
