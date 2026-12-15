package app.shasha.tv.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

/**
 * A poster, backdrop or episode still from the user's own source (Xtream, M3U or a Stremio addon),
 * sized to its slot. Until it loads, or when there is none, the bundled placeholder art for [key] shows.
 * When [url] fails (panels often list dead backdrop links), [fallback] is tried next.
 */
@Composable
fun VodArt(url: String?, key: String, poster: Boolean, width: Dp, height: Dp, modifier: Modifier = Modifier, dim: ColorFilter? = null, fallback: String? = null) {
    var failed by remember(url) { mutableStateOf(false) }
    val src = if (failed || url.isNullOrBlank()) fallback?.takeIf { it != url } else url
    var loaded by remember(src) { mutableStateOf(false) }
    Box(modifier) {
        if (!loaded) {
            Image(
                painterResource(if (poster) PlaceholderArt.posterFor(key) else PlaceholderArt.backdropFor(key)),
                contentDescription = null, contentScale = ContentScale.Crop, colorFilter = dim, modifier = Modifier.fillMaxSize(),
            )
        }
        if (!src.isNullOrBlank()) {
            val (w, h) = with(LocalDensity.current) { width.roundToPx() to height.roundToPx() }
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(src).size(w.coerceAtLeast(1), h.coerceAtLeast(1)).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = dim,
                onSuccess = { loaded = true },
                onError = { if (src == url) failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
