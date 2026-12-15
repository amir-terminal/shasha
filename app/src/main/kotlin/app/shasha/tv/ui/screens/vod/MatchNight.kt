package app.shasha.tv.ui.screens.vod

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.EventMood
import app.shasha.core.sports.EventSkin
import app.shasha.core.sports.FollowCatalog
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.GameTag
import app.shasha.core.sports.HeroReason
import app.shasha.tv.R
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.delay

/*
 * 10.1 Home · Tonight for you (HomeTonight.dc.html, design px ÷ 2): slide tabs at the top, the Match night hero
 * for a game that hasn't started (kicker with why it's yours, big title, kick-off, facts, Watch on <channel>,
 * crests facing each other with a countdown), on a night stadium. Live games keep the score hero (GameHero).
 */

/** Where every game slide puts its buttons, so they don't move when the carousel turns (528 px). */
internal val HERO_BUTTONS_TOP = 264.dp

/** The game hero's height on every slide, so the first row stays put too: its header at 676 px as on the board, room for the 103 dp game cards above the hint bar. */
internal val GAME_HERO_HEIGHT = 338.dp

/** The colour of a slide's tab and kicker: gold for football, blue for a clash, orange for a fight. */
fun HeroSlide.tint(): Color = when {
    games != null -> ShashaColors.Games
    reason == HeroReason.Clash -> ShashaColors.Accent
    skin == EventSkin.FIGHT_NIGHT -> ShashaColors.SportMma
    else -> ShashaColors.Gold
}

internal fun HeroSlide.soft(): Pair<Color, Color> = when {
    reason == HeroReason.Clash -> ShashaColors.ClashSoft to ShashaColors.ClashLine
    skin == EventSkin.FIGHT_NIGHT -> ShashaColors.FightSoft to ShashaColors.FightLine
    else -> ShashaColors.GoldSoft to ShashaColors.GoldLine
}

/** A game that hasn't kicked off yet gets the Match night hero; live and finished ones keep the score hero. */
fun HeroSlide.matchNight() = item.game.status == GameStatus.SCHEDULED

/** "La Liga" from the catalog when it knows the league, else the provider's "Spain · La Liga". */
private fun Game.leagueName() = competitionId?.let { FollowCatalog.byId(it)?.name } ?: competition

/**
 * Slide tabs (header of 10.1): kicker and title per slide, the shown one outlined in its colour with the carousel's
 * progress under it. Focusing a tab shows its slide, so ◀ ▶ along the tabs switches the hero.
 */
@Composable
fun SlideTabs(slides: List<HeroSlide>, index: Int, time: (Long) -> String, turnMs: Long, running: Boolean, onPick: (Int) -> Unit, onFocused: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val selected = stringResource(R.string.a11y_selected)
    Row(modifier.onFocusChanged { onFocused(it.hasFocus) }, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        slides.forEachIndexed { i, s ->
            val on = i == index
            val interaction = remember { MutableInteractionSource() }
            val g = s.item.game
            val kicker = when {
                s.games != null -> stringResource(R.string.gm_tab, s.games.day).uppercase()
                s.reason == HeroReason.Clash -> stringResource(R.string.mn_tab_clash, time(g.kickoffMs))
                g.status == GameStatus.LIVE -> listOfNotNull(stringResource(R.string.home_game_live), g.clock).joinToString(" ")
                else -> stringResource(sportName(g.sport)).uppercase() + " · " + time(g.kickoffMs)
            }
            val title = if (s.games != null) stringResource(R.string.gm_title) else g.rivalry?.takeIf { s.partner == null }?.let { stringResource(it.label()) } ?: s.partner?.let { p -> g.home.name + " + " + p.game.home.name } ?: (g.home.name + " " + stringResource(R.string.game_vs) + " " + g.away.name)
            Box(
                Modifier
                    .weight(1f, fill = false) // more tabs than the header holds at full width: each one shrinks
                    .onFocusChanged { if (it.isFocused && !on) onPick(i) }
                    .focusRing(interaction, 7.dp)
                    .alpha(if (on) 1f else .75f)
                    .background(if (on) ShashaColors.SlideTabOn else ShashaColors.SlideTabOff, RoundedCornerShape(7.dp))
                    .border(0.5.dp, if (on) s.tint() else ShashaColors.White10, RoundedCornerShape(7.dp))
                    .clickable(interaction, indication = null, role = Role.Tab) { onPick(i) }
                    .semantics(mergeDescendants = true) { if (on) stateDescription = selected }
                    .widthIn(min = 110.dp, max = 170.dp),
            ) {
                Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 5.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(kicker, color = s.tint(), maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = 0.12.em))
                    Text(title, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
                }
                TabProgress(on, s.tint(), turnMs, running, Modifier.align(Alignment.BottomStart).padding(start = 8.dp, end = 8.dp, bottom = 3.5.dp))
            }
        }
    }
}

/** The 3 px line under a tab: fills over one carousel turn on the shown slide; full when the carousel is still. */
@Composable
private fun TabProgress(on: Boolean, tint: Color, turnMs: Long, running: Boolean, modifier: Modifier) {
    val share = remember { Animatable(0f) }
    LaunchedEffect(on, running) {
        share.snapTo(if (on && !running) 1f else 0f)
        if (on && running) share.animateTo(1f, tween(turnMs.toInt(), easing = LinearEasing))
    }
    Box(modifier.fillMaxWidth().height(1.5.dp).background(ShashaColors.White14, RoundedCornerShape(1.dp))) {
        if (on) Box(Modifier.fillMaxWidth(share.value).height(1.5.dp).background(tint, RoundedCornerShape(1.dp)))
    }
}

/**
 * Match night hero for a game that hasn't started. [onWatch] plays the best channel, [onMore] opens the game panel
 * (all channels, line-ups), [onPartner] watches the clashing game, [onNext] moves to the next slide when ▶ is
 * pressed on the last button.
 */
@Composable
fun MatchNightHero(
    slide: HeroSlide, time: (Long) -> String, mainButton: FocusRequester,
    onWatch: () -> Unit, onMore: () -> Unit, onPartner: () -> Unit, onNext: (() -> Unit)?,
) {
    val item = slide.item
    val g = item.game
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(g.id) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    val toGo = (g.kickoffMs - now).coerceAtLeast(0)
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(top = 75.dp).width(430.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val (soft, line) = slide.soft()
                Text(kicker(slide, time).uppercase(), color = slide.tint(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.12.em),
                    modifier = Modifier.background(soft, RoundedCornerShape(50)).border(0.5.dp, line, RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 3.5.dp).widthIn(max = 300.dp))
                val day = FollowCatalog.matchday(g.round)?.let { stringResource(R.string.mn_matchday, it) }
                Text(listOfNotNull(g.leagueName(), day).joinToString(" · "), color = ShashaColors.MatchSub, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
            }
            val vs = stringResource(R.string.game_vs)
            val named = g.rivalry
            if (named != null) {
                // A famous fixture: its name large ("El Clásico"), the teams under it (the board's layout).
                Box(Modifier.heightIn(min = 100.dp), contentAlignment = Alignment.CenterStart) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val name = stringResource(named.label())
                        Text(name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = if (name.length > 16) 40.sp else 52.sp, letterSpacing = (-0.03).em))
                        Text(buildAnnotatedString {
                            append(g.home.name); append(" ")
                            withStyle(SpanStyle(color = ShashaColors.MatchVs, fontWeight = FontWeight.Medium)) { append(vs) }
                            append(" "); append(g.away.name)
                        }, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp))
                    }
                }
            } else {
            val long = g.home.name.length + g.away.name.length > 22
            // A fixed box: a one-line and a two-line title take the same room, so nothing under them moves.
            Box(Modifier.heightIn(min = 100.dp), contentAlignment = Alignment.CenterStart) {
            Text(
                buildAnnotatedString {
                    append(g.home.name); append(" ")
                    withStyle(SpanStyle(color = ShashaColors.MatchVs, fontWeight = FontWeight.Medium)) { append(vs) }
                    append(" "); append(g.away.name)
                },
                color = ShashaColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = if (long) 38.sp else 52.sp, lineHeight = if (long) 38.sp else 48.sp, letterSpacing = (-0.03).em,
                    // Without trimming, the font's own top and bottom room pushed a second line out of the box ("Arsenal vs Real …").
                    lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both)),
            )
            }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(time(g.kickoffMs), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp))
                    Text(stringResource(R.string.mn_kickoff, inWords(toGo)), color = ShashaColors.MatchSub, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
                }
                g.venue?.let { Text(it, color = ShashaColors.MatchSub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp)) }
            }
            val facts = facts(g)
            // The chips' line keeps its height when a game has none.
            Row(Modifier.height(17.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                facts.forEach { f ->
                    Text(f, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp),
                        modifier = Modifier.background(ShashaColors.MatchFact, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 3.5.dp))
                }
            }
        }
        Box(Modifier.padding(top = HERO_BUTTONS_TOP)) { Buttons(slide, mainButton, onWatch, onMore, onPartner, onNext) }
        FaceOff(g, toGo, Modifier.padding(start = 472.dp, top = 85.dp).width(350.dp))
    }
}

@Composable
private fun Buttons(slide: HeroSlide, mainButton: FocusRequester, onWatch: () -> Unit, onMore: () -> Unit, onPartner: () -> Unit, onNext: (() -> Unit)?) {
    val item = slide.item
    val best = item.best
    val more = item.channels.size - 1
    val partner = slide.partner
    var lastFocused by remember { mutableStateOf(false) }
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) Key.DirectionRight else Key.DirectionLeft
    Row(
        Modifier.onPreviewKeyEvent { e ->
            if (onNext != null && lastFocused && e.type == KeyEventType.KeyDown && e.key == forward) { onNext(); true } else false
        },
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val labels = listOfNotNull(
            if (more > 0) pluralStringResource(R.plurals.home_more_channels, more, more) else stringResource(R.string.home_match_centre),
            partner?.let { p -> stringResource(R.string.mn_watch_partner, p.game.home.name + " " + stringResource(R.string.game_vs) + " " + p.game.away.name) },
        )
        HomePlay(
            best?.let { stringResource(R.string.mn_watch_on, it.channel.name) } ?: stringResource(R.string.home_match_centre),
            if (best != null) onWatch else onMore,
            Modifier.focusRequester(mainButton),
        )
        labels.forEachIndexed { i, label ->
            val last = i == labels.lastIndex
            HomeSecondary(label, if (i == 0) onMore else onPartner, Modifier.onFocusChanged { if (last) lastFocused = it.isFocused })
        }
    }
}

/** The kicker: why this game leads ("Tonight for you · both your teams"). */
@Composable
internal fun kicker(slide: HeroSlide, time: (Long) -> String): String {
    val g = slide.item.game
    val why = when (val r = slide.reason) {
        HeroReason.BothTeams -> stringResource(R.string.mn_why_both)
        is HeroReason.YourTeam -> stringResource(R.string.mn_why_follow, r.team.name)
        is HeroReason.League -> stringResource(R.string.mn_why_follow, FollowCatalog.byId(r.competitionId)?.name ?: g.competition)
        HeroReason.BigGame -> stringResource(R.string.mn_why_big)
        HeroReason.Clash -> return stringResource(R.string.mn_kicker_clash, time(g.kickoffMs))
        null -> null
    }
    return listOfNotNull(stringResource(R.string.mn_tonight), why).joinToString(" · ")
}

/** "in 14 min", "in 2 h 5 min", "now". */
@Composable
internal fun inWords(ms: Long): String {
    val min = ((ms + 59_999) / 60_000).toInt()
    return when {
        min <= 0 -> stringResource(R.string.mn_now)
        min < 60 -> pluralStringResource(R.plurals.mn_in_min, min, min)
        else -> stringResource(R.string.mn_in_hours, min / 60, min % 60)
    }
}

/** Fact chips: what makes it big, points apart, line-ups. No form or head-to-head: the feed doesn't give them. */
@Composable
private fun facts(g: Game): List<String> = buildList {
    // "1st vs 2nd · 2 pts apart": positions when both are known, the points between them near the top.
    val ordinal = androidx.compose.ui.res.booleanResource(R.bool.tm_rank_ordinal)
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    fun place(n: Int) = if (ordinal) runCatching { android.icu.text.MessageFormat("{0,ordinal}", locale).format(arrayOf<Any>(n)) }.getOrDefault(n.toString()) else n.toString()
    val hs = g.homeSpot
    val aw = g.awaySpot
    if (hs != null && aw != null && app.shasha.core.sports.BigGames.topClash(hs, aw)) {
        val ranks = stringResource(R.string.mn_ranks, place(hs.rank), place(aw.rank))
        val gap = g.tableGap?.let { if (it == 0) stringResource(R.string.mn_level) else pluralStringResource(R.plurals.mn_points_apart, it, it) }
        add(listOfNotNull(ranks, gap).joinToString(" · "))
    }
    g.headToHead?.takeIf { it.games > 0 }?.let { h ->
        add(stringResource(R.string.mn_h2h, h.games, g.home.short.ifBlank { g.home.name }, h.homeWins, h.draws, g.away.short.ifBlank { g.away.name }, h.awayWins))
    }
    // A named fixture says it in its title: no "Derby" chip as well.
    g.tags.filter { !(it == GameTag.DERBY && g.rivalry != null) }.forEach { t ->
        add(stringResource(when (t) {
            GameTag.FINAL -> R.string.mn_tag_final
            GameTag.KNOCKOUT -> R.string.mn_tag_knockout
            GameTag.DERBY -> R.string.mn_tag_derby
            GameTag.TITLE_FIGHT -> R.string.mn_tag_title
        }))
    }
    if (hs == null || aw == null) g.tableGap?.let { add(if (it == 0) stringResource(R.string.mn_level) else pluralStringResource(R.plurals.mn_points_apart, it, it)) }
    if (g.lineups.isNotEmpty()) add(stringResource(R.string.mn_lineups_out))
}

/** Crests facing each other (200×224 px) with names, VS and the countdown under it in the last hour. */
@Composable
private fun FaceOff(g: Game, toGo: Long, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Side(g.home, g.homeForm)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.mn_vs), color = ShashaColors.MatchSub, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp))
            if (toGo in 1 until 60 * 60_000L) {
                val s = toGo / 1000
                Text(stringResource(R.string.mn_countdown, "%02d:%02d".format(java.util.Locale.ROOT, s / 60, s % 60)), color = ShashaColors.MatchVs,
                    style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp, letterSpacing = 0.14.em))
            }
        }
        Side(g.away, g.awayForm)
    }
}

@Composable
private fun Side(team: app.shasha.core.sports.Team, form: String?) {
    Column(Modifier.width(120.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Crest(team, 100.dp)
        Text(team.name, color = ShashaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp))
        // Last five, oldest first: "W W D W W".
        if (!form.isNullOrBlank()) {
            val w = stringResource(R.string.form_w); val d = stringResource(R.string.form_d); val l = stringResource(R.string.form_l)
            Text(form.map { when (it) { 'W' -> w; 'D' -> d; else -> l } }.joinToString(" "), color = ShashaColors.MatchSub, maxLines = 1,
                style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
        }
    }
}

/**
 * The Match night backdrop: the placeholder stadium, desaturated and darkened, under a night-blue fade with a few
 * stars, two floodlight beams and a glow (gold for a final). Full-bleed, so it ignores the safe area.
 */
@Composable
fun MatchNightScene(mood: EventMood, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val filter = remember {
        val m = ColorMatrix().apply { setToSaturation(.55f) }
        m.timesAssign(ColorMatrix(floatArrayOf(.75f, 0f, 0f, 0f, 0f, 0f, .75f, 0f, 0f, 0f, 0f, 0f, .75f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
        ColorFilter.colorMatrix(m)
    }
    Box(modifier) {
        AsyncImage(
            model = remember { ImageRequest.Builder(context).data(R.drawable.backdrop_stadium).size(960, 540).build() },
            contentDescription = null, contentScale = ContentScale.Crop, colorFilter = filter, modifier = Modifier.fillMaxSize(),
        )
        val glow = if (mood == EventMood.FINAL_GOLD) ShashaColors.MatchGoldGlow else ShashaColors.MatchGlow
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(0f to ShashaColors.MatchNight0, .45f to ShashaColors.MatchNight1, .62f to ShashaColors.MatchNight2, 1f to ShashaColors.Bg))
            STARS.forEach { (x, y, r) -> drawCircle(ShashaColors.MatchStar.copy(alpha = .75f), r * w / 1920f, Offset(x * w, y * h)) }
            beam(w * 1180 / 1920, -h * 200 / 1080, w * 220 / 1920, h * 1100 / 1080, 24f)
            beam(w * 1560 / 1920, -h * 200 / 1080, w * 180 / 1920, h * 1000 / 1080, -18f, .8f)
            val c = Offset(w * 1450 / 1920, h * 230 / 1080)
            drawCircle(Brush.radialGradient(listOf(glow, Color.Transparent), c, w * 450 / 1920), w * 450 / 1920, c)
        }
    }
}

/** A floodlight beam: a soft vertical fade, wide in the middle and gone at the edges, turned by [deg]. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.beam(x: Float, y: Float, w: Float, h: Float, deg: Float, strength: Float = 1f) {
    rotate(deg, Offset(x + w / 2, y)) {
        val top = ShashaColors.MatchBeam.copy(alpha = ShashaColors.MatchBeam.alpha * strength)
        drawRect(Brush.verticalGradient(listOf(top, Color.Transparent), startY = y, endY = y + h * .75f), Offset(x + w * .3f, y), Size(w * .4f, h))
        drawRect(Brush.verticalGradient(listOf(top.copy(alpha = top.alpha * .5f), Color.Transparent), startY = y, endY = y + h * .6f), Offset(x, y), Size(w, h))
    }
}

/** Stars of the design: x and y as shares of the screen, radius in design px. */
private val STARS = listOf(
    Triple(.12f, .18f * .6f, 1.6f), Triple(.28f, .08f * .6f, 1.2f), Triple(.46f, .22f * .6f, 1.4f), Triple(.63f, .12f * .6f, 1f),
    Triple(.78f, .06f * .6f, 1.6f), Triple(.88f, .26f * .6f, 1.2f), Triple(.36f, .32f * .6f, 1f), Triple(.70f, .34f * .6f, 1.3f),
)
