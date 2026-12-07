package app.shasha.tv.ui.screens.vod

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.EventKind
import app.shasha.core.sports.Game
import app.shasha.core.sports.Lineup
import app.shasha.core.sports.LineupPlayer
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.StatKind
import app.shasha.core.sports.Team
import app.shasha.tv.R
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.screens.live.ChannelLogo
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors

/**
 * 04-04 Match panel, opened from a game card on Home: competition, crests and score, key events, stats as paired
 * bars and every channel that may show the game (each copy listed, with its source and quality). OK on a channel
 * plays it; the player keeps the score on screen. Back closes the panel and focus returns to the card.
 */
@Composable
fun BoxScope.GamePanel(item: GameItem, kickoff: String, paused: String?, onWatch: (GameChannel) -> Unit, onAllSports: (() -> Unit)?, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val g = item.game
    val first = remember { FocusRequester() }
    LaunchedEffect(g.id) { runCatching { first.requestFocus() } }
    // Scrim: the page behind stays visible but quiet.
    Box(Modifier.fillMaxSize().background(ShashaColors.TourScrim))
    Column(
        Modifier.align(Alignment.CenterEnd).width(298.dp).fillMaxHeight().background(ShashaColors.PanelSolid)
            .focusProperties { onExit = { cancelFocusChange() } }.focusGroup().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 48.dp /* overscan safe area */, top = 27.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Text(listOfNotNull(g.competition, g.venue).joinToString(" · "), color = ShashaColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
        Scoreline(g, kickoff)
        if (paused != null && g.status != GameStatus.FINISHED) ScoresPaused(stringResource(R.string.game_scores_paused, paused), Modifier.fillMaxWidth())
        WatchOn(item, first, onWatch, onAllSports, onClose)
        if (g.events.isNotEmpty()) Section(stringResource(R.string.game_key_events)) {
            g.events.sortedBy { it.minute }.forEach { e ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${e.minute}′", color = ShashaColors.TextMuted, style = body(8.sp, FontWeight.Bold), modifier = Modifier.width(16.dp))
                    EventMark(e.kind)
                    Text(listOf(eventLabel(e.kind), e.player).filter { it.isNotBlank() }.joinToString(" · "), color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(8.sp), modifier = Modifier.weight(1f))
                    Crest(if (e.teamId == g.away.id) g.away else g.home, 8.dp)
                }
            }
        }
        if (g.stats.isNotEmpty()) Section(stringResource(R.string.game_stats), focusable = true) {
            g.stats.forEach { s -> StatBar(statLabel(s.kind), s.home, s.away, s.homeShare, g.home, g.away, percent = s.kind == StatKind.POSSESSION) }
        }
        if (g.lineups.isNotEmpty()) Section(stringResource(R.string.game_lineups), focusable = true) {
            Lineups(g)
        }
    }
}

/**
 * Said wherever a frozen score could pass for a live one: the sports provider's requests for the day are used
 * up, so scores, minutes and events stay as they were until 00:00 UTC, which [text] gives in local time.
 */
@Composable
fun ScoresPaused(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.background(ShashaColors.WarningSoft, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 4.dp)
            .semantics { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        // Pause mark: two bars.
        Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
            repeat(2) { Box(Modifier.size(1.5.dp, 6.dp).background(ShashaColors.Warning, RoundedCornerShape(0.75.dp))) }
        }
        Text(text, color = ShashaColors.Warning, style = body(7.5.sp, FontWeight.SemiBold))
    }
}

/** The two team sheets side by side: crest and shape, the eleven with shirt numbers, the bench, the coach. */
@Composable
private fun Lineups(g: Game) {
    val home = g.lineups.firstOrNull { it.teamId == g.home.id }
    val away = g.lineups.firstOrNull { it.teamId == g.away.id }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Sheet(g.home, home, Modifier.weight(1f))
        Sheet(g.away, away, Modifier.weight(1f))
    }
}

@Composable
private fun Sheet(team: Team, sheet: Lineup?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Crest(team, 10.dp)
            Text(sheet?.formation ?: team.short, color = ShashaColors.TextPrimary, maxLines = 1, style = body(8.sp, FontWeight.Bold))
        }
        if (sheet == null) {
            Text("–", color = ShashaColors.TextMuted, style = body(7.5.sp))
            return@Column
        }
        sheet.starters.forEach { PlayerLine(it, ShashaColors.TextPrimary) }
        if (sheet.substitutes.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Text(stringResource(R.string.game_subs), color = ShashaColors.TextMuted, style = body(7.sp, FontWeight.SemiBold))
            sheet.substitutes.forEach { PlayerLine(it, ShashaColors.TextSecondary) }
        }
        sheet.coach?.let {
            Spacer(Modifier.height(2.dp))
            Text(stringResource(R.string.game_coach, it), color = ShashaColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(7.sp))
        }
    }
}

@Composable
private fun PlayerLine(p: LineupPlayer, color: androidx.compose.ui.graphics.Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(p.number?.toString().orEmpty(), color = ShashaColors.TextMuted, textAlign = TextAlign.End, style = body(7.5.sp, FontWeight.Bold), modifier = Modifier.width(11.dp))
        Text(p.name, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(7.5.sp))
    }
}

@Composable
private fun Scoreline(g: Game, kickoff: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TeamBlock(g.home, Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val score = if (g.status == GameStatus.SCHEDULED || g.homeScore == null) stringResource(R.string.game_vs) else "${g.homeScore} – ${g.awayScore ?: 0}"
            Text(score, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = if (g.status == GameStatus.SCHEDULED) 20.sp else 30.sp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (g.status == GameStatus.LIVE) PulseDot(4.dp)
                val clock = if (g.status == GameStatus.SCHEDULED) stringResource(R.string.game_starts, kickoff) else gameClock(g, kickoff)
                Text(clock, color = if (g.status == GameStatus.LIVE) ShashaColors.Live else ShashaColors.TextMuted, style = body(8.sp, FontWeight.Bold))
            }
        }
        TeamBlock(g.away, Modifier.weight(1f))
    }
}

@Composable
private fun TeamBlock(team: Team, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Crest(team, 32.dp)
        Text(team.name, color = ShashaColors.TextPrimary, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis, style = body(9.sp, FontWeight.SemiBold))
    }
}

@Composable
private fun WatchOn(item: GameItem, first: FocusRequester, onWatch: (GameChannel) -> Unit, onAllSports: (() -> Unit)?, onClose: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Kicker(stringResource(R.string.game_watch_on))
        if (item.channels.isEmpty()) {
            Text(stringResource(R.string.game_no_channels), color = ShashaColors.TextSecondary, style = body(8.sp))
            // Home sends the viewer to Sports; on Sports itself the button closes the panel (focus needs a place here).
            PanelButton(stringResource(if (onAllSports != null) R.string.game_all_sports else R.string.hint_back), Modifier.focusRequester(first), onAllSports ?: onClose)
            return@Column
        }
        // A broad broadcaster hint can match dozens of copies: six first, so events and stats stay close.
        var all by remember(item.game.id) { mutableStateOf(false) }
        val shown = if (all) item.channels else item.channels.take(FIRST_CHANNELS)
        shown.forEachIndexed { i, c -> ChannelRow(c, if (i == 0) Modifier.focusRequester(first) else Modifier) { onWatch(c) } }
        if (!all && item.channels.size > FIRST_CHANNELS) {
            val more = item.channels.size - FIRST_CHANNELS
            MoreRow(pluralStringResource(R.plurals.game_more_channels, more, more)) { all = true }
        }
        val cta = when (item.game.status) {
            GameStatus.LIVE -> stringResource(R.string.home_watch_live)
            else -> stringResource(R.string.game_tune_in)
        }
        Spacer(Modifier.height(2.dp))
        PanelButton(cta, Modifier) { onWatch(item.channels.first()) }
    }
}

@Composable
private fun ChannelRow(c: GameChannel, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(7.dp)
    val (conf, tone) = confidenceLabel(c.confidence)
    val number = c.channel.number.takeIf { it > 0 }?.let { "$it · " }.orEmpty()
    Row(
        modifier.fillMaxWidth().focusRing(interaction, 7.dp).clip(shape).background(ShashaColors.White7)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOfNotNull(c.channel.name, c.source, c.tags.joinToString(" ").ifBlank { null }, conf).joinToString(", ") }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        ChannelLogo(c.channel, 24.dp, 5.dp, 7.sp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Text(number + c.channel.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(9.sp, FontWeight.SemiBold))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                c.source?.let { Text(it, color = ShashaColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = body(7.sp), modifier = Modifier.weight(1f, fill = false)) }
                Text(conf, color = tone, maxLines = 1, style = body(7.sp))
            }
        }
        quality(c.tags)?.let {
            Text(it, color = ShashaColors.TextPrimary, style = body(7.sp, FontWeight.Bold),
                modifier = Modifier.background(ShashaColors.Control, RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 2.5.dp))
        }
    }
}

private const val FIRST_CHANNELS = 6

@Composable
private fun MoreRow(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(7.dp)
    Box(
        Modifier.fillMaxWidth().focusRing(interaction, 7.dp).clip(shape).background(ShashaColors.White7)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = ShashaColors.TextSecondary, style = body(8.sp, FontWeight.SemiBold)) }
}

/** The best quality tag the provider put in the name, as the chip shows it. */
private fun quality(tags: Set<String>): String? = listOf("8K", "4K", "FHD", "HD", "SD").firstOrNull { it in tags }

@Composable
private fun PanelButton(text: String, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier.fillMaxWidth().focusRing(interaction, 6.dp).clip(shape).background(ShashaColors.ButtonPrimaryBg)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = ShashaColors.ButtonPrimaryFg, style = body(9.5.sp, FontWeight.Bold)) }
}

@Composable
private fun Section(title: String, focusable: Boolean = false, content: @Composable () -> Unit) {
    // Stats sit below the channels; making the box focusable lets ▼ scroll it into view on a remote.
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(7.dp)
    Column(
        Modifier.fillMaxWidth().then(if (focusable) Modifier.focusRing(interaction, 7.dp).focusable(interactionSource = interaction) else Modifier)
            .clip(shape).background(ShashaColors.White7).border(0.5.dp, ShashaColors.White6, shape).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Kicker(title)
        content()
    }
}

@Composable
private fun Kicker(text: String) = Text(text.uppercase(), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 7.5.sp, letterSpacing = 0.08.em))

/** 05-05 stat line: the two numbers either side of the label, and a bar split in the teams' colours. */
@Composable
private fun StatBar(label: String, home: Int, away: Int, share: Float, h: Team, a: Team, percent: Boolean) {
    val fmt: (Int) -> String = { if (percent) "$it%" else "$it" }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(fmt(home), color = ShashaColors.TextPrimary, style = body(8.sp, FontWeight.Bold), modifier = Modifier.width(24.dp))
            Text(label, color = ShashaColors.TextSecondary, textAlign = TextAlign.Center, style = body(7.5.sp), modifier = Modifier.weight(1f))
            Text(fmt(away), color = ShashaColors.TextPrimary, textAlign = TextAlign.End, style = body(8.sp, FontWeight.Bold), modifier = Modifier.width(24.dp))
        }
        Row(Modifier.fillMaxWidth().height(3.dp), horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
            Box(Modifier.weight(share.coerceIn(0.02f, 0.98f)).fillMaxHeight().clip(RoundedCornerShape(1.5.dp)).background(h.tone()))
            Box(Modifier.weight((1f - share).coerceIn(0.02f, 0.98f)).fillMaxHeight().clip(RoundedCornerShape(1.5.dp)).background(a.tone()))
        }
    }
}

@Composable
private fun EventMark(kind: EventKind) {
    val tone = when (kind) {
        EventKind.GOAL -> ShashaColors.TextPrimary
        EventKind.YELLOW_CARD -> ShashaColors.Warning
        EventKind.RED_CARD -> ShashaColors.DangerFg
        EventKind.SUBSTITUTION -> ShashaColors.Success
    }
    val shape = if (kind == EventKind.GOAL || kind == EventKind.SUBSTITUTION) RoundedCornerShape(50) else RoundedCornerShape(1.dp)
    Box(Modifier.width(if (kind == EventKind.YELLOW_CARD || kind == EventKind.RED_CARD) 4.dp else 5.dp).height(5.dp).background(tone, shape))
}

@Composable
private fun eventLabel(kind: EventKind): String = stringResource(
    when (kind) {
        EventKind.GOAL -> R.string.game_event_goal
        EventKind.YELLOW_CARD -> R.string.game_event_yellow
        EventKind.RED_CARD -> R.string.game_event_red
        EventKind.SUBSTITUTION -> R.string.game_event_sub
    },
)

@Composable
fun statLabel(kind: StatKind): String = stringResource(
    when (kind) {
        StatKind.POSSESSION -> R.string.game_stat_possession
        StatKind.SHOTS -> R.string.game_stat_shots
        StatKind.ON_TARGET -> R.string.game_stat_on_target
        StatKind.CORNERS -> R.string.game_stat_corners
        StatKind.FOULS -> R.string.game_stat_fouls
        StatKind.YELLOW_CARDS -> R.string.game_stat_yellow
    },
)

private fun body(size: androidx.compose.ui.unit.TextUnit, weight: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = BodyFamily, fontWeight = weight, fontSize = size)
