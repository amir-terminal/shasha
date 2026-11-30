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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.tv.material3.Text
import androidx.compose.ui.graphics.Color
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors

enum class ButtonKind { Primary, Secondary, Danger }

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
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(padding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = text,
            color = fg,
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = BodyFamily,
                fontWeight = if (kind == ButtonKind.Primary) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = fontSize.sp,
            ),
        )
        trailing?.invoke(this, fg)
    }
}
