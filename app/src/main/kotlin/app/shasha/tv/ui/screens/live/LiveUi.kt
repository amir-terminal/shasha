package app.shasha.tv.ui.screens.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.data.LiveChannel
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import java.text.SimpleDateFormat
import java.util.Date

/** "News 24" → "N24", "World Report" → "WR", "Sky" → "SKY". */
fun channelMono(name: String): String {
    val words = name.split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return "TV"
    val mono = if (words.size == 1) words[0].take(3) else words.take(3).joinToString("") { w -> if (w.all(Char::isDigit)) w else w.take(1) }
    return mono.take(4).uppercase()
}

fun logoTone(key: String): Color = ShashaColors.LogoTones[Math.floorMod(key.hashCode(), ShashaColors.LogoTones.size)]

/**
 * The channel's logo (a matched community logo, else the playlist's), sized to the slot; a letter tile while
 * it loads, when there is none, when it fails, or when it is too small to look sharp. Logos are never
 * enlarged past their own size (soft, blown-up logos made the app look cheap).
 */
@Composable
fun ChannelLogo(channel: LiveChannel, size: Dp, radius: Dp, fontSize: TextUnit, modifier: Modifier = Modifier, inset: Dp = size / 10) {
    var failed by remember(channel.logo) { mutableStateOf(false) }
    val shape = RoundedCornerShape(radius)
    Box(modifier.size(size).clip(shape).background(logoTone(channel.key), shape), contentAlignment = Alignment.Center) {
        val url = channel.logo?.takeIf { it.startsWith("http") && !failed }
        var loaded by remember(url) { mutableStateOf(false) }
        if (!loaded) {
            Text(remember(channel.name) { channelMono(app.shasha.core.service.DisplayNames.channel(channel.name).text) }, color = ShashaColors.TextRail, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = fontSize))
        }
        if (url != null) {
            val px = with(LocalDensity.current) { size.roundToPx() }
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(url).size(px, px).precision(coil3.size.Precision.INEXACT).build(),
                contentDescription = null,
                contentScale = ContentScale.Inside,
                // A logo much smaller than its slot would sit as a speck: the letter tile reads better.
                onSuccess = { st -> if (maxOf(st.result.image.width, st.result.image.height) < px * 0.45f) failed = true else loaded = true },
                onError = { failed = true },
                modifier = Modifier.fillMaxWidth().fillMaxHeight().background(if (loaded) ShashaColors.SurfaceControl else Color.Transparent).padding(inset),
            )
        }
    }
}

/** Thin progress line (programme progress, 4 px in the design). */
@Composable
fun ProgressLine(progress: Float, height: Dp, modifier: Modifier = Modifier, track: Color = ShashaColors.Track) {
    val shape = RoundedCornerShape(height / 2)
    Box(modifier.height(height).background(track, shape)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(ShashaColors.Accent, shape))
    }
}

/**
 * Formats times of day following the clock setting and the app language. [withPeriod] adds AM/PM on a 12-hour
 * clock, for times that are not obviously this evening ("Back at 12:00 AM").
 */
@Composable
fun rememberTimeFormat(clock: ClockFormat, withPeriod: Boolean = false): (Long) -> String {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val h24 = when (clock) {
        ClockFormat.H24 -> true
        ClockFormat.H12 -> false
        ClockFormat.AUTO -> android.text.format.DateFormat.is24HourFormat(context)
    }
    return remember(h24, locale, withPeriod) {
        val f = SimpleDateFormat(if (h24) "HH:mm" else if (withPeriod) "h:mm a" else "h:mm", locale)
        val lambda: (Long) -> String = { ms -> f.format(Date(ms)) }
        lambda
    }
}

/** "21:00 – 22:00", kept in time order inside Arabic text (left-to-right isolate). */
fun timeRange(start: String, stop: String): String = "\u2066$start – $stop\u2069"

/** 05-04 number entry, top right: three digit boxes and what they match. */
@Composable
fun ZapDigits(entered: String, matches: List<LiveChannel>, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        // Channel numbers are typed left to right in every language.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0 until 3) {
                val digit = entered.getOrNull(i)?.toString()
                val active = i == entered.length
                Box(
                    Modifier
                        .size(40.dp, 52.dp)
                        .background(ShashaColors.ZapPanel, RoundedCornerShape(7.dp))
                        .border(1.5.dp, if (active) ShashaColors.Accent else Color.Transparent, RoundedCornerShape(7.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        digit ?: if (active) "_" else "",
                        color = if (digit == null) ShashaColors.Accent else ShashaColors.TextRail,
                        textAlign = TextAlign.Center,
                        style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 32.sp),
                    )
                }
            }
        }
        }
        val text = if (matches.isEmpty()) stringResource(R.string.zap_no_match, entered)
        else stringResource(R.string.zap_matching, matches.joinToString(" · ") { "\u2066${it.number} ${it.name}\u2069" })
        Text(
            text,
            color = ShashaColors.TextRail,
            style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp),
            modifier = Modifier.background(ShashaColors.ZapPanel, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 4.dp),
        )
    }
}
