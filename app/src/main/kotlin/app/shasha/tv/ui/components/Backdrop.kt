package app.shasha.tv.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.shasha.tv.R
import app.shasha.tv.ui.theme.LocalReduceMotion
import app.shasha.tv.ui.theme.ShashaAnim
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaMotion
import kotlinx.coroutines.delay

/**
 * Full-bleed artwork of the focused item with the left (start) and bottom scrims from tokens.json.
 * A new [art] is shown once focus has rested for 300 ms, with a 400 ms crossfade.
 * [dim] (0.80–0.86) turns it into the dimmed backdrop of utility screens.
 */
@Composable
fun Backdrop(@DrawableRes art: Int, modifier: Modifier = Modifier, dim: Float? = null) {
    val reduce = LocalReduceMotion.current
    var shown by remember { mutableIntStateOf(art) }
    LaunchedEffect(art) {
        if (art != shown) {
            delay(ShashaMotion.BackdropFollowMs.toLong())
            shown = art
        }
    }
    Box(modifier.fillMaxSize().background(ShashaColors.Bg)) {
        Crossfade(shown, animationSpec = ShashaAnim.fade(ShashaMotion.BackdropFadeMs, reduce), label = "backdrop") { res ->
            Image(painterResource(res), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        if (dim != null) {
            Box(Modifier.fillMaxSize().background(ShashaColors.Bg.copy(alpha = dim)))
        } else {
            Scrims()
        }
    }
}

/** scrim.left: .92 0% → .70 32% → .10 62% → 0; scrim.bottom over 560 px: 1 → .88 45% → 0. Start side follows RTL. */
@Composable
private fun Scrims() {
    val bg = ShashaColors.Bg
    val stops = arrayOf(0f to bg.copy(alpha = .92f), .32f to bg.copy(alpha = .70f), .62f to bg.copy(alpha = .10f), 1f to bg.copy(alpha = 0f))
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val left = if (rtl) Brush.horizontalGradient(*stops.map { (1f - it.first) to it.second }.reversed().toTypedArray())
    else Brush.horizontalGradient(*stops)
    Box(Modifier.fillMaxSize().background(left)) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(280.dp).background(
                Brush.verticalGradient(0f to bg.copy(alpha = 0f), .55f to bg.copy(alpha = .88f), 1f to bg),
            ),
        )
    }
}

/** Placeholder artwork from assets/artwork, picked by a stable hash of [key]. Never fetched. */
object PlaceholderArt {
    val backdrops = intArrayOf(
        R.drawable.backdrop_alps, R.drawable.backdrop_aurora, R.drawable.backdrop_canyon, R.drawable.backdrop_city,
        R.drawable.backdrop_dunes, R.drawable.backdrop_forest, R.drawable.backdrop_neon, R.drawable.backdrop_ocean,
        R.drawable.backdrop_rain, R.drawable.backdrop_snow, R.drawable.backdrop_space, R.drawable.backdrop_stadium,
    )
    val posters = intArrayOf(
        R.drawable.poster_alps, R.drawable.poster_aurora, R.drawable.poster_canyon, R.drawable.poster_city,
        R.drawable.poster_dunes, R.drawable.poster_forest, R.drawable.poster_neon, R.drawable.poster_ocean,
        R.drawable.poster_rain, R.drawable.poster_snow, R.drawable.poster_space, R.drawable.poster_stadium,
        R.drawable.poster_alps_b, R.drawable.poster_aurora_b, R.drawable.poster_city_b, R.drawable.poster_dunes_b,
        R.drawable.poster_ocean_b, R.drawable.poster_space_b,
    )

    @DrawableRes fun backdropFor(key: String): Int = backdrops[Math.floorMod(key.hashCode(), backdrops.size)]
    @DrawableRes fun posterFor(key: String): Int = posters[Math.floorMod(key.hashCode(), posters.size)]
}
