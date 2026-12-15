package app.shasha.tv.ui.screens.matchday

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.MomentOutcome
import app.shasha.tv.R
import app.shasha.tv.playback.MatchDayBanner
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors
import kotlinx.coroutines.delay

private const val SHOW_MS = 8_000L
/** A banner that arrives later than this (the player was closed meanwhile) isn't shown. */
private const val STALE_MS = 20_000L

/**
 * Over the player, top centre: what Match day just did. A switch counts down to going back
 * ("Match day · back to X in 12 s") and stays up until then; the rest show for [SHOW_MS].
 */
@Composable
fun MatchDayBannerView(banner: MatchDayBanner?, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf<MatchDayBanner?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(banner?.id) {
        val b = banner ?: return@LaunchedEffect
        val t = System.currentTimeMillis()
        if (t - b.log.atMs > STALE_MS && b.back == null && b.returnAtMs == null) return@LaunchedEffect
        if (b.returnAtMs != null && b.returnAtMs <= t) return@LaunchedEffect
        shown = b
        val until = b.returnAtMs ?: (t + SHOW_MS)
        while (true) {
            now = System.currentTimeMillis()
            if (now >= until) break
            delay(1_000)
        }
        shown = null
    }
    val b = shown
    AnimatedVisibility(b != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        val v = b ?: return@AnimatedVisibility
        val l = v.log
        val sub = when {
            v.back != null || (v.returnTo != null && v.returnAtMs == null) -> stringResource(R.string.md_banner_back, v.returnTo.orEmpty())
            l.outcome == MomentOutcome.SWITCH && v.returnTo != null && v.returnAtMs != null ->
                stringResource(R.string.md_banner_back_in, v.returnTo, ((v.returnAtMs - now + 999) / 1000).coerceAtLeast(0).toInt())
            else -> outcomeText(l)
        }
        Row(
            Modifier.widthIn(max = 380.dp).background(ShashaColors.MatchDayPanel, RoundedCornerShape(8.dp))
                .border(0.5.dp, ShashaColors.MatchDayGreenLine, RoundedCornerShape(8.dp))
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(Modifier.size(7.dp).background(momentColor(l.moment.trigger), CircleShape))
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text("${momentMinute(l)}  ${momentTitle(l)}", color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp))
                Text(sub, color = ShashaColors.MatchDayGreen, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.5.sp))
            }
        }
    }
}
