package app.shasha.tv.ui.screens.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.screens.vod.Crest
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.LocalReduceMotion
import app.shasha.tv.ui.theme.ShashaColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil

private const val SHOW_MS = 3_000L
private const val TICK_MS = 50L
private const val WASH_MS = 420
private const val EXIT_MS = 200

/**
 * GOAL takeover (10.6), over the player for [SHOW_MS] when a followed team scores in the game on screen:
 * the team's colour across the left, "GOAL!", the scorer, the score card, another followed game on now, and
 * Replay goal when the channel has catch-up. OK uses the button; ◀▶▲▼ stop the countdown; Back or any
 * other key returns to the game at once. It sweeps in and fades out; Reduce motion shows and hides it at once.
 */
@Composable
fun GoalTakeover(t: GoalTakeoverState, onReplay: () -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    var paused by remember(t.id) { mutableStateOf(false) }
    var left by remember(t.id) { mutableFloatStateOf(1f) }
    val still = LocalReduceMotion.current
    // Entry: the wash sweeps in, GOAL! punches in, the scorer rises, the card slides and the scoring digit pops.
    val wash = remember(t.id) { Animatable(if (still) 1f else 0f) }
    val punch = remember(t.id) { Animatable(if (still) 1f else 0f) }
    val rise = remember(t.id) { Animatable(if (still) 1f else 0f) }
    val card = remember(t.id) { Animatable(if (still) 1f else 0f) }
    val pop = remember(t.id) { Animatable(if (still) 1f else 0f) }
    val drift = remember(t.id) { Animatable(0f) }
    // Exit: a short fade (instant with Reduce motion).
    val shown = remember(t.id) { Animatable(1f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var closing by remember(t.id) { mutableStateOf(false) }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                if (!still) shown.animateTo(0f, tween(EXIT_MS, easing = LinearEasing))
                onClose()
            }
        }
    }
    LaunchedEffect(t.id) {
        runCatching { focus.requestFocus() }
        if (!still) {
            launch { wash.animateTo(1f, tween(WASH_MS, easing = FastOutSlowInEasing)) }
            launch { delay(80); punch.animateTo(1f, spring(dampingRatio = .45f, stiffness = Spring.StiffnessMediumLow)) }
            launch { delay(180); card.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }
            launch { delay(240); rise.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) }
            launch { delay(420); pop.animateTo(1f, spring(dampingRatio = .4f, stiffness = Spring.StiffnessMedium)) }
            launch { drift.animateTo(1f, tween(SHOW_MS.toInt(), easing = LinearEasing)) }
        }
        val start = System.currentTimeMillis()
        while (!closing) {
            delay(TICK_MS)
            if (paused) continue
            left = 1f - (System.currentTimeMillis() - start).toFloat() / SHOW_MS
            if (left <= 0f) { close(); break }
        }
    }
    BackHandler(onBack = close)
    val px = with(LocalDensity.current) { 1.dp.toPx() }
    val dir = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f

    val team = Color(t.scorer.color)
    val lightTeam = team.luminance() > .5f
    val ink = if (lightTeam) ShashaColors.TakeoverInkDark else ShashaColors.TakeoverInkLight
    val stripe = lerp(team, if (lightTeam) ShashaColors.TakeoverLead else Color.White, .55f)
    val deep = lerp(team, ShashaColors.TakeoverShade, if (lightTeam) .8f else .55f)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val g = t.game
    val minute = t.alert.minute?.let { "$it′" }
    val spoken = stringResource(R.string.gt_spoken, t.scorer.name, g.home.name, t.alert.homeScore, g.away.name, t.alert.awayScore)

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = shown.value }
            .semantics { liveRegion = LiveRegionMode.Assertive; contentDescription = spoken }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> { paused = true; true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (t.canReplay) false else { close(); true }
                    Key.Back -> false
                    else -> { close(); true }
                }
            }
            .then(if (t.canReplay) Modifier else Modifier.focusRequester(focus).focusable()),
    ) {
        Box(Modifier.fillMaxSize()
            .graphicsLayer {
                alpha = wash.value
                translationX = -dir * (1f - wash.value) * size.width * .35f
            }
            .drawBehind {
                // The board's 105° wash: team colour, a stripe, the team's dark shade fading into the video.
                val tilt = size.width * 0.27f
                val brush = Brush.linearGradient(
                    0f to team.copy(alpha = .96f), .34f to team.copy(alpha = .9f),
                    .342f to stripe.copy(alpha = .85f), .37f to stripe.copy(alpha = .85f),
                    .372f to deep.copy(alpha = .88f), .62f to deep.copy(alpha = .55f), .85f to deep.copy(alpha = 0f),
                    start = if (rtl) Offset(size.width, size.height / 2 - tilt / 2) else Offset(0f, size.height / 2 - tilt / 2),
                    end = if (rtl) Offset(0f, size.height / 2 + tilt / 2) else Offset(size.width, size.height / 2 + tilt / 2),
                )
                drawRect(brush)
            })
        Text(
            stringResource(R.string.gt_watermark),
            Modifier.offset(x = (-60).dp, y = 60.dp).graphicsLayer { translationX = dir * drift.value * 40 * px; alpha = wash.value },
            maxLines = 1, softWrap = false,
            style = TextStyle(fontFamily = DisplayFamily, fontSize = 260.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.06).em, lineHeight = 208.sp, color = ink.copy(alpha = .07f)),
        )
        // Scorer.
        Column(Modifier.padding(start = 75.dp, top = 95.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Text(
                minute?.let { stringResource(R.string.gt_kicker, it) } ?: stringResource(R.string.gt_kicker_plain),
                Modifier.graphicsLayer { alpha = rise.value; translationY = (1f - rise.value) * 8 * px },
                style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = .2.em, color = ink.copy(alpha = .7f)),
            )
            Text(
                stringResource(R.string.gt_goal),
                Modifier.graphicsLayer {
                    val p = punch.value
                    alpha = p.coerceIn(0f, 1f)
                    scaleX = 1.35f - .35f * p; scaleY = 1.35f - .35f * p
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (dir > 0) 0f else 1f, .5f)
                },
                style = TextStyle(fontFamily = DisplayFamily, fontSize = 110.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.05).em, lineHeight = 92.sp, color = ink),
            )
            Row(
                Modifier.graphicsLayer { alpha = rise.value; translationY = (1f - rise.value) * 14 * px },
                horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Crest(t.scorer, 48.dp)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        t.alert.player ?: t.scorer.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = BodyFamily, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ink),
                    )
                    // The board's "Assist · 9th this season" needs data the feed doesn't give: the team, and Penalty.
                    val sub = listOfNotNull(t.alert.player?.let { t.scorer.name }, if (t.alert.penalty) stringResource(R.string.gt_penalty) else null).joinToString(" · ")
                    if (sub.isNotEmpty()) Text(sub, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 11.sp, color = ink.copy(alpha = .75f)))
                }
            }
        }
        // Score card.
        Row(
            Modifier.align(Alignment.TopEnd).padding(end = 75.dp, top = 150.dp)
                .graphicsLayer { alpha = card.value; translationX = dir * (1f - card.value) * 40 * px }
                .shadow(40.dp, RoundedCornerShape(14.dp), ambientColor = ShashaColors.TakeoverCardShadow, spotColor = ShashaColors.TakeoverCardShadow)
                .background(ShashaColors.TakeoverCard, RoundedCornerShape(14.dp))
                .border(0.5.dp, ShashaColors.TakeoverCardLine, RoundedCornerShape(14.dp))
                .padding(horizontal = 22.dp, vertical = 15.dp),
            horizontalArrangement = Arrangement.spacedBy(17.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Crest(g.home, 55.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                val digit = { lead: Boolean -> TextStyle(fontFamily = DisplayFamily, fontSize = 75.sp, fontWeight = FontWeight.Bold, lineHeight = 75.sp, color = if (lead) ShashaColors.TakeoverLead else ShashaColors.TakeoverInkLight) }
                val popped = { lead: Boolean -> Modifier.graphicsLayer { if (lead) { val k = 1.4f - .4f * pop.value; scaleX = k; scaleY = k } } }
                Text("${t.alert.homeScore}", popped(t.scorer.id == g.home.id), style = digit(t.scorer.id == g.home.id))
                Text("–", style = TextStyle(fontFamily = DisplayFamily, fontSize = 40.sp, fontWeight = FontWeight.Bold, color = ShashaColors.TakeoverDash))
                Text("${t.alert.awayScore}", popped(t.scorer.id == g.away.id), style = digit(t.scorer.id == g.away.id))
            }
            Crest(g.away, 55.dp)
        }
        // Another followed game on now.
        t.meanwhile?.let { m ->
            Row(
                Modifier.align(Alignment.TopEnd).padding(end = 48.dp, top = 27.dp).width(180.dp).graphicsLayer { alpha = rise.value }
                    .background(ShashaColors.TakeoverCard, RoundedCornerShape(7.dp))
                    .border(0.5.dp, ShashaColors.TakeoverMeanwhileLine, RoundedCornerShape(7.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.width(3.dp).height(24.dp).background(ShashaColors.TakeoverMeanwhileBar, RoundedCornerShape(1.5.dp)))
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        stringResource(R.string.gt_meanwhile, m.competition.uppercase()), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp, fontWeight = FontWeight.Bold, letterSpacing = .1.em, color = ShashaColors.TakeoverDash),
                    )
                    Text(
                        stringResource(R.string.gt_meanwhile_score, m.home.name, m.homeScore ?: 0, m.awayScore ?: 0, m.away.name, m.clock ?: m.minute?.let { "$it′" }.orEmpty()),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp, fontWeight = FontWeight.SemiBold, color = ShashaColors.TakeoverInkLight),
                    )
                }
            }
        }
        // Replay goal and the countdown.
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 75.dp, end = 75.dp, bottom = 35.dp).graphicsLayer { alpha = rise.value },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (t.canReplay) {
                ShashaButton(
                    stringResource(R.string.gt_replay), onReplay, Modifier.focusRequester(focus), kind = ButtonKind.Dark,
                    padding = PaddingValues(horizontal = 13.dp, vertical = 8.dp), fontSize = 9.5f, radius = 7.dp,
                )
            }
            Box(Modifier.weight(1f))
            Row(
                Modifier.background(ShashaColors.TakeoverPill, RoundedCornerShape(7.dp)).padding(horizontal = 9.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(80.dp).height(3.dp).background(ShashaColors.TakeoverTrack, RoundedCornerShape(1.5.dp))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(if (paused) 1f else left.coerceIn(0f, 1f)).background(ShashaColors.TakeoverLead, RoundedCornerShape(1.5.dp)))
                }
                val secs = ceil(left * SHOW_MS / 1000f).toInt().coerceAtLeast(1)
                Text(
                    if (paused) stringResource(R.string.gt_paused) else stringResource(R.string.gt_back_in, stringResource(R.string.gt_seconds, secs)),
                    style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp, color = ShashaColors.TakeoverInkLight),
                )
            }
        }
    }
}
