package app.shasha.tv.ui.screens.vod

import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.Text
import app.shasha.core.model.VodType
import app.shasha.core.service.HeroKind
import app.shasha.core.service.HomeChapter
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.tv.R
import app.shasha.tv.data.ContinueItem
import app.shasha.tv.data.LibraryItem
import app.shasha.tv.data.TitleDetails
import app.shasha.tv.data.TitleRef
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.platform.RemoteAction
import app.shasha.tv.playback.PlayStatus
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.MenuShell
import app.shasha.tv.ui.components.PlaceholderArt
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.SportScene
import app.shasha.tv.ui.components.VodArt
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.screens.live.ChannelLogo
import app.shasha.tv.ui.screens.live.rememberTimeFormat
import app.shasha.tv.ui.screens.profiles.ClockText
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.LocalReduceMotion
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.Tokens
import java.time.LocalTime

/** What the title hero shows: a title in progress, or a recently added one when nothing is. */
private data class HeroItem(val ref: TitleRef, val title: String, val backdrop: String?, val poster: String?, val cont: ContinueItem?)

private fun ContinueItem.hero() = HeroItem(ref, progress.title, progress.backdrop, progress.poster, this)
private fun LibraryItem.hero() = HeroItem(ref, title, backdrop, poster, null)

/** What the page takes its colour from once focus leaves the hero: the focused card's art. */
private data class Ambient(val key: String, val image: String?)

/** Focused rows sit about a third of the way down, so the row title and the next row's top stay in view. */
@OptIn(ExperimentalFoundationApi::class)
private val PivotSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val pivot = containerSize * 0.3f
        // Fully visible and starting in the upper half (the hero's buttons, the first row): stay put, so the
        // page never jumps on first focus. Anything lower, or cut off, moves up to the pivot.
        return if (offset >= 0f && offset <= containerSize * 0.5f && offset + size <= containerSize) 0f else offset - pivot
    }
}

private const val CAROUSEL_MS = 8_000L
private const val PREVIEW_GRACE_MS = 1_500L

/**
 * 03-01 Home, ordered for the profile: the hero leads with what this profile cares about (a followed live
 * game, a news channel playing muted, or a title), then chapters in [HomeChapter] order. The page takes the
 * colour of the focused card. Every row is lazy, so long pages stay light on 1–2 GB boxes.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    vm: HomeViewModel,
    onNavigate: (RailDest) -> Unit,
    onProfiles: () -> Unit,
    onPlay: (ref: TitleRef, season: Int, episode: Int) -> Unit,
    onDetails: (TitleRef) -> Unit,
    onChannel: (String) -> Unit,
    onSearch: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val details by vm.details.collectAsStateWithLifecycle()
    val listKeys by vm.listKeys.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val playback by vm.player.state.collectAsStateWithLifecycle()
    val time = rememberTimeFormat(settings?.clock ?: ClockFormat.AUTO)
    val reduceMotion = LocalReduceMotion.current

    // Title hero: Continue watching first, then recently added; a slow carousel while nothing is pressed.
    val heroes = remember(state.cont, state.newest) { (state.cont.take(4).map { it.hero() } + state.newest.take(3).map { it.hero() }).distinctBy { it.ref.key } }
    var heroIndex by rememberSaveable { mutableIntStateOf(0) }
    val hero = heroes.getOrNull(heroIndex % heroes.size.coerceAtLeast(1))
    LaunchedEffect(hero?.ref?.key) { hero?.let { vm.focus(it.ref) } }
    var keyTick by remember { mutableIntStateOf(0) }
    val newsHero = state.news.firstOrNull()
    val heroKind = state.heroKind
    val listState = rememberLazyListState()
    val atTop by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 120 } }
    // The carousel only turns while the hero is on screen and nothing is being pressed.
    LaunchedEffect(heroes.size, keyTick, reduceMotion, atTop, heroKind) {
        if (heroes.size < 2 || reduceMotion || !atTop || heroKind != HeroKind.TITLE) return@LaunchedEffect
        while (true) { kotlinx.coroutines.delay(CAROUSEL_MS); heroIndex = (heroIndex + 1) % heroes.size }
    }
    var heroFocused by remember { mutableStateOf(false) }
    var pageFocused by remember { mutableStateOf(false) }
    var ambient by remember { mutableStateOf<Ambient?>(null) }
    val heroButton = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    // The news hero plays its channel muted while Home is in front.
    // It stops a moment after the hero scrolls away (saves the decoder on small boxes) and at once when Home goes.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resumed by lifecycle.currentStateFlow.collectAsState()
    val previewChannel = newsHero?.channel?.takeIf { heroKind == HeroKind.NEWS_CHANNEL }
    val wantPreview = previewChannel != null && atTop && resumed.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(wantPreview, previewChannel?.key) {
        if (wantPreview) previewChannel?.let(vm::preview)
        else {
            if (resumed.isAtLeast(Lifecycle.State.RESUMED)) kotlinx.coroutines.delay(PREVIEW_GRACE_MS)
            vm.stopPreview()
        }
    }
    DisposableEffect(Unit) { onDispose { vm.stopPreview() } }

    fun play(h: HeroItem) {
        val p = h.cont?.progress
        onPlay(h.ref, p?.season ?: -1, p?.episode ?: -1)
    }

    val addLabel = stringResource(R.string.vod_add_to_list)
    val removeLabel = stringResource(R.string.vod_remove_from_list)
    val detailsLabel = stringResource(R.string.vod_details)
    val searchLabel = stringResource(R.string.hint_search)
    fun itemOptions(ref: TitleRef, poster: String?) = listOf(
        RemoteOption(if (ref.key in listKeys) removeLabel else addLabel, colorKey = ColorKey.Blue) { vm.toggleList(ref, poster) },
        RemoteOption(detailsLabel) { onDetails(ref) },
    )
    RemoteActions(
        options = listOfNotNull(
            hero?.takeIf { heroKind == HeroKind.TITLE }?.let { h -> RemoteOption(if (h.ref.key in listKeys) removeLabel else addLabel, colorKey = ColorKey.Blue) { vm.toggleList(h.ref, h.poster) } },
            RemoteOption(searchLabel, colorKey = ColorKey.Yellow, onSelect = onSearch),
        ),
        onAction = { a -> keyTick++; if (a == RemoteAction.Search) { onSearch(); true } else false },
    )

    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    MenuShell(
        active = RailDest.Home,
        backdrop = PlaceholderArt.backdropFor("home"),
        hints = listOf(
            Hint(HintKey.Ok, stringResource(if (hero?.cont != null && heroKind == HeroKind.TITLE) R.string.home_hint_resume else R.string.hint_open)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Colour(ColorKey.Blue), addLabel),
            Hint(HintKey.Mic, searchLabel),
            Hint(HintKey.Pill(if (ltr) "◀" else "▶"), stringResource(R.string.hint_menu)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        background = {
            Box(Modifier.fillMaxSize().background(ShashaColors.Bg))
            val game = state.heroGame
            Crossfade(atTop, animationSpec = tween(Tokens.Motion.BackdropFadeMs), label = "home-layer") { top ->
                Box(Modifier.fillMaxSize()) {
                    when {
                        top && heroKind == HeroKind.GAME && game != null -> SportScene(game.game.sport, game.game.home.tone(), game.game.away.tone(), Modifier.fillMaxSize())
                        top && heroKind == HeroKind.NEWS_CHANNEL && newsHero != null -> NewsBackground(vm, playback, newsHero)
                        top -> Crossfade(hero?.ref?.key, animationSpec = tween(Tokens.Motion.BackdropFadeMs), label = "home-backdrop") { key ->
                            val h = heroes.firstOrNull { it.ref.key == key }
                            VodArt(h?.backdrop ?: h?.let { details[it.ref.key]?.backdrop }, key ?: "home", poster = false, 960.dp, 540.dp, Modifier.fillMaxSize(), fallback = h?.poster)
                        }
                        // Below the hero the page takes the colour of the focused card: a tiny copy stretched up is a cheap blur on every API level.
                        else -> Crossfade(ambient, animationSpec = tween(Tokens.Motion.BackdropFadeMs), label = "home-ambient") { a ->
                            VodArt(a?.image, a?.key ?: "home", poster = false, 32.dp, 18.dp, Modifier.fillMaxSize().blur(48.dp))
                        }
                    }
                    if (top) HeroScrims() else Box(Modifier.fillMaxSize().background(ShashaColors.Bg.copy(alpha = .62f)))
                }
            }
        },
        solidHints = false,
    ) {
        when {
            state.loading -> Unit
            !state.hasSources && heroes.isEmpty() -> PageMessage(
                stringResource(R.string.home_no_sources), stringResource(R.string.home_no_sources_body),
                stringResource(R.string.home_open_sources), { onNavigate(RailDest.Sources) },
            )
            else -> {
                val outerSpec = LocalBringIntoViewSpec.current
                CompositionLocalProvider(LocalBringIntoViewSpec provides PivotSpec) {
                    LazyColumn(
                        state = listState, modifier = Modifier.fillMaxSize().onFocusChanged { pageFocused = it.hasFocus },
                        contentPadding = PaddingValues(bottom = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item(key = "hero") {
                            // Back on the hero: show all of it again.
                            Box(Modifier.fillMaxWidth().height(296.dp).onFocusChanged {
                                val was = heroFocused
                                heroFocused = it.hasFocus
                                // Coming back up from a row: show all of the hero again (not on moves between its buttons).
                                if (it.hasFocus && !was && (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)) scope.launch { listState.animateScrollToItem(0) }
                            }) {
                                Greeting(state, Modifier.padding(top = 24.dp))
                                val game = state.heroGame
                                when {
                                    heroKind == HeroKind.GAME && game != null -> GameHero(game, time(game.game.kickoffMs), heroButton,
                                        onWatch = { game.best?.let { onChannel(it.channel.key) } ?: onNavigate(RailDest.Sports) },
                                        onCentre = { onNavigate(RailDest.Sports) }, onAll = { onNavigate(RailDest.Sports) })
                                    heroKind == HeroKind.NEWS_CHANNEL && newsHero != null -> NewsHero(newsHero, state.nowMs, time, heroButton,
                                        onSound = { onChannel(newsHero.channel.key) }, onGuide = { onNavigate(RailDest.Guide) }, onAll = { onNavigate(RailDest.Live) })
                                    hero == null && state.newestLoading -> Text(
                                        stringResource(R.string.browse_loading), color = ShashaColors.TextMuted,
                                        style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp), modifier = Modifier.padding(top = 75.dp),
                                    )
                                    hero == null -> EmptyHero { onNavigate(RailDest.Movies) }
                                    else -> Column {
                                        Hero(hero, details[hero.ref.key], hero.ref.key in listKeys, heroButton, ::play, onDetails) { vm.toggleList(hero.ref, hero.poster) }
                                        if (heroes.size > 1) CarouselLines(heroes.size, heroIndex % heroes.size, Modifier.padding(top = 12.dp))
                                    }
                                }
                            }
                        }
                        state.chapters.forEach { ch ->
                            chapter(ch, state, outerSpec, time, onFocus = { ambient = it }, keyTick = { keyTick++ }, onSports = { onNavigate(RailDest.Sports) },
                                onPlay = play2(onPlay), onDetails = onDetails, onChannel = onChannel, options = ::itemOptions)
                        }
                    }
                }
            }
        }
        // Search and clock belong to the hero; rows scrolled up under them would collide.
        androidx.compose.animation.AnimatedVisibility(atTop, Modifier.align(Alignment.TopEnd), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier.padding(top = 22.dp, end = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                SearchPill(onSearch)
                ClockText(settings?.clock ?: ClockFormat.AUTO)
            }
        }
    }
    // First focus: the hero's main button.
    LaunchedEffect(state.loading, heroKind, hero != null) {
        if (state.loading || (pageFocused && !heroFocused)) return@LaunchedEffect
        kotlinx.coroutines.delay(48)
        runCatching { heroButton.requestFocus() }
    }
}

private fun play2(onPlay: (TitleRef, Int, Int) -> Unit): (ContinueItem) -> Unit = { c -> onPlay(c.ref, c.progress.season ?: -1, c.progress.episode ?: -1) }

/** Greeting line: time of day, then the most important live thing for this profile. */
@Composable
private fun Greeting(state: HomeUiState, modifier: Modifier) {
    val hour = LocalTime.now().hour
    val greet = stringResource(when (hour) { in 5..11 -> R.string.home_greet_morning; in 12..17 -> R.string.home_greet_afternoon; else -> R.string.home_greet_evening })
    val liveGames = state.games.count { it.followed && it.game.status == GameStatus.LIVE }
    val live = when {
        liveGames > 0 -> pluralStringResource(R.plurals.home_games_live, liveGames, liveGames)
        state.heroKind == HeroKind.NEWS_CHANNEL && state.news.isNotEmpty() -> pluralStringResource(R.plurals.home_news_live, state.news.size, state.news.size)
        else -> null
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(greet, color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
        if (live != null) {
            Text("·", color = ShashaColors.TextFaint, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
            PulseDot(5.dp)
            Text(live, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
        }
    }
}

@Composable
private fun CarouselLines(count: Int, index: Int, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            Box(Modifier.width(if (i == index) 48.dp else 18.dp).height(2.5.dp).background(if (i == index) ShashaColors.TextPrimary else ShashaColors.White20, RoundedCornerShape(2.dp)))
        }
    }
}

/** Hero for a followed live game: crests, big score, timeline with scorers, best channel and its confidence. */
@Composable
private fun GameHero(item: GameItem, kickoff: String, mainButton: FocusRequester, onWatch: () -> Unit, onCentre: () -> Unit, onAll: () -> Unit) {
    val g = item.game
    Column(Modifier.padding(top = 58.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (item.followed) Text(stringResource(R.string.home_you_follow), color = ShashaColors.Warning,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp),
                modifier = Modifier.background(ShashaColors.WarningSoft, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.5.dp))
            GamePill(g, kickoff)
            Text(gameClock(g, kickoff), color = ShashaColors.Live, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp))
            Text(g.competition + (g.venue?.let { " · $it" } ?: ""), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
        }
        ScoreLine(g.home, g.homeScore, lead = true)
        ScoreLine(g.away, g.awayScore, lead = false)
        if (g.minute != null) Timeline(g, Modifier.width(410.dp).padding(top = 2.dp))
        val best = item.best
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (best != null) {
                ChannelLogo(best.channel, 14.dp, 3.dp, 5.sp)
                Text((if (best.channel.number > 0) "${best.channel.number} · " else "") + best.channel.name, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
                val (label, tone) = confidenceLabel(best.confidence)
                Text(label, color = tone, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
                val more = item.channels.size - 1
                if (more > 0) Text("· " + pluralStringResource(R.plurals.home_more_channels, more, more), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp))
            } else {
                Text(stringResource(R.string.home_game_no_channel), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp))
            }
        }
        Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            HeroPlay(stringResource(R.string.home_watch_live), onWatch, Modifier.focusRequester(mainButton))
            HeroSecondary(stringResource(R.string.home_match_centre), onCentre)
            HeroSecondary(stringResource(R.string.home_all_sports), onAll)
        }
    }
}

@Composable
private fun ScoreLine(team: app.shasha.core.sports.Team, score: Int?, lead: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Crest(team, 30.dp)
        Text(team.name, color = if (lead) ShashaColors.TextPrimary else ShashaColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 38.sp, lineHeight = 40.sp), modifier = Modifier.width(380.dp, ))
        Text(score?.toString() ?: "", color = if (lead) ShashaColors.Live else ShashaColors.TextSecondary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 44.sp))
    }
}

/** 0′ → full time: fills in live orange, half-time tick, scorers above (home) or below (away). */
@Composable
private fun Timeline(g: Game, modifier: Modifier) {
    val len = g.lengthMin.toFloat()
    val share = ((g.minute ?: 0) / len).coerceIn(0f, 1f)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.height(34.dp)) {
        val w = maxWidth
        Box(Modifier.padding(top = 13.dp).fillMaxWidth().height(3.dp).background(ShashaColors.White20, RoundedCornerShape(2.dp)))
        Box(Modifier.padding(top = 13.dp).width(w * share).height(3.dp).background(Brush.horizontalGradient(listOf(ShashaColors.Live.copy(alpha = .5f), ShashaColors.Live)), RoundedCornerShape(2.dp)))
        Box(Modifier.padding(start = w / 2, top = 10.dp).width(1.dp).height(9.dp).background(ShashaColors.White20))
        g.events.forEach { e ->
            val x = w * (e.minute / len).coerceIn(0f, 1f)
            val home = e.teamId == g.home.id
            val tone = if (home) g.home.tone() else g.away.tone()
            Box(Modifier.padding(start = x - 2.5.dp, top = 12.dp).size(5.dp).background(tone, RoundedCornerShape(50)).border(1.dp, ShashaColors.TextPrimary, RoundedCornerShape(50)))
            Text("${e.minute}′ ${e.player}", color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp),
                modifier = Modifier.padding(start = (x - 20.dp).coerceAtLeast(0.dp), top = if (home) 0.dp else 21.dp))
        }
        Box(Modifier.padding(start = (w * share - 4.dp).coerceAtLeast(0.dp), top = 10.5.dp)) { PulseDot(8.dp) }
    }
}

/** Hero for a news watcher: the first news channel, its bulletin from the guide, playing muted behind. */
@Composable
private fun NewsHero(item: ChannelNow, nowMs: Long, time: (Long) -> String, mainButton: FocusRequester, onSound: () -> Unit, onGuide: () -> Unit, onAll: () -> Unit) {
    val c = item.channel
    Column(Modifier.padding(top = 58.dp).width(470.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            ChannelLogo(c, 22.dp, 5.dp, 7.sp)
            Text((if (c.number > 0) "${c.number} · " else "") + c.name, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp))
            Row(Modifier.background(ShashaColors.Live, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PulseDot(4.dp, ShashaColors.OnLive)
                Text(stringResource(R.string.home_game_live), color = ShashaColors.OnLive, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp))
            }
        }
        Text(item.now?.title ?: c.name, color = ShashaColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 46.sp, lineHeight = 46.sp))
        item.now?.let { n ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(time(n.startMs), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
                ProgressLine(n.progress(nowMs), Modifier.width(220.dp), height = 3.dp, rounded = true)
                Text(time(n.stopMs), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
                item.next?.let { Text(stringResource(R.string.home_next, it), color = ShashaColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp)) }
            }
        }
        Synopsis(item.description, maxLines = 2)
        Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            HeroPlay(stringResource(R.string.home_watch_sound), onSound, Modifier.focusRequester(mainButton))
            HeroSecondary(stringResource(R.string.home_guide), onGuide)
            HeroSecondary(stringResource(R.string.home_all_news), onAll)
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun BoxScope.NewsBackground(vm: HomeViewModel, playback: app.shasha.tv.playback.PlaybackState, item: ChannelNow) {
    val player by vm.player.player.collectAsStateWithLifecycle()
    VodArt(null, item.channel.key, poster = false, 960.dp, 540.dp, Modifier.fillMaxSize())
    val p = player
    val playing = p != null && playback.channel?.key == item.channel.key && playback.status == PlayStatus.PLAYING
    androidx.compose.animation.AnimatedVisibility(playing, Modifier.fillMaxSize(), enter = fadeIn(tween(Tokens.Motion.BackdropFadeMs)), exit = fadeOut()) {
        p?.let { ContentFrame(it, Modifier.fillMaxSize().background(ShashaColors.VideoBg), contentScale = ContentScale.Crop) }
    }
    Text(
        stringResource(R.string.home_muted), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp),
        modifier = Modifier.align(Alignment.TopEnd).padding(top = 60.dp, end = 48.dp).background(ShashaColors.VideoChip, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 4.dp),
    )
}

/** One chapter: its header, then its rows; rows with nothing to show are left out, and so is an empty chapter. */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
private fun LazyListScope.chapter(
    ch: HomeChapter,
    s: HomeUiState,
    rowSpec: BringIntoViewSpec,
    time: (Long) -> String,
    onFocus: (Ambient) -> Unit,
    keyTick: () -> Unit,
    onSports: () -> Unit,
    onPlay: (ContinueItem) -> Unit,
    onDetails: (TitleRef) -> Unit,
    onChannel: (String) -> Unit,
    options: (TitleRef, String?) -> List<RemoteOption>,
) {
    @Composable fun ChapterRow(content: LazyListScope.() -> Unit) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
            LazyRow(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(11.dp), contentPadding = PaddingValues(end = 48.dp, top = 6.dp, bottom = 6.dp), content = content)
        }
    }
    fun header(label: Int, line: @Composable () -> String?, color: Color, live: Boolean) = item(key = "h-$ch") {
        ChapterHeader(stringResource(label), line(), color, live)
    }
    fun posters(key: String, title: Int, list: List<LibraryItem>) {
        if (list.isEmpty()) return
        item(key = key) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                HomeRowTitle(stringResource(title))
                ChapterRow {
                    items(list, key = { it.ref.key }) { m ->
                        PosterCard(m.title, m.poster ?: m.backdrop, m.ref.key, { onDetails(m.ref) },
                            Modifier.width(78.dp).remoteOptions(options(m.ref, m.poster)), width = 78.dp,
                            onFocused = { keyTick(); onFocus(Ambient(m.ref.key, m.backdrop ?: m.poster)) })
                    }
                }
            }
        }
    }
    fun landscape(key: String, title: Int, list: List<LibraryItem>) {
        if (list.isEmpty()) return
        item(key = key) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                HomeRowTitle(stringResource(title))
                ChapterRow {
                    items(list, key = { it.ref.key }) { m ->
                        LandscapeCard(m.title, listOfNotNull(m.genres.firstOrNull(), m.year?.toString()).joinToString(" · ").ifEmpty { null }, m.backdrop ?: m.poster, m.ref.key,
                            150.dp, 84.5.dp, { onDetails(m.ref) }, Modifier.remoteOptions(options(m.ref, m.poster)),
                            onFocused = { keyTick(); onFocus(Ambient(m.ref.key, m.backdrop ?: m.poster)) })
                    }
                }
            }
        }
    }
    when (ch) {
        HomeChapter.CONTINUE -> if (s.cont.isNotEmpty()) item(key = "continue") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                HomeRowTitle(stringResource(R.string.home_continue))
                ChapterRow {
                    items(s.cont, key = { it.progress.itemKey }) { c ->
                        LandscapeCard(
                            title = c.progress.title, meta = continueMeta(c), image = c.progress.backdrop, key = c.ref.key,
                            width = 190.dp, height = 107.dp, radius = 8.dp, titleSize = 9.5.sp, badge = continueBadge(c), progress = c.share,
                            onClick = { onPlay(c) }, onFocused = { keyTick(); onFocus(Ambient(c.ref.key, c.progress.backdrop ?: c.progress.poster)) },
                            modifier = Modifier.remoteOptions(options(c.ref, c.progress.poster)),
                        )
                    }
                }
            }
        }
        HomeChapter.SPORTS -> {
            val rest = s.games.filter { it != s.heroGame }
            if (rest.isEmpty() && s.sportsChannels.isEmpty() && s.heroGame == null) return
            header(R.string.home_ch_sports, {
                val n = s.games.count { it.followed && it.game.status == GameStatus.LIVE }
                if (n > 0) pluralStringResource(R.plurals.home_games_live, n, n) else stringResource(R.string.home_line_sports)
            }, ShashaColors.Live, live = s.games.any { it.game.status == GameStatus.LIVE })
            if (s.games.isNotEmpty()) item(key = "games") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    HomeRowTitle(stringResource(if (s.games.any { it.followed }) R.string.home_row_your_games else R.string.home_row_games_today))
                    ChapterRow {
                        items(s.games, key = { it.game.id }) { g ->
                            GameCard(g, time(g.game.kickoffMs), onClick = { g.best?.let { onChannel(it.channel.key) } ?: onSports() }, onFocused = { keyTick(); onFocus(Ambient("game-" + g.game.id, null)) })
                        }
                    }
                }
            }
            if (s.sportsChannels.isNotEmpty()) item(key = "sports-ch") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    HomeRowTitle(stringResource(R.string.home_row_sports_channels))
                    ChapterRow {
                        items(s.sportsChannels, key = { it.channel.key }) { c -> ChannelNowCard(c, s.nowMs, { onChannel(c.channel.key) }) { keyTick(); onFocus(Ambient(c.channel.key, null)) } }
                    }
                }
            }
        }
        HomeChapter.NEWS -> {
            if (s.news.isEmpty()) return
            header(R.string.home_ch_news, { pluralStringResource(R.plurals.home_news_live, s.news.size, s.news.size) }, ShashaColors.Live, live = true)
            item(key = "news") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    HomeRowTitle(stringResource(R.string.home_row_news))
                    ChapterRow {
                        items(s.news, key = { it.channel.key }) { c -> NewsCard(c, s.nowMs, time, { onChannel(c.channel.key) }) { keyTick(); onFocus(Ambient(c.channel.key, null)) } }
                    }
                }
            }
        }
        HomeChapter.LIVE -> {
            if (s.live.isEmpty()) return
            header(R.string.home_ch_live, { stringResource(R.string.home_line_live) }, ShashaColors.Live, live = true)
            item(key = "live") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    HomeRowTitle(stringResource(R.string.home_live_now))
                    ChapterRow {
                        items(s.live, key = { it.channel.key }) { c -> ChannelNowCard(c, s.nowMs, { onChannel(c.channel.key) }) { keyTick(); onFocus(Ambient(c.channel.key, null)) } }
                    }
                }
            }
        }
        HomeChapter.MOVIES -> {
            if (s.newest.isEmpty()) return
            header(R.string.home_ch_movies, { stringResource(R.string.home_line_movies) }, ShashaColors.Stremio, live = false)
            posters("movies", R.string.home_row_new_movies, s.newest)
        }
        HomeChapter.SERIES -> {
            if (s.series.isEmpty()) return
            header(R.string.home_ch_series, { stringResource(R.string.home_line_series) }, ShashaColors.Accent, live = false)
            landscape("series", R.string.home_row_new_series, s.series)
        }
        HomeChapter.DOCUMENTARIES -> {
            if (s.docs.isEmpty()) return
            header(R.string.home_ch_docs, { stringResource(R.string.home_line_docs) }, ShashaColors.Success, live = false)
            landscape("docs", R.string.home_row_docs, s.docs)
        }
        HomeChapter.POPULAR -> {
            if (s.topRated.size < 3) return
            header(R.string.home_ch_popular, { stringResource(R.string.home_line_popular) }, ShashaColors.Warning, live = false)
            item(key = "top10") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    HomeRowTitle(stringResource(R.string.home_row_top10))
                    ChapterRow {
                        itemsIndexed(s.topRated, key = { _, m -> m.ref.key }) { i, m ->
                            TopTenCard(i + 1, m, { onDetails(m.ref) }) { keyTick(); onFocus(Ambient(m.ref.key, m.backdrop ?: m.poster)) }
                        }
                    }
                }
            }
        }
        HomeChapter.KIDS -> {
            if (s.newest.isEmpty() && s.series.isEmpty()) return
            header(R.string.home_ch_kids, { stringResource(R.string.home_line_kids) }, ShashaColors.Warning, live = false)
            posters("kids-movies", R.string.home_row_new_movies, s.newest)
            landscape("kids-series", R.string.home_row_new_series, s.series)
        }
        HomeChapter.ADDONS -> Unit // Stremio catalog rows: next step (Discover already shows them).
    }
}

@Composable
private fun continueBadge(c: ContinueItem): String {
    val p = c.progress
    val kind = sourceKindLabel(c.sourceKind)
    val what = if (p.season != null) stringResource(R.string.vod_episode_code, p.season, p.episode ?: 0) else stringResource(R.string.vod_movie).uppercase()
    return listOf(kind, what).filter { it.isNotEmpty() }.joinToString(" · ")
}

@Composable
private fun continueMeta(c: ContinueItem): String {
    val p = c.progress
    val left = if (p.positionMs <= 0) stringResource(R.string.home_up_next) else leftLabel(c.remainingMs)
    return if (p.season != null) stringResource(R.string.vod_episode_code, p.season, p.episode ?: 0) + " · " + left else left
}

@Composable
private fun Hero(
    h: HeroItem,
    d: TitleDetails?,
    inList: Boolean,
    mainButton: FocusRequester,
    onPlay: (HeroItem) -> Unit,
    onDetails: (TitleRef) -> Unit,
    onToggleList: () -> Unit,
) {
    val p = h.cont?.progress
    val series = h.ref.vodType == VodType.SERIES
    Column(Modifier.padding(top = 75.dp).width(440.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        val kicker = when {
            p == null -> stringResource(R.string.home_kicker_new)
            p.positionMs <= 0 -> stringResource(R.string.home_kicker_next_episode)
            else -> stringResource(R.string.home_kicker_continue)
        }
        Kicker(kicker, if (series) ShashaColors.KickerSeries else ShashaColors.Accent)
        HeroTitle(h.title)
        val length = if (series) d?.seasons?.size?.takeIf { it > 0 }?.let { androidx.compose.ui.res.pluralStringResource(R.plurals.vod_seasons, it, it) } else runtimeLabel(d?.runtimeMin)
        DotMeta(
            listOfNotNull(d?.yearLabel ?: d?.year?.toString(), d?.genres?.take(2)?.joinToString(" · ")?.ifEmpty { null }, length),
            tags = listOfNotNull(d?.quality?.let(::qualityLabel)),
            trailing = d?.metaFrom,
        )
        Synopsis(p?.let { d?.episodes?.firstOrNull { e -> e.season == it.season && e.episode == it.episode }?.overview } ?: d?.plot, maxLines = 2)
        if (p != null && p.positionMs > 0) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                ProgressLine(h.cont.share, Modifier.width(140.dp), rounded = true)
                val left = leftLabel(h.cont.remainingMs)
                Text(
                    if (p.season != null) stringResource(R.string.vod_episode_code, p.season, p.episode ?: 0) + " · " + left else left,
                    color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp),
                )
            }
        }
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            val cta = when {
                p == null -> stringResource(R.string.vod_play)
                p.season != null && p.positionMs <= 0 -> stringResource(R.string.vod_play_episode, p.season, p.episode ?: 0)
                p.season != null -> stringResource(R.string.vod_resume_episode, p.season, p.episode ?: 0)
                else -> stringResource(R.string.vod_resume)
            }
            HeroPlay(cta, { onPlay(h) }, Modifier.focusRequester(mainButton))
            HeroSecondary(stringResource(R.string.vod_details), { onDetails(h.ref) })
            ListButton(inList, onToggleList)
        }
    }
}

@Composable
private fun EmptyHero(onBrowse: () -> Unit) {
    val fr = remember { FocusRequester() }
    Column(Modifier.padding(top = 75.dp).width(440.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Kicker(stringResource(R.string.home_kicker_welcome), ShashaColors.Accent)
        HeroTitle(stringResource(R.string.home_empty_title), size = 34.sp, maxLines = 2)
        Synopsis(stringResource(R.string.home_empty_body), maxLines = 3)
        HeroSecondary(stringResource(R.string.home_browse_movies), onBrowse, Modifier.focusRequester(fr))
    }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(48); runCatching { fr.requestFocus() } }
}

@Composable
private fun SearchPill(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val label = stringResource(R.string.hint_search)
    Row(
        Modifier.focusRing(interaction, 14.dp)
            .background(ShashaColors.SearchPill, RoundedCornerShape(14.dp))
            .border(0.5.dp, ShashaColors.SearchPillBorder, RoundedCornerShape(14.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("⌕", color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 10.sp))
        Text(label, color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp))
    }
}

