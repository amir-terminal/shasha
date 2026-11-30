package app.shasha.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.ui.theme.DisplayFamily

/** Profile colours from ProfileEdit (02-03), in picker order: (background, initial). */
val ProfileColors: List<Pair<Color, Color>> = listOf(
    Color(0xFF2F6FD6) to Color.White,
    Color(0xFFC8423A) to Color.White,
    Color(0xFFC99A1C) to Color(0xFF1A1405),
    Color(0xFF3FA34D) to Color.White,
    Color(0xFF6E56CF) to Color.White,
    Color(0xFF22504F) to Color.White,
)

fun profileColors(index: Int): Pair<Color, Color> = ProfileColors[index.mod(ProfileColors.size)]

/** Initial shown in an avatar: first letter of the name, or "?" for an empty name. */
fun profileInitial(name: String): String = name.trim().firstOrNull()?.uppercase() ?: "?"

/**
 * Round avatar with the two soft circles of 02-02/02-03 (a big one low on the start side, a small one
 * high on the end side). Everything scales with [size] (200 px in Who's watching, 220 px in Edit profile).
 */
@Composable
fun ProfileAvatar(
    initial: String,
    tone: Color,
    ink: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    shade: Color = Color.White.copy(alpha = .12f),
) {
    val k = size / 100.dp
    Box(modifier.size(size).clip(CircleShape).background(tone), contentAlignment = Alignment.Center) {
        Box(Modifier.align(Alignment.BottomStart).offset(x = (-20).dp * k, y = 25.dp * k).size(75.dp * k).background(shade, CircleShape))
        Box(Modifier.align(Alignment.TopEnd).offset(x = (-12).dp * k, y = 11.dp * k).size(35.dp * k).background(shade, CircleShape))
        Text(initial, color = ink, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = (36 * k).sp))
    }
}
