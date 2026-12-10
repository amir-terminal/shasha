package app.shasha.tv.ui.screens.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.EventSkin
import app.shasha.core.sports.Follows
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.Team
import app.shasha.tv.R
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import kotlinx.coroutines.delay

/*
 * 3.3 Home · Big Saturday, the clash hero (HomeTonight.dc.html, slide "clash", design px ÷ 2): two of the
 * profile's teams play at the same time. Left: kicker, "Big Saturday", what clashes, what else is on tonight,
 * Watch both in Multiview / Only <team> / Pin <team>, and the pin rule. Right: the two games as tiles; OK on a
 * tile moves the sound there (the AUDIO badge), and Multiview opens with that tile's sound on.
 */

/** The team the profile follows in this game (the home side when it follows both or neither). */
private fun GameItem.mine(follows: Follows): Team =
    listOf(game.home, game.away).firstOrNull { it.id in follows.teams } ?: game.home

@Composable
fun ClashHero(
    slide: HeroSlide,
    others: List<HeroSlide>,
    follows: Follows,
    time: (Long) -> String,
    mainButton: FocusRequester,
    onMultiview: (audio: Int) -> Unit,
    onOnly: () -> Unit,
    onPin: (teamId: String?) -> Unit,
    onNext: (() -> Unit)?,
) {
    val first = slide.item
    val second = slide.partner ?: return
    val games = listOf(first, second)
    var audio by remember(slide.id) { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(slide.id) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    val vs = stringResource(R.string.game_vs)
    fun title(i: GameItem) = i.game.home.name + " " + vs + " " + i.game.away.name

    val pinButton = remember { FocusRequester() }
    val tiles = remember { List(2) { FocusRequester() } }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(top = 75.dp).width(430.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.mn_kicker_clash, time(first.game.kickoffMs)).uppercase(), color = ShashaColors.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.12.em),
                modifier = Modifier.background(ShashaColors.ClashSoft, RoundedCornerShape(50)).border(0.5.dp, ShashaColors.ClashLine, RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 3.5.dp))
            val locale = LocalConfiguration.current.locales[0]
            val day = java.time.Instant.ofEpochMilli(first.game.kickoffMs).atZone(java.time.ZoneId.systemDefault()).dayOfWeek
                .getDisplayName(java.time.format.TextStyle.FULL, locale)
            Text(stringResource(R.string.clash_title, day), color = ShashaColors.TextPrimary, maxLines = 1,
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 42.sp, letterSpacing = (-0.03).em))
            val together = kotlin.math.abs(first.game.kickoffMs - second.game.kickoffMs) < 60_000L
            Text(stringResource(if (together) R.string.clash_body_together else R.string.clash_body_overlap, title(first), title(second)),
                color = ShashaColors.ClashBody, maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = BodyFamily, fontSize = 11.sp, lineHeight = 16.sp), modifier = Modifier.widthIn(max = 390.dp))
            // What else is on tonight: the other slides, live first, two at most.
            val also = others.sortedByDescending { it.item.game.status == GameStatus.LIVE }.take(2).map { o ->
                val g = o.item.game
                val name = if (o.skin == EventSkin.FIGHT_NIGHT) g.competition else o.item.mine(follows).name
                if (g.status == GameStatus.LIVE) stringResource(R.string.clash_also_live, name) else stringResource(R.string.clash_also_at, name, time(g.kickoffMs))
            }
            Row(Modifier.height(17.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                also.forEach { f ->
                    Text(f, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp),
                        modifier = Modifier.background(ShashaColors.MatchFact, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 3.5.dp))
                }
            }
        }
        Column(Modifier.padding(top = HERO_BUTTONS_TOP), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                HomePlay(stringResource(R.string.clash_multiview), { onMultiview(audio) }, Modifier.focusRequester(mainButton), icon = PillIcon.Multiview)
                val team = first.mine(follows)
                HomeSecondary(stringResource(R.string.clash_only, team.name), onOnly)
                // Pinned already: the button takes the pin off instead.
                val pinned = follows.pinnedTeam == team.id
                HomeSecondary(stringResource(if (pinned) R.string.clash_unpin else R.string.clash_pin, team.name), { onPin(if (pinned) null else team.id) },
                    Modifier.focusRequester(pinButton).focusProperties { end = tiles[0] })
            }
            Text(stringResource(R.string.clash_note), color = ShashaColors.ClashMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
        }
        val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) Key.DirectionRight else Key.DirectionLeft
        Row(Modifier.padding(start = 467.dp, top = 95.dp), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            games.forEachIndexed { i, g ->
                GameTile(g, on = audio == i, follows = follows,
                    modifier = Modifier.focusRequester(tiles[i])
                        .focusProperties { down = mainButton; if (i == 0) start = pinButton }
                        .onPreviewKeyEvent { e ->
                            // ▶ past the second tile turns to the next slide, as from the last button of the other heroes.
                            if (i == 1 && onNext != null && e.type == KeyEventType.KeyDown && e.key == forward) { onNext(); true } else false
                        },
                    onClick = { audio = i })
            }
        }
        Row(Modifier.padding(start = 467.dp, top = 235.dp).width(341.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val toGo = (minOf(first.game.kickoffMs, second.game.kickoffMs) - now).coerceAtLeast(0)
            val style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp)
            Text(if (toGo > 0) stringResource(R.string.clash_kickoff_both, inWords(toGo)) else "", color = ShashaColors.MatchSub, style = style)
            Text(stringResource(R.string.clash_sound_hint), color = ShashaColors.MatchSub, style = style)
        }
    }
}

/** One game of the clash (330×186 px): crests facing each other (the score once it's on), AUDIO on the tile with the sound. */
@Composable
private fun GameTile(item: GameItem, on: Boolean, follows: Follows, modifier: Modifier, onClick: () -> Unit) {
    val g = item.game
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(8.dp)
    val vs = stringResource(R.string.game_vs)
    val name = g.home.name + " " + vs + " " + g.away.name
    val sound = stringResource(R.string.clash_audio_desc)
    Column(Modifier.width(165.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            modifier.size(165.dp, 93.dp)
                .semantics { contentDescription = if (on) "$name, $sound" else name; selected = on }
                .focusRing(interaction, 8.dp)
                .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
                .background(Brush.linearGradient(listOf(ShashaColors.ClashTileTop, ShashaColors.ClashTileBottom)), shape)
                .border(if (on) 1.5.dp else 0.5.dp, if (on) ShashaColors.Accent else ShashaColors.ClashTileLine, shape),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                Crest(g.home, 39.dp)
                val live = g.status != GameStatus.SCHEDULED && g.homeScore != null
                Text(if (live) "${g.homeScore} – ${g.awayScore}" else vs, color = if (live) ShashaColors.TextPrimary else ShashaColors.ClashVs,
                    style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp))
                Crest(g.away, 39.dp)
            }
            if (on) {
                Text(stringResource(R.string.clash_audio), color = ShashaColors.ClashOnAccent,
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.sp),
                    modifier = Modifier.align(Alignment.TopStart).padding(5.dp).background(ShashaColors.Accent, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 1.5.dp))
            }
        }
        Text(name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 8.sp))
        val league = g.competitionId?.let { FollowCatalog.byId(it)?.name } ?: g.competition
        Text(listOfNotNull(league, item.best?.channel?.name).joinToString(" · "), color = ShashaColors.ClashMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp))
    }
}
