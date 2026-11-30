package app.shasha.tv.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf

/**
 * Reduce motion (Settings › Accessibility, decided in milestone 2): no scale, no slide, short fades stay.
 * Read it through [LocalReduceMotion]; the Style guide has a switch for it in debug builds.
 */
val LocalReduceMotion = compositionLocalOf { false }

@Composable
fun ShashaTheme(reduceMotion: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalReduceMotion provides reduceMotion, content = content)
}

object ShashaAnim {
    /** Width/position changes (rail, panels): instant with reduce motion. */
    fun <T> slide(durationMs: Int, reduceMotion: Boolean): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else tween(durationMs)

    /** Fades stay, but short, with reduce motion. */
    fun <T> fade(durationMs: Int, reduceMotion: Boolean): FiniteAnimationSpec<T> =
        tween(if (reduceMotion) minOf(durationMs, 150) else durationMs)
}
