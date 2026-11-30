package app.shasha.tv.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.Tokens

/** The key glyph drawn in front of a hint (Hints.dc.html, 09-03). */
sealed interface HintKey {
    data object Ok : HintKey
    data object Back : HintKey
    data object Mic : HintKey
    data class Colour(val key: ColorKey) : HintKey
    /** Grey pill with a label such as "Hold OK", "CH ±", "◀ ▶", "⏯". */
    data class Pill(val label: String) : HintKey
}

data class Hint(val key: HintKey, val text: String)

/** 64 px bar at the bottom of a screen. [solid] .92 over pages, otherwise .82 over video. */
@Composable
fun HintBar(hints: List<Hint>, modifier: Modifier = Modifier, solid: Boolean = true) {
    val border = ShashaColors.GlassBorder
    Row(
        modifier
            .fillMaxWidth()
            .height(Tokens.Space.HintBarHeight)
            .background(if (solid) ShashaColors.HintBarSolid else ShashaColors.HintBarGlass)
            .drawBehind { drawLine(border, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1f) }
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        hints.forEach { HintItem(it) }
    }
}

@Composable
private fun HintItem(hint: Hint) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        KeyGlyph(hint.key)
        Text(hint.text, color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp), maxLines = 1)
    }
}

@Composable
fun KeyGlyph(key: HintKey) {
    when (key) {
        HintKey.Ok -> Box(
            Modifier.size(16.dp).background(ShashaColors.ButtonPrimaryBg, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.key_ok), color = ShashaColors.ButtonPrimaryFg,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.ExtraBold, fontSize = 6.sp),
            )
        }
        HintKey.Back, HintKey.Mic -> {
            val desc = stringResource(if (key == HintKey.Back) R.string.key_back else R.string.key_mic)
            Box(
                Modifier.size(16.dp).background(Color(0x29FFFFFF), CircleShape).clearAndSetSemantics { contentDescription = desc },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painterResource(if (key == HintKey.Back) R.drawable.ic_hint_back else R.drawable.ic_hint_mic),
                    contentDescription = null, modifier = Modifier.size(8.dp),
                )
            }
        }
        is HintKey.Colour -> {
            val desc = stringResource(colourKeyName(key.key))
            Box(
                Modifier.size(11.dp).background(colourKeyColor(key.key), RoundedCornerShape(3.dp))
                    .clearAndSetSemantics { contentDescription = desc },
            )
        }
        is HintKey.Pill -> Text(
            // Symbol-only pills ("◀ ▶", "CH ±") keep their left-to-right order in Arabic.
            if (key.label.none { it.isLetter() && it.code > 0x7F }) "\u2066${key.label}\u2069" else key.label,
            color = ShashaColors.TextPrimary,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp),
            modifier = Modifier.background(Tokens.RemoteKeys.Pill, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.5.dp),
        )
    }
}

fun colourKeyColor(key: ColorKey): Color = when (key) {
    ColorKey.Blue -> Tokens.RemoteKeys.Blue
    ColorKey.Yellow -> Tokens.RemoteKeys.Yellow
    ColorKey.Red -> Tokens.RemoteKeys.Red
    ColorKey.Green -> Tokens.RemoteKeys.Green
}

fun colourKeyName(key: ColorKey): Int = when (key) {
    ColorKey.Blue -> R.string.key_blue
    ColorKey.Yellow -> R.string.key_yellow
    ColorKey.Red -> R.string.key_red
    ColorKey.Green -> R.string.key_green
}
