package app.shasha.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.Tokens

/**
 * Translucent black panel with a 1 px (0.5 dp) white .08 border (DESIGN.md › Glass). No real-time blur.
 * [tint]: [ShashaColors.GlassPanel] (80 %) for panels, [ShashaColors.GlassList] (72 %) over video,
 * [ShashaColors.GlassLight] (55 %) for chips.
 */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    tint: Color = ShashaColors.GlassPanel,
    radius: Dp = Tokens.Radius.Hero,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Box(
        modifier
            .background(tint, shape)
            .border(0.5.dp, ShashaColors.GlassBorder, shape)
            .padding(padding),
        content = content,
    )
}
