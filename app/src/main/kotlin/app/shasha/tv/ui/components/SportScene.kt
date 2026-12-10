package app.shasha.tv.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import app.shasha.core.sports.SportKind
import app.shasha.tv.ui.theme.LocalReduceMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * The drawn world behind a game hero: a floor in perspective with the sport's markings, crowd lights,
 * floodlight beams and two coloured lights in the home and away colours. Pure paths and gradients, so no
 * downloads, no artwork rights and almost no memory. Beams sway slowly; reduce motion keeps it still.
 */
@Composable
fun SportScene(sport: SportKind, home: Color, away: Color, modifier: Modifier = Modifier) {
    val still = LocalReduceMotion.current
    val sway = if (still) null else rememberInfiniteTransition(label = "scene")
        .animateFloat(-1f, 1f, infiniteRepeatable(tween(4500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sway")
    val crowd = remember { Random(7).let { r -> List(260) { Offset(r.nextFloat(), r.nextFloat()) to r.nextFloat() } } }
    val look = remember(sport) { lookOf(sport) }
    // Three layers: the still floor and crowd and the still lights are each kept in their own layer and drawn
    // once; only the beams between them redraw each frame, and none of it recomposes.
    Box(modifier) {
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(0f to look.sky, 0.42f to look.skyLow, 1f to look.floorNear))
            // Crowd / grandstand lights above the floor.
            crowd.forEach { (p, a) ->
                drawCircle(look.crowdDot.copy(alpha = 0.08f + a * 0.22f), radius = h * 0.0016f + a * h * 0.0012f, center = Offset(p.x * w, h * (0.22f + p.y * 0.17f)))
            }
            val floor = Floor(w, h)
            drawPath(floor.quad(0f, 0f, 1f, 1f), Brush.verticalGradient(0f to look.floorFar, 1f to look.floorNear, startY = floor.top, endY = h))
            look.bands?.let { band ->
                for (i in 0 until 12 step 2) drawPath(floor.quad(0f, i / 12f, 1f, (i + 1) / 12f), band)
            }
            look.markings(this, floor)
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val w = size.width
            val h = size.height
            // Floodlight beams.
            val dx = (sway?.value ?: 0f) * w * 0.012f
            drawPath(Path().apply { moveTo(w * 0.02f + dx, 0f); lineTo(w * 0.12f + dx, 0f); lineTo(w * 0.52f, h); lineTo(w * 0.2f, h); close() },
                Brush.verticalGradient(0f to Color.White.copy(alpha = 0.17f), 1f to Color.Transparent))
            drawPath(Path().apply { moveTo(w * 0.98f - dx, 0f); lineTo(w * 0.88f - dx, 0f); lineTo(w * 0.48f, h); lineTo(w * 0.8f, h); close() },
                Brush.verticalGradient(0f to Color.White.copy(alpha = 0.17f), 1f to Color.Transparent))
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val w = size.width
            val h = size.height
            drawCircle(Color.White.copy(alpha = 0.12f), radius = h * 0.08f, center = Offset(w * 0.93f, h * 0.04f))
            drawCircle(Color.White.copy(alpha = 0.85f), radius = h * 0.022f, center = Offset(w * 0.93f, h * 0.04f))
            // Team lights: home from the left, away from the right.
            drawRect(Brush.radialGradient(listOf(home.copy(alpha = 0.55f), Color.Transparent), center = Offset(w * 0.12f, 0f), radius = w * 0.8f))
            drawRect(Brush.radialGradient(listOf(away.copy(alpha = 0.5f), Color.Transparent), center = Offset(w * 0.88f, 0f), radius = w * 0.8f))
            drawRect(Brush.radialGradient(listOf(Color(0x29DDEFFF), Color.Transparent), center = Offset(w * 0.5f, h * 0.42f), radius = w * 0.5f))
            drawRect(Brush.radialGradient(0.55f to Color.Transparent, 1f to Color(0xBF000000), center = Offset(w / 2, h / 2), radius = w * 0.75f))
        }
    }
}

/** The floor in perspective: (u, v) in 0..1, v = 0 far edge, v = 1 near edge. */
private class Floor(val w: Float, val h: Float) {
    val top = h * 0.41f
    private val topHalf = w * 0.22f
    private val bottomHalf = w * 1.15f

    fun at(u: Float, v: Float): Offset {
        val t = v.toDouble().pow(1.35).toFloat()
        val y = top + (h - top) * t
        val half = topHalf + (bottomHalf - topHalf) * t
        return Offset(w / 2 + (u - 0.5f) * 2 * half, y)
    }

    fun quad(u0: Float, v0: Float, u1: Float, v1: Float) = Path().apply {
        val a = at(u0, v0); moveTo(a.x, a.y)
        at(u1, v0).let { lineTo(it.x, it.y) }
        at(u1, v1).let { lineTo(it.x, it.y) }
        at(u0, v1).let { lineTo(it.x, it.y) }
        close()
    }

    /** A shape given in floor coordinates, sampled so straight floor lines bend correctly. */
    fun path(points: List<Pair<Float, Float>>, closed: Boolean = false) = Path().apply {
        points.forEachIndexed { i, (u, v) -> val p = at(u, v); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
        if (closed) close()
    }

    fun line(u0: Float, v0: Float, u1: Float, v1: Float, steps: Int = 12) = path((0..steps).map { i -> val k = i / steps.toFloat(); (u0 + (u1 - u0) * k) to (v0 + (v1 - v0) * k) })
    fun rect(u0: Float, v0: Float, u1: Float, v1: Float) = path(listOf(u0 to v0, u1 to v0, u1 to v1, u0 to v1), closed = true)
    fun ellipse(cu: Float, cv: Float, ru: Float, rv: Float, from: Double = 0.0, to: Double = 2 * PI, steps: Int = 48) =
        path((0..steps).map { i -> val a = from + (to - from) * i / steps; (cu + ru * cos(a).toFloat()) to (cv + rv * sin(a).toFloat()) })
}

private class Look(
    val sky: Color, val skyLow: Color, val floorFar: Color, val floorNear: Color,
    val crowdDot: Color = Color(0xFFFFE7B0),
    val bands: Brush? = null,
    val markings: DrawScope.(Floor) -> Unit,
)

private fun DrawScope.lines(color: Color, width: Float, vararg paths: Path) = paths.forEach { drawPath(it, color, style = Stroke(width, cap = StrokeCap.Round)) }

private fun lookOf(sport: SportKind): Look {
    val white = Color.White.copy(alpha = 0.26f)
    return when (sport) {
        // No scene of their own yet: the nearest venue (indoor court, ball park, field).
        SportKind.HANDBALL, SportKind.VOLLEYBALL -> lookOf(SportKind.BASKETBALL)
        SportKind.BASEBALL -> lookOf(SportKind.CRICKET)
        // A golf course: the cricket ground's open grass is the nearest.
        SportKind.GOLF -> lookOf(SportKind.CRICKET)
        SportKind.RUGBY, SportKind.AMERICAN_FOOTBALL -> lookOf(SportKind.FOOTBALL)
        SportKind.FOOTBALL -> Look(Color(0xFF04060A), Color(0xFF06120D), Color(0xFF0A2418), Color(0xFF0E3523), bands = Brush.linearGradient(listOf(Color(0x09FFFFFF), Color(0x09FFFFFF)))) { f ->
            val s = size.height * 0.004f
            lines(white, s, f.rect(0f, 0f, 1f, 1f), f.line(0f, 0.5f, 1f, 0.5f), f.ellipse(0.5f, 0.5f, 0.13f, 0.11f),
                f.rect(0.25f, 0f, 0.75f, 0.17f), f.rect(0.25f, 0.83f, 0.75f, 1f), f.rect(0.38f, 0f, 0.62f, 0.06f))
        }
        SportKind.BASKETBALL -> Look(Color(0xFF07060A), Color(0xFF140D08), Color(0xFF4A2A12), Color(0xFF7A4A22), crowdDot = Color(0xFFFFD27A)) { f ->
            val s = size.height * 0.004f
            val c = Color.White.copy(alpha = 0.35f)
            lines(c, s, f.rect(0.05f, 0f, 0.95f, 1f), f.line(0.05f, 0.5f, 0.95f, 0.5f), f.ellipse(0.5f, 0.5f, 0.09f, 0.08f),
                f.rect(0.38f, 0f, 0.62f, 0.2f), f.rect(0.38f, 0.8f, 0.62f, 1f),
                f.ellipse(0.5f, 0f, 0.36f, 0.3f, 0.0, PI), f.ellipse(0.5f, 1f, 0.36f, 0.3f, PI, 2 * PI))
            drawPath(f.rect(0.38f, 0.8f, 0.62f, 1f), Color(0x22C8423A))
        }
        SportKind.ICE_HOCKEY -> Look(Color(0xFF05080D), Color(0xFF0B1620), Color(0xFF9FB4C4), Color(0xFFD9E6EF), crowdDot = Color(0xFFDDEFFF)) { f ->
            val s = size.height * 0.005f
            lines(Color(0x99C8423A), s, f.line(0.02f, 0.5f, 0.98f, 0.5f), f.line(0.02f, 0.08f, 0.98f, 0.08f), f.line(0.02f, 0.92f, 0.98f, 0.92f))
            lines(Color(0x992F6FD6), s, f.line(0.02f, 0.33f, 0.98f, 0.33f), f.line(0.02f, 0.67f, 0.98f, 0.67f))
            lines(Color(0x66C8423A), s * 0.7f, f.ellipse(0.5f, 0.5f, 0.1f, 0.08f), f.ellipse(0.25f, 0.18f, 0.08f, 0.06f), f.ellipse(0.75f, 0.18f, 0.08f, 0.06f),
                f.ellipse(0.25f, 0.82f, 0.08f, 0.06f), f.ellipse(0.75f, 0.82f, 0.08f, 0.06f))
            lines(Color(0x55FFFFFF), s, f.rect(0.02f, 0f, 0.98f, 1f))
        }
        SportKind.TENNIS -> Look(Color(0xFF04070C), Color(0xFF0A1424), Color(0xFF1B3F6B), Color(0xFF2A5A8E), crowdDot = Color(0xFFE6F0FF)) { f ->
            val s = size.height * 0.004f
            val c = Color.White.copy(alpha = 0.55f)
            lines(c, s, f.rect(0.2f, 0.02f, 0.8f, 0.98f), f.line(0.27f, 0.02f, 0.27f, 0.98f), f.line(0.73f, 0.02f, 0.73f, 0.98f),
                f.line(0.27f, 0.26f, 0.73f, 0.26f), f.line(0.27f, 0.74f, 0.73f, 0.74f), f.line(0.5f, 0.26f, 0.5f, 0.74f))
            drawPath(f.line(0.16f, 0.5f, 0.84f, 0.5f), Color(0xCC0B0F14), style = Stroke(size.height * 0.012f))
        }
        SportKind.CRICKET -> Look(Color(0xFF060A10), Color(0xFF0B1A14), Color(0xFF14361F), Color(0xFF1E4A2B), bands = Brush.linearGradient(listOf(Color(0x07FFFFFF), Color(0x07FFFFFF)))) { f ->
            val s = size.height * 0.004f
            lines(white, s, f.ellipse(0.5f, 0.5f, 0.48f, 0.47f), f.ellipse(0.5f, 0.5f, 0.24f, 0.22f))
            drawPath(f.rect(0.47f, 0.36f, 0.53f, 0.64f), Color(0x66C9A66B))
            lines(Color.White.copy(alpha = 0.5f), s * 0.8f, f.line(0.46f, 0.39f, 0.54f, 0.39f), f.line(0.46f, 0.61f, 0.54f, 0.61f))
        }
        SportKind.MOTORSPORT -> Look(Color(0xFF05050A), Color(0xFF0C0C14), Color(0xFF15161B), Color(0xFF23252C), crowdDot = Color(0xFFFFB547)) { f ->
            val s = size.height * 0.006f
            lines(Color.White.copy(alpha = 0.35f), s, f.path((0..30).map { i -> val k = i / 30f; (0.18f + 0.25f * sin(k * PI).toFloat()) to k }),
                f.path((0..30).map { i -> val k = i / 30f; (0.82f - 0.25f * sin(k * PI).toFloat()) to k }))
            for (i in 0 until 10) drawPath(f.rect(0.18f + 0.25f * sin(i / 10f * PI).toFloat() - 0.02f, i / 10f, 0.18f + 0.25f * sin(i / 10f * PI).toFloat(), i / 10f + 0.05f),
                if (i % 2 == 0) Color(0x66C8423A) else Color(0x55FFFFFF))
            lines(Color(0x88FF8A3D), s * 1.4f, f.path((0..30).map { i -> val k = i / 30f; (0.5f + 0.05f * sin(k * 3 * PI).toFloat()) to k }))
            lines(Color(0x884CC2FF), s * 1.2f, f.path((0..30).map { i -> val k = i / 30f; (0.58f + 0.04f * sin(k * 3 * PI + 1).toFloat()) to k }))
        }
        SportKind.HORSE_RACING -> Look(Color(0xFF0A0806), Color(0xFF2A1A0C), Color(0xFF2E4A1E), Color(0xFF3F6A2A), crowdDot = Color(0xFFFFD9A0)) { f ->
            val s = size.height * 0.005f
            lines(Color.White.copy(alpha = 0.7f), s, f.ellipse(0.5f, 0.55f, 0.47f, 0.5f), f.ellipse(0.5f, 0.55f, 0.33f, 0.36f))
            lines(Color.White.copy(alpha = 0.3f), s * 0.6f, f.line(0.5f, 0.05f, 0.5f, 0.19f))
        }
        SportKind.ATHLETICS -> Look(Color(0xFF05060C), Color(0xFF0C1020), Color(0xFF14361F), Color(0xFF1E4A2B), crowdDot = Color(0xFFFFE7B0)) { f ->
            drawPath(f.ellipse(0.5f, 0.5f, 0.49f, 0.5f), Color(0xFF8A3A26))
            drawPath(f.ellipse(0.5f, 0.5f, 0.36f, 0.36f), Color(0xFF1E4A2B))
            val s = size.height * 0.0025f
            for (i in 0..6) lines(Color.White.copy(alpha = 0.35f), s, f.ellipse(0.5f, 0.5f, 0.36f + i * 0.0216f, 0.36f + i * 0.0233f))
        }
        SportKind.FIGHT -> Look(Color(0xFF040405), Color(0xFF0A0A0D), Color(0xFF26282D), Color(0xFF3A3D44), crowdDot = Color(0xFFDDEFFF)) { f ->
            val oct = (0..8).map { i -> val a = PI / 8 + i * PI / 4; (0.5f + 0.34f * cos(a).toFloat()) to (0.5f + 0.42f * sin(a).toFloat()) }
            drawPath(f.path(oct, closed = true), Color(0xFF4A4D55))
            lines(Color(0x88C8423A), size.height * 0.006f, f.path(oct, closed = true))
            lines(Color.White.copy(alpha = 0.2f), size.height * 0.003f, f.ellipse(0.5f, 0.5f, 0.08f, 0.1f))
            // Fence posts rising from the octagon corners.
            oct.dropLast(1).forEach { (u, v) -> val p = f.at(u, v); drawLine(Color.White.copy(alpha = 0.18f), p, p.copy(y = p.y - size.height * 0.2f), size.height * 0.004f) }
        }
        SportKind.BOXING -> Look(Color(0xFF050407), Color(0xFF0D0A12), Color(0xFF1A1820), Color(0xFF26232E), crowdDot = Color(0xFFFFE7B0)) { f ->
            drawPath(f.rect(0.2f, 0.12f, 0.8f, 0.88f), Color(0xFF3A4A6A))
            val corners = listOf(0.2f to 0.12f, 0.8f to 0.12f, 0.8f to 0.88f, 0.2f to 0.88f)
            val post = size.height * 0.2f
            corners.forEach { (u, v) -> val p = f.at(u, v); drawLine(Color(0xFFB6C2CE), p, p.copy(y = p.y - post), size.height * 0.008f) }
            for (r in 1..3) {
                val lift = post * r / 3.4f
                val pts = (corners + corners.first()).map { (u, v) -> f.at(u, v).let { it.copy(y = it.y - lift) } }
                drawPath(Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } },
                    if (r == 2) Color(0xCCF2F5F8) else Color(0xCCC8423A), style = Stroke(size.height * 0.004f))
            }
        }
    }
}

