package app.shasha.tv.ui.screens.player.match

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameEvent
import app.shasha.core.sports.GameStatus
import app.shasha.tv.R
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintBar
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.screens.player.MatchTable
import app.shasha.tv.ui.screens.vod.Crest
import app.shasha.tv.ui.screens.vod.tone
import app.shasha.tv.ui.theme.LocalReduceMotion
import app.shasha.tv.ui.theme.ShashaColors

/** The strip's tabs (10.7), in board order. */
enum class StripTab { STATS, LINEUPS, MOMENTS, TABLE }

/**
 * Live match strip (10.7) over the playing video: the score pill top left, the channel top right, and a panel
 * with Live stats (the game so far, stats, your other games), Line-ups, Key moments (Jump to it through
 * catch-up) and Table. ◀▶ change tab, ▲ or Back hide it, ▼ goes into Key moments, OK plays / pauses.
 */
@Composable
fun MatchStrip(
    g: Game,
    others: List<Game>,
    table: MatchTable,
    channelLine: String,
    canJump: Boolean,
    time: (Long) -> String,
    onTable: () -> Unit,
    onJump: (GameEvent) -> Unit,
    onPlayPause: () -> Unit,
    onClose: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabFocus = remember { StripTab.entries.map { FocusRequester() } }
    val firstMoment = remember { FocusRequester() }
    val still = LocalReduceMotion.current
    val enter = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        runCatching { tabFocus[tab].requestFocus() }
        if (!still) enter.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(tab) { if (StripTab.entries[tab] == StripTab.TABLE) onTable() }
    BackHandler(onBack = onClose)
    val px = with(LocalDensity.current) { 1.dp.toPx() }

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = enter.value }) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to ShashaColors.MatchShadeTop, .18f to Color.Transparent, .48f to Color.Transparent,
                    .66f to ShashaColors.MatchShadeBottom, 1f to ShashaColors.MatchShadeEnd,
                ),
            ),
        )
        ScorePill(g, Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 27.dp))
        Text(
            channelLine,
            Modifier.align(Alignment.TopEnd).padding(end = 48.dp, top = 30.dp)
                .background(ShashaColors.MatchPillSoft, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 4.5.dp),
            maxLines = 1, style = body(7.5.sp, color = ShashaColors.TextRail),
        )
        Column(
            Modifier.align(Alignment.BottomCenter).padding(start = 48.dp, end = 48.dp, bottom = 48.dp).fillMaxWidth().height(190.dp)
                .graphicsLayer { translationY = (1f - enter.value) * 40 * px }
                .background(ShashaColors.MatchStrip, RoundedCornerShape(13.dp))
                .border(0.5.dp, ShashaColors.MatchLine, RoundedCornerShape(13.dp))
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionUp -> { onClose(); true }
                            Key.DirectionDown -> {
                                if (StripTab.entries[tab] == StripTab.MOMENTS && canJump) runCatching { firstMoment.requestFocus() }
                                true
                            }
                            else -> false
                        }
                    },
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StripTab.entries.forEachIndexed { i, t ->
                        TabPill(tabLabel(t), i == tab, Modifier.focusRequester(tabFocus[i]).onFocusChanged { if (it.isFocused) tab = i }, onPlayPause)
                    }
                }
                Box(Modifier.weight(1f))
                Text(stringResource(R.string.ms_top_hint), maxLines = 1, style = body(7.5.sp, color = ShashaColors.MatchHint))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (StripTab.entries[tab]) {
                    StripTab.STATS -> Row(horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                        SoFar(g, Modifier.weight(1.25f))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Kicker(stringResource(R.string.ms_stats_title, g.home.short, g.away.short))
                            StatRows(g, max = 5, gap = 5.dp, numberSize = 8.sp, labelSize = 7.5.sp, bar = 3.dp)
                        }
                        Others(others, time, Modifier.weight(.8f))
                    }
                    StripTab.LINEUPS -> LineupColumns(g, columns = 4, chipText = 7.5.sp)
                    StripTab.MOMENTS -> MomentRows(
                        g, canJump, stringResource(R.string.ms_jump), firstMoment, max = 5,
                        minuteSize = 10.sp, textSize = 8.5.sp, onJump = onJump,
                    )
                    StripTab.TABLE -> Row(horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                        Box(Modifier.weight(2.05f)) { TableRows(table, g) }
                        Others(others, time, Modifier.weight(.8f))
                    }
                }
            }
        }
        HintBar(
            listOf(
                Hint(HintKey.Ok, stringResource(R.string.ms_hint_play)),
                Hint(HintKey.Back, stringResource(R.string.ms_hint_close)),
                Hint(HintKey.Colour(ColorKey.Blue), stringResource(R.string.ms_hint_multiview)),
                Hint(HintKey.Pill("Hold OK"), stringResource(R.string.ms_hint_options)),
            ),
            Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        )
    }
}

@Composable
private fun tabLabel(t: StripTab) = stringResource(
    when (t) {
        StripTab.STATS -> R.string.ms_tab_stats
        StripTab.LINEUPS -> R.string.ms_tab_lineups
        StripTab.MOMENTS -> R.string.ms_tab_moments
        StripTab.TABLE -> R.string.ms_tab_table
    },
)

@Composable
private fun TabPill(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Text(
        text,
        modifier.focusRing(interaction, cornerRadius = 99.dp)
            .clickable(interaction, null, role = Role.Tab, onClick = onClick)
            .background(if (selected) ShashaColors.MatchTabOn else ShashaColors.MatchTabOff, RoundedCornerShape(99.dp))
            .padding(horizontal = 8.dp, vertical = 4.5.dp),
        maxLines = 1,
        style = body(8.5.sp, FontWeight.SemiBold, if (selected) ShashaColors.MatchTabOnText else if (focused) ShashaColors.TextPrimary else ShashaColors.MatchTabOffText),
    )
}

/** Top left while the strip shows: crests, short names, the score, the clock and LIVE. */
@Composable
private fun ScorePill(g: Game, modifier: Modifier) {
    Row(
        modifier.background(ShashaColors.MatchPill, RoundedCornerShape(7.dp)).border(0.5.dp, ShashaColors.MatchLine, RoundedCornerShape(7.dp))
            .padding(horizontal = 9.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Crest(g.home, 15.dp)
        Text(g.home.short, style = body(10.sp, FontWeight.Bold))
        Text("${g.homeScore ?: 0}–${g.awayScore ?: 0}", Modifier.padding(horizontal = 3.dp), style = display(15.sp))
        Text(g.away.short, style = body(10.sp, FontWeight.Bold))
        Crest(g.away, 15.dp)
        Box(Modifier.width(0.5.dp).height(14.dp).background(ShashaColors.MatchAxis))
        Text(clockText(g), style = display(11.sp, FontWeight.SemiBold, ShashaColors.MatchClock))
        if (g.status == GameStatus.LIVE) {
            Text(
                stringResource(R.string.ms_live),
                Modifier.background(ShashaColors.MatchLive, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 1.5.dp),
                style = body(6.5.sp, FontWeight.Bold, ShashaColors.MatchBadgeText),
            )
        }
    }
}

/** "Your other games": the profile's other followed games today, with the minute, FT or kick-off time. */
@Composable
private fun Others(others: List<Game>, time: (Long) -> String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Kicker(stringResource(R.string.ms_others))
        if (others.isEmpty()) { Empty(stringResource(R.string.ms_others_none)); return@Column }
        others.take(4).forEach { o ->
            Row(
                Modifier.fillMaxWidth().background(ShashaColors.MatchRow, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(2.5.dp).height(15.dp).background(lighten(o.home.tone()), RoundedCornerShape(1.5.dp)))
                val line = if (o.status == GameStatus.SCHEDULED) "${o.home.name} – ${o.away.name}" else "${o.home.name} ${o.homeScore ?: 0}–${o.awayScore ?: 0} ${o.away.name}"
                Text(line, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.sp, FontWeight.SemiBold))
                Text(if (o.status == GameStatus.SCHEDULED) time(o.kickoffMs) else clockText(o), maxLines = 1, style = body(6.5.sp, color = ShashaColors.MatchKicker))
            }
        }
    }
}
