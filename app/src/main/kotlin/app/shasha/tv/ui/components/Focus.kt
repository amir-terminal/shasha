package app.shasha.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.LocalReduceMotion
import app.shasha.tv.ui.theme.ShashaFocus

/**
 * The Shasha focus treatment: 4 px accent ring with a 5 px gap (design px), optional scale.
 * Drawn outside the element so layout never shifts.
 */
@Composable
fun Modifier.focusRing(
    interaction: MutableInteractionSource,
    cornerRadius: Dp,
    scale: Float = 1f,
    reduceMotion: Boolean = LocalReduceMotion.current,
): Modifier {
    val focused by interaction.collectIsFocusedAsState()
    val s by animateFloatAsState(
        targetValue = if (focused && !reduceMotion) scale else 1f,
        animationSpec = tween(ShashaFocus.FocusMs),
        label = "focusScale",
    )
    return this
        .graphicsLayer { scaleX = s; scaleY = s }
        .drawWithContent {
            drawContent()
            if (focused) {
                val w = ShashaFocus.RingWidth.toPx()
                val out = ShashaFocus.RingGap.toPx() + w / 2
                drawRoundRect(
                    color = ShashaFocus.RingColor,
                    topLeft = Offset(-out, -out),
                    size = Size(size.width + 2 * out, size.height + 2 * out),
                    cornerRadius = CornerRadius(cornerRadius.toPx() + out),
                    style = Stroke(width = w),
                )
            }
        }
}
