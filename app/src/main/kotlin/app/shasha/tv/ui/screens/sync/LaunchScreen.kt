package app.shasha.tv.ui.screens.sync

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.model.SourceKind
import app.shasha.core.service.JobState
import app.shasha.core.service.SyncJob
import app.shasha.tv.R
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.screens.onboarding.Bar
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.LocalReduceMotion
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.WordmarkArabicFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** If the refresh finishes this fast, skip straight past the launch screen. */
private const val QUICK_SYNC_MS = 1_500L

private val LaunchRows = listOf(SyncJob.LIVE, SyncJob.VOD, SyncJob.GUIDE, SyncJob.ADDONS, SyncJob.SPORTS)

/**
 * 02-01 Launch & sync: shown on start when the last sync is older than 12 h. The refresh runs in the
 * background either way; Skip (or the refresh finishing) continues with the previous data.
 */
@Composable
fun LaunchScreen(status: SyncStatusViewModel, onContinue: () -> Unit) {
    val snap by status.snapshot.collectAsStateWithLifecycle()
    val sources by status.sources.collectAsStateWithLifecycle()
    val settings by status.settings.collectAsStateWithLifecycle()
    var visible by remember { mutableStateOf(false) }
    val skip = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        status.start()
        // Wait for the run to begin, then give it a moment before showing anything.
        withTimeoutOrNull(300) { status.running.first { it } }
        val quick = withTimeoutOrNull(QUICK_SYNC_MS) { status.running.first { !it } }
        if (quick != null) { onContinue(); return@LaunchedEffect }
        visible = true
        status.running.first { !it }
        delay(400) // let the last row turn green
        onContinue()
    }
    LaunchedEffect(visible) { if (visible) runCatching { skip.requestFocus() } }
    BackHandler(onBack = onContinue)

    val xtream = sources.any { it.kind == SourceKind.XTREAM.name }
    Box(Modifier.fillMaxSize().background(ShashaColors.Bg)) {
        Image(painterResource(R.drawable.backdrop_aurora), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(ShashaColors.LaunchScrim))
        // Decorative rings and the dark disc (Splash.dc.html).
        Box(Modifier.align(Alignment.TopEnd).offset(110.dp, (-130).dp).size(380.dp).border(1.dp, ShashaColors.LaunchRing, CircleShape))
        Box(Modifier.align(Alignment.TopEnd).offset(60.dp, (-80).dp).size(280.dp).border(1.dp, ShashaColors.LaunchRing, CircleShape))
        Box(Modifier.align(Alignment.BottomStart).offset((-90).dp, 150.dp).size(320.dp).background(ShashaColors.Glass72, CircleShape))

        Row(
            Modifier.fillMaxSize().padding(horizontal = 80.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(70.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                Box(Modifier.size(75.dp).background(ShashaColors.Accent, RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.shasha_mark_on_accent), contentDescription = null, modifier = Modifier.size(58.5.dp))
                }
                Text(
                    buildAnnotatedString {
                        append("shasha ")
                        withStyle(SpanStyle(fontFamily = WordmarkArabicFamily, fontSize = 32.sp, color = ShashaColors.Accent, letterSpacing = 0.em)) { append("شاشة") }
                    },
                    color = ShashaColors.TextRail,
                    modifier = Modifier.semantics { contentDescription = "Shasha" },
                    style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 44.sp, letterSpacing = (-0.03).em),
                )
                Text(
                    stringResource(R.string.launch_tagline), color = ShashaColors.TextSecondary, modifier = Modifier.widthIn(max = 320.dp),
                    style = TextStyle(fontFamily = BodyFamily, fontSize = 13.sp, lineHeight = 18.85.sp),
                )
                Row(Modifier.padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Spinner()
                    Text(stringResource(R.string.launch_getting_ready), color = ShashaColors.TextRail, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp))
                }
            }

            val progressLabel = stringResource(R.string.a11y_sync_progress)
            Column(
                Modifier.width(320.dp).graphicsLayer { alpha = if (visible) 1f else 0f }.semantics { paneTitle = progressLabel },
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                LaunchRows.forEach { job ->
                    val p = snap?.get(job)
                    val ui = jobUi(p, settings?.nightlyDeadCheck ?: true)
                    val (kind, kindBg) = when (job) {
                        SyncJob.LIVE, SyncJob.VOD -> if (xtream) R.string.kind_xtream to ShashaColors.Accent else R.string.kind_m3u to ShashaColors.Warning
                        SyncJob.GUIDE -> R.string.kind_epg to ShashaColors.TextSecondary
                        SyncJob.ADDONS -> R.string.kind_addon to ShashaColors.Stremio
                        else -> R.string.kind_sport to ShashaColors.Success
                    }
                    val name = when (job) {
                        SyncJob.GUIDE -> stringResource(R.string.launch_row_guide)
                        SyncJob.SPORTS -> stringResource(R.string.launch_row_sports)
                        else -> jobTitle(job)
                    }
                    val text = when {
                        p?.state == JobState.DONE && p.failedSources.isEmpty() -> stringResource(R.string.job_done)
                        p?.state == JobState.RUNNING && job == SyncJob.GUIDE -> stringResource(R.string.launch_downloading)
                        else -> ui.status
                    }
                    Row(
                        Modifier.fillMaxWidth().background(ShashaColors.Glass66, RoundedCornerShape(9.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.width(32.dp).background(kindBg, RoundedCornerShape(4.dp)).padding(vertical = 3.5.dp), contentAlignment = Alignment.Center) {
                            Text(stringResource(kind), color = ShashaColors.Bg, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.sp, letterSpacing = .06.em))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.5.dp)) {
                            Row {
                                Text(name, color = ShashaColors.TextRail, modifier = Modifier.weight(1f), style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp))
                                Text(text, color = ui.color, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.sp))
                            }
                            Bar(ui.fill, ui.color, height = 3.dp, track = ShashaColors.White12)
                        }
                    }
                }
                Box(Modifier.align(Alignment.End).padding(top = 5.dp)) {
                    ShashaButton(
                        stringResource(R.string.launch_skip), onContinue, Modifier.focusRequester(skip),
                        padding = PaddingValues(horizontal = 13.dp, vertical = 7.dp), fontSize = 9f, radius = 6.dp,
                    )
                }
            }
        }

        Row(
            Modifier.align(Alignment.BottomCenter).padding(start = 80.dp, end = 80.dp, bottom = 32.dp).fillMaxWidth()
                .background(ShashaColors.Glass66, RoundedCornerShape(8.dp)).padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Text(stringResource(R.string.launch_tip_label), color = ShashaColors.Warning, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = .12.em))
            val key = stringResource(R.string.key_hold_ok)
            val tip = stringResource(R.string.launch_tip, key)
            Text(
                buildAnnotatedString {
                    val i = tip.indexOf(key)
                    if (i < 0) append(tip) else {
                        append(tip.substring(0, i))
                        withStyle(SpanStyle(color = ShashaColors.TextRail, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, background = ShashaColors.KeyCap)) { append(" $key ") }
                        append(tip.substring(i + key.length))
                    }
                },
                color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.5.sp),
            )
        }
    }
}

@Composable
private fun Spinner() {
    val reduce = LocalReduceMotion.current
    val angle = if (reduce) 0f else {
        val t = rememberInfiniteTransition(label = "spin")
        t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "a").value
    }
    Canvas(Modifier.size(22.dp)) {
        val w = 2.5.dp.toPx()
        drawCircle(ShashaColors.White12, radius = (size.minDimension - w) / 2, style = Stroke(w))
        drawArc(ShashaColors.Accent, angle - 90f, 90f, false, topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
    }
}
