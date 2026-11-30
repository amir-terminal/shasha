package app.shasha.tv.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.shasha.tv.R

/** Space Grotesk for titles and numbers. */
val DisplayFamily = FontFamily(
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_semibold, FontWeight.SemiBold),
    Font(R.font.space_grotesk_bold, FontWeight.Bold),
)

/** Inter for everything else. Arabic glyphs fall back to Noto Sans Arabic via [ArabicFamily] where needed. */
val BodyFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

val ArabicFamily = FontFamily(
    Font(R.font.noto_sans_arabic_regular, FontWeight.Normal),
    Font(R.font.noto_sans_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.noto_sans_arabic_bold, FontWeight.Bold),
)

/** Arabic wordmark: Cairo 700. */
val WordmarkArabicFamily = FontFamily(Font(R.font.cairo_bold, FontWeight.Bold))

/** Type scale from the Style guide (09-01), design px ÷ 2. */
object ShashaType {
    val Hero = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 46.sp, letterSpacing = (-0.02).em)
    val ScreenTitle = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
    val RowTitle = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
    val ItemTitle = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp)
    val Body = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Normal, fontSize = 9.sp, lineHeight = 13.5.sp)
    val Meta = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Normal, fontSize = 7.5.sp)
    val Kicker = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.14.em)
}
