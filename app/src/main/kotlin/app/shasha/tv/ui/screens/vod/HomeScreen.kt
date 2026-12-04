package app.shasha.tv.ui.screens.vod

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.MutableState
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
import androidx.compose.ui.unit.em
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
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
import app.shasha.tv.ui.components.profileColors
import app.shasha.tv.ui.components.profileInitial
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

private fun ContinueItem.hero() = HeroItem(ref, app.shasha.core.service.DisplayNames.title(progress.title), progress.backdrop, progress.poster, this)
private fun LibraryItem.hero() = HeroItem(ref, title, backdrop, poster, null)

/** What the page takes its colour from once focus leaves the hero: the focused card's art. */
/** What has focus: its key and art, and whether it is a title (My list applies) or a channel or game. */
private data class Ambient(val key: String, val image: String?, val title: Boolean = true)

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
    val profile by vm.profile.collectAsStateWithLifecycle()
    val time = rememberTimeFormat(settings?.clock ?: ClockFormat.AUTO)
    val reduceMotion = LocalReduceMotion.current

    // Title hero: Continue watching first, then recently added; a slow carousel while nothing is pressed.
    val heroes = remember(state.cont, state.newest) { (state.cont.take(4).map { it.hero() } + state.newest.take(3).map { it.hero() }).distinctBy { it.ref.key } }
    var heroIndex by rememberSaveable { mutableIntStateOf(0) }
    val hero = heroes.getOrNull(heroIndex % heroes.size.coerceAtLeast(1))
    LaunchedEffect(hero?.ref?.key) { hero?.let { vm.focus(it.ref) } }
    var keyTick by remember { mutableIntStateOf(0) }
    // News hero: CH ± moves to the next news channel (the preview follows).
    var newsIndex by rememberSaveable { mutableIntStateOf(0) }
    val newsHero = state.news.getOrNull(newsIndex % state.news.size.coerceAtLeast(1))
    val heroKind = state.heroKind
    // Game hero: turns through the games that may lead, like the title carousel.
    var gameIndex by rememberSaveable { mutableIntStateOf(0) }
    val heroGames = state.heroGames.ifEmpty { listOfNotNull(state.heroGame) }
    val shownGame = heroGames.getOrNull(gameIndex % heroGames.size.coerceAtLeast(1))
    val listState = rememberLazyListState()
    val atTop by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 120 } }
    // The carousel only turns while the hero is on screen and nothing is being pressed.
    LaunchedEffect(heroes.size, heroGames.size, keyTick, reduceMotion, atTop, heroKind) {
        if (reduceMotion || !atTop) return@LaunchedEffect
        when (heroKind) {
            HeroKind.TITLE -> if (heroes.size > 1) while (true) { kotlinx.coroutines.delay(CAROUSEL_MS); heroIndex = (heroIndex + 1) % heroes.size }
            HeroKind.GAME -> if (heroGames.size > 1) while (true) { kotlinx.coroutines.delay(CAROUSEL_MS); gameIndex = (gameIndex + 1) % heroGames.size }
            HeroKind.NEWS_CHANNEL -> Unit
        }
    }
    var heroFocused by remember { mutableStateOf(false) }
    var pageFocused by remember { mutableStateOf(false) }
    var ambient by remember { mutableStateOf<Ambient?>(null) }
    var tonightDay by rememberSaveable { mutableStateOf(TonightDay.ALL) }
    val focusedRow = remember { mutableStateOf<String?>(null) }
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
        onAction = { a ->
            keyTick++
            when {
                a == RemoteAction.Search -> { onSearch(); true }
                a is RemoteAction.Channel && heroKind == HeroKind.NEWS_CHANNEL && atTop && state.news.size > 1 -> {
                    newsIndex = (newsIndex + a.delta).mod(state.news.size); true
                }
                else -> false
            }
        },
    )

    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    MenuShell(
        active = RailDest.Home,
        backdrop = PlaceholderArt.backdropFor("home"),
        hints = listOf(
            Hint(HintKey.Ok, stringResource(if (hero?.cont != null && heroKind == HeroKind.TITLE) R.string.home_hint_resume else R.string.hint_open)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
        ) + listOfNotNull(
            // My list only applies to titles: no Blue hint on channels, games or a game / news hero.
            Hint(HintKey.Colour(ColorKey.Blue), addLabel).takeIf { if (heroFocused || !pageFocused) heroKind == HeroKind.TITLE else ambient?.title != false },
        ) + listOf(
            Hint(HintKey.Mic, searchLabel),
            Hint(HintKey.Pill(if (ltr) "◀" else "▶"), stringResource(R.string.hint_menu)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        background = {
            Box(Modifier.fillMaxSize().background(ShashaColors.Bg))
            Crossfade(atTop, animationSpec = tween(Tokens.Motion.BackdropFadeMs), label = "home-layer") { top ->
                Box(Modifier.fillMaxSize()) {
                    when {
                        top && heroKind == HeroKind.GAME && shownGame != null -> Crossfade(shownGame.game.id, animationSpec = tween(Tokens.Motion.BackdropFadeMs), label = "scene") { id ->
                            val g = heroGames.firstOrNull { it.game.id == id } ?: shownGame
                            SportScene(g.game.sport, g.game.home.tone(), g.game.away.tone(), Modifier.fillMaxSize())
                        }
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
                    ) {
                        item(key = "hero") {
                            // Heights put the first row header where each board has it (318 / 326 / 356 dp).
                            val heroHeight = when {
                                heroKind == HeroKind.GAME && shownGame != null -> 300.dp
                                heroKind == HeroKind.NEWS_CHANNEL && newsHero != null -> 308.dp
                                else -> 338.dp
                            }
                            Box(Modifier.fillMaxWidth().height(heroHeight).onFocusChanged {
                                val was = heroFocused
                                heroFocused = it.hasFocus
                                if (it.hasFocus) focusedRow.value = null
                                // Coming back up from a row: show all of the hero again (not on moves between its buttons).
                                if (it.hasFocus && !was && (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)) scope.launch { listState.animateScrollToItem(0) }
                            }) {
                                Greeting(state, Modifier.padding(top = 29.dp))
                                when {
                                    heroKind == HeroKind.GAME && shownGame != null -> GameHero(shownGame, time(shownGame.game.kickoffMs), heroButton, heroGames.size, gameIndex % heroGames.size.coerceAtLeast(1),
                                        onWatch = { shownGame.best?.let { onChannel(it.channel.key) } ?: onNavigate(RailDest.Sports) },
                                        onCentre = { onNavigate(RailDest.Sports) }, onAll = { onNavigate(RailDest.Sports) })
                                    heroKind == HeroKind.NEWS_CHANNEL && newsHero != null -> NewsHero(newsHero, state.nowMs, time, heroButton, state.news.size > 1,
                                        onSound = { onChannel(newsHero.channel.key) }, onGuide = { onNavigate(RailDest.Guide) }, onAll = { onNavigate(RailDest.Live) })
                                    hero == null && state.newestLoading -> Text(
                                        stringResource(R.string.browse_loading), color = ShashaColors.TextMuted,
                                        style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp), modifier = Modifier.padding(top = 75.dp),
                                    )
                                    hero == null -> EmptyHero { onNavigate(RailDest.Movies) }
                                    else -> {
                                        Column {
                                            Hero(hero, details[hero.ref.key], hero.ref.key in listKeys, heroButton, ::play, onDetails) { vm.toggleList(hero.ref, hero.poster) }
                                            if (heroes.size > 1) CarouselStrip(heroes.size, heroIndex % heroes.size, CAROUSEL_MS, running = atTop && !reduceMotion, Modifier.padding(top = 18.dp))
                                        }
                                        if (heroes.size > 1) {
                                            val next = heroes[(heroIndex + 1) % heroes.size]
                                            NextUpCard(next.title, next.cont?.let { continueSub(it) } ?: stringResource(R.string.home_kicker_new), next.backdrop ?: details[next.ref.key]?.backdrop, next.ref.key,
                                                Modifier.align(Alignment.TopEnd).padding(top = 250.dp, end = 48.dp))
                                        }
                                    }
                                }
                            }
                        }
                        val strip = Strip()
                        val extras = HomeExtras(tonightDay, { tonightDay = it }, listKeys, vm::toggleList, { onPlay(it, -1, -1) }, focusedRow)
                        state.chapters.forEach { ch ->
                            chapter(ch, state, strip, outerSpec, time, onFocus = { ambient = it }, keyTick = { keyTick++ }, onNav = onNavigate,
                                onPlay = play2(onPlay), onDetails = onDetails, onChannel = onChannel, options = ::itemOptions, x = extras)
                        }
                        if (strip.rows > 0) item(key = "end") {
                            KeepExploring(onNavigate) { scope.launch { listState.animateScrollToItem(0); runCatching { heroButton.requestFocus() } } }
                        }
                    }
                }
            }
        }
        // Search and clock belong to the hero; rows scrolled up under them would collide.
        androidx.compose.animation.AnimatedVisibility(atTop, Modifier.align(Alignment.TopEnd), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier.padding(top = 25.dp, end = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                ClockText(settings?.clock ?: ClockFormat.AUTO)
                profile?.let { p -> val (tone, ink) = profileColors(p.colorIndex); ProfileDot(profileInitial(p.name), tone, ink) }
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


/** Hero for a game (Home-Sports): ★ You follow + LIVE minute, crests, names with the score beside them, the match timeline, best channel. */
@Composable
private fun GameHero(item: GameItem, kickoff: String, mainButton: FocusRequester, count: Int, index: Int, onWatch: () -> Unit, onCentre: () -> Unit, onAll: () -> Unit) {
    val g = item.game
    Column(Modifier.padding(top = 66.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (item.followed) Text(stringResource(R.string.home_you_follow), color = ShashaColors.Warning,
                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp, letterSpacing = 0.08.em),
                modifier = Modifier.background(ShashaColors.WarningSoft, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.5.dp))
            HeroStatusPill(g, kickoff)
            Text(listOfNotNull(stringResource(sportName(g.sport)), g.competition, g.venue).joinToString(" · "), color = ShashaColors.TextSecondary, maxLines = 1,
                style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
        }
        Column(Modifier.padding(top = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            ScoreLine(g.home, g.homeScore, lead = (g.homeScore ?: 0) >= (g.awayScore ?: 0))
            ScoreLine(g.away, g.awayScore, lead = (g.awayScore ?: 0) > (g.homeScore ?: 0))
        }
        if (g.minute != null && g.status == GameStatus.LIVE) Timeline(g, Modifier.padding(top = 12.dp).width(410.dp))
        val best = item.best
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (best != null) {
                ChannelLogo(best.channel, 18.dp, 3.dp, 5.sp)
                Text((if (best.channel.number > 0) "${best.channel.number} · " else "") + best.channel.name, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
                val (label, tone) = confidenceLabel(best.confidence)
                Text(label, color = tone, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
                val more = item.channels.size - 1
                if (more > 0) Text("· " + pluralStringResource(R.plurals.home_more_channels, more, more), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp))
            } else {
                Text(stringResource(R.string.home_game_no_channel), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp))
            }
        }
        Row(Modifier.padding(top = 13.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            HomePlay(stringResource(R.string.home_watch_live), onWatch, Modifier.focusRequester(mainButton))
            HomeSecondary(stringResource(R.string.home_match_centre), onCentre)
            HomeSecondary(stringResource(R.string.home_all_sports), onAll)
            if (count > 1) HeroDots(count, index, Modifier.padding(start = 8.dp))
        }
    }
}

/** "● LIVE 67′" in one pill (TODAY 22:00 / FT for the others). */
@Composable
private fun HeroStatusPill(g: Game, kickoff: String) {
    val (label, bg, fg) = when (g.status) {
        GameStatus.LIVE -> Triple(stringResource(R.string.home_game_live), ShashaColors.Live, ShashaColors.OnLive)
        GameStatus.SCHEDULED -> Triple(stringResource(R.string.home_game_today), ShashaColors.CategoryOn, ShashaColors.Accent)
        GameStatus.FINISHED -> Triple(stringResource(R.string.home_game_ft), ShashaColors.White14, ShashaColors.TextSecondary)
    }
    val clock = if (g.status == GameStatus.FINISHED) "" else gameClock(g, kickoff)
    Row(
        Modifier.background(bg, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (g.status == GameStatus.LIVE) PulseDot(4.dp, ShashaColors.OnLive)
        Text(listOf(label, clock).filter { it.isNotEmpty() }.joinToString(" "), color = fg, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp))
    }
}

private fun sportName(kind: app.shasha.core.sports.SportKind): Int = when (kind) {
    app.shasha.core.sports.SportKind.FOOTBALL -> R.string.sport_football
    app.shasha.core.sports.SportKind.BASKETBALL -> R.string.sport_basketball
    app.shasha.core.sports.SportKind.MOTORSPORT -> R.string.sport_motorsport
    app.shasha.core.sports.SportKind.TENNIS -> R.string.sport_tennis
    app.shasha.core.sports.SportKind.FIGHT -> R.string.sport_combat
    app.shasha.core.sports.SportKind.HORSE_RACING -> R.string.sport_horse_racing
    app.shasha.core.sports.SportKind.ATHLETICS -> R.string.sport_athletics
    app.shasha.core.sports.SportKind.ICE_HOCKEY -> R.string.sport_ice_hockey
    app.shasha.core.sports.SportKind.CRICKET -> R.string.sport_cricket
    app.shasha.core.sports.SportKind.BOXING -> R.string.sport_boxing
}

/** Crest 64×72 px, name 84 px, score 96 px right after the name (not in a column). */
@Composable
private fun ScoreLine(team: app.shasha.core.sports.Team, score: Int?, lead: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Crest(team, 32.dp)
        Text(team.name, color = if (lead) ShashaColors.TextPrimary else ShashaColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 42.sp, lineHeight = 44.sp, letterSpacing = (-0.03).em),
            modifier = Modifier.widthIn(max = 520.dp))
        if (score != null) Text(score.toString(), color = if (lead) ShashaColors.Live else ShashaColors.TextSecondary,
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 48.sp, lineHeight = 48.sp, letterSpacing = (-0.03).em),
            modifier = Modifier.padding(start = 5.dp))
    }
}

/** 0′ → full time (820 px): fills in live orange, HT tick, scorers above (home) or below (away), 0′ · HT · 90′ under the bar. */
@Composable
private fun Timeline(g: Game, modifier: Modifier) {
    val len = g.lengthMin.toFloat()
    val share = ((g.minute ?: 0) / len).coerceIn(0f, 1f)
    val label = TextStyle(fontFamily = BodyFamily, fontSize = 6.5.sp)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.height(32.dp)) {
        val w = maxWidth
        Box(Modifier.padding(top = 13.dp).fillMaxWidth().height(3.dp).background(ShashaColors.White20, RoundedCornerShape(2.dp)))
        Box(Modifier.padding(top = 13.dp).width(w * share).height(3.dp).background(Brush.horizontalGradient(listOf(ShashaColors.Live.copy(alpha = .5f), ShashaColors.Live)), RoundedCornerShape(2.dp)))
        Box(Modifier.padding(start = w / 2, top = 10.dp).width(1.dp).height(9.dp).background(ShashaColors.TextFaint))
        Text("0′", color = ShashaColors.TextMuted, style = label, modifier = Modifier.padding(top = 21.dp))
        Text(stringResource(R.string.home_half_time), color = ShashaColors.TextMuted, style = label, modifier = Modifier.padding(start = w / 2 - 5.dp, top = 21.dp))
        Text("${g.lengthMin}′", color = ShashaColors.TextMuted, style = label, modifier = Modifier.align(Alignment.TopEnd).padding(top = 21.dp))
        g.events.forEach { e ->
            val x = w * (e.minute / len).coerceIn(0f, 1f)
            val home = e.teamId == g.home.id
            val tone = if (home) g.home.tone() else g.away.tone()
            Box(Modifier.padding(start = x - 2.5.dp, top = 12.dp).size(5.dp).background(tone, RoundedCornerShape(50)).border(1.dp, ShashaColors.TextPrimary, RoundedCornerShape(50)))
            Text("${e.minute}′ ${e.player}", color = if (home) ShashaColors.TextPrimary else ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp),
                modifier = Modifier.padding(start = (x - 20.dp).coerceAtLeast(0.dp), top = if (home) 0.dp else 21.dp))
        }
        Box(Modifier.padding(start = (w * share - 4.dp).coerceAtLeast(0.dp), top = 10.5.dp)) { PulseDot(8.dp) }
    }
}

/** Hero for a news watcher (Home-News): the channel playing muted behind, its bulletin from the guide, CH ± for the next channel. */
@Composable
private fun NewsHero(item: ChannelNow, nowMs: Long, time: (Long) -> String, mainButton: FocusRequester, canSwitch: Boolean, onSound: () -> Unit, onGuide: () -> Unit, onAll: () -> Unit) {
    val c = item.channel
    Column(Modifier.padding(top = 70.dp).width(520.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            ChannelLogo(c, 22.dp, 5.dp, 8.5.sp, Modifier.width(32.dp))
            Text((if (c.number > 0) "${c.number} · " else "") + c.name, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp))
            Row(Modifier.background(ShashaColors.Live, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PulseDot(4.dp, ShashaColors.OnLive)
                Text(stringResource(R.string.home_game_live), color = ShashaColors.OnLive, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp))
            }
        }
        // The programme leads; without a guide the channel's clean name stands in, at a calmer size.
        val onAir = item.now?.title
        Text(onAir ?: c.name, color = ShashaColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = if (onAir != null) 52.sp else 40.sp, lineHeight = if (onAir != null) 50.sp else 40.sp, letterSpacing = (-0.035).em).merge(byContent()),
            modifier = Modifier.padding(top = 8.dp))
        item.now?.let { n ->
            Row(Modifier.padding(top = 10.dp).width(500.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(time(n.startMs), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
                Box(Modifier.width(220.dp).height(3.dp).background(ShashaColors.White20, RoundedCornerShape(1.5.dp))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(n.progress(nowMs)).background(Brush.horizontalGradient(listOf(ShashaColors.Live.copy(alpha = .5f), ShashaColors.Live)), RoundedCornerShape(1.5.dp)))
                }
                Text(time(n.stopMs), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
                item.next?.let { Text(stringResource(R.string.home_next, it), color = ShashaColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp), modifier = Modifier.padding(start = 3.dp)) }
            }
        }
        Box(Modifier.padding(top = 6.dp)) { Synopsis(item.description, maxLines = 2, fontSize = 10.sp) }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            HomePlay(stringResource(R.string.home_watch_sound), onSound, Modifier.focusRequester(mainButton), icon = PillIcon.Sound)
            HomeSecondary(stringResource(R.string.home_guide), onGuide)
            HomeSecondary(stringResource(R.string.home_all_news), onAll)
            if (canSwitch) Text(stringResource(R.string.home_next_channel), color = ShashaColors.TextFaint, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp), modifier = Modifier.padding(start = 7.dp))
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
}

/** Running layout state while the strip is built: whether a row is the first after the hero or after an opener. */
private class Strip(var rows: Int = 0, var afterOpener: Boolean = false)

/** What the newer rows need from the screen: the day chip, My list, play and back to top. */
private class HomeExtras(
    val day: TonightDay,
    val setDay: (TonightDay) -> Unit,
    val listKeys: Set<String>,
    val toggleList: (TitleRef, String?) -> Unit,
    val playTitle: (TitleRef) -> Unit,
    /** The row that holds focus; the others dim a little so the eye lands on it. Null while the hero has focus. */
    val focusedRow: MutableState<String?>,
)

/** Rows other than the focused one sit back a little (1 → 0.7). */
@Composable
private fun Modifier.rowFocus(key: String, x: HomeExtras): Modifier {
    val target = if (x.focusedRow.value.let { it == null || it == key }) 1f else 0.7f
    val alpha by androidx.compose.animation.core.animateFloatAsState(target, tween(Tokens.Motion.BackdropFadeMs / 2), label = "row-dim")
    return onFocusChanged { if (it.hasFocus) x.focusedRow.value = key }.graphicsLayer { this.alpha = alpha }
}

/**
 * One chapter (Home-Full): an opener (not for the first chapter, which follows the hero, nor for Continue
 * watching), then its rows. Rows are 32 dp apart, openers get 28 dp more air; empty rows and chapters hide.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
private fun LazyListScope.chapter(
    ch: HomeChapter,
    s: HomeUiState,
    strip: Strip,
    rowSpec: BringIntoViewSpec,
    time: (Long) -> String,
    onFocus: (Ambient) -> Unit,
    keyTick: () -> Unit,
    onNav: (RailDest) -> Unit,
    onPlay: (ContinueItem) -> Unit,
    onDetails: (TitleRef) -> Unit,
    onChannel: (String) -> Unit,
    options: (TitleRef, String?) -> List<RemoteOption>,
    x: HomeExtras,
) {
    // The first chapter that shows anything follows the hero directly, without an opener.
    val first = strip.rows == 0
    fun opener(label: Int, line: @Composable () -> String?, color: Color, live: Boolean) {
        if (first || ch == HomeChapter.CONTINUE) return
        strip.afterOpener = true
        item(key = "h-$ch") { ChapterOpener(stringResource(label), line(), color, live) }
    }
    /** A row: header, then a lazy row of cards; spacing from the board. */
    fun row(key: String, header: @Composable () -> Unit, cards: LazyListScope.() -> Unit) {
        val top = when {
            strip.rows == 0 -> 0.dp
            strip.afterOpener -> 16.dp
            else -> 32.dp
        }
        strip.rows++
        strip.afterOpener = false
        item(key = key) {
            Column(Modifier.padding(top = top).rowFocus(key, x), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                header()
                CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                    LazyRow(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(11.dp), contentPadding = PaddingValues(end = 48.dp, top = 6.dp, bottom = 6.dp), content = cards)
                }
            }
        }
    }
    /** A row without a card strip (Spotlight): same spacing as [row]. */
    fun block(key: String, content: @Composable () -> Unit) {
        val top = when {
            strip.rows == 0 -> 0.dp
            strip.afterOpener -> 16.dp
            else -> 32.dp
        }
        strip.rows++
        strip.afterOpener = false
        item(key = key) { Box(Modifier.padding(top = top).rowFocus(key, x)) { content() } }
    }
    val viewAll = @Composable { stringResource(R.string.home_view_all) }
    fun spotlight() {
        val sp = s.spotlight ?: return
        block("spotlight") {
            val m = sp.item
            val meta = listOfNotNull(m.year?.toString(), m.genres.firstOrNull(), runtimeLabel(sp.runtimeMin), m.scoreLabel()?.let { "★ $it" }).joinToString(" · ")
            SpotlightBanner(sp, meta, m.ref.key in x.listKeys, { x.playTitle(m.ref) }, { x.toggleList(m.ref, m.poster) }, { keyTick(); onFocus(Ambient(m.ref.key, m.backdrop ?: m.poster)) })
        }
    }
    fun posters(key: String, title: Int, reason: Int, list: List<LibraryItem>, dest: RailDest, titleText: (@Composable () -> String)? = null, badge: (@Composable (LibraryItem) -> Triple<String, Color, Color>?)? = null) {
        if (list.isEmpty()) return
        row(key, { RowHeader(titleText?.invoke() ?: stringResource(title), stringResource(reason), viewAll()) }) {
            items(list, key = { it.ref.key }) { m ->
                val b = badge?.invoke(m)
                HomePoster(m, { onDetails(m.ref) }, { keyTick(); onFocus(Ambient(m.ref.key, m.backdrop ?: m.poster)) }, Modifier.remoteOptions(options(m.ref, m.poster)),
                    badge = b?.first, badgeBg = b?.second ?: ShashaColors.Glass88, badgeFg = b?.third ?: ShashaColors.TextPrimary)
            }
            item(key = "all") { ViewAllTile(98.dp, 147.dp) { onNav(dest) } }
        }
    }
    fun landscape(key: String, title: Int, reason: Int, list: List<LibraryItem>, dest: RailDest) {
        if (list.isEmpty()) return
        row(key, { RowHeader(stringResource(title), stringResource(reason), viewAll()) }) {
            items(list, key = { it.ref.key }) { m ->
                LandscapeCard(m.title, listOfNotNull(m.genres.firstOrNull(), m.year?.toString()).joinToString(" · ").ifEmpty { null }, m.backdrop ?: m.poster, m.ref.key,
                    190.dp, 107.dp, { onDetails(m.ref) }, Modifier.remoteOptions(options(m.ref, m.poster)), radius = 8.dp, titleSize = 10.sp,
                    onFocused = { keyTick(); onFocus(Ambient(m.ref.key, m.backdrop ?: m.poster)) })
            }
            item(key = "all") { ViewAllTile(120.dp, 107.dp) { onNav(dest) } }
        }
    }
    when (ch) {
        HomeChapter.CONTINUE -> if (s.cont.isNotEmpty()) row("continue", {
            RowHeader(stringResource(R.string.home_continue), pluralStringResource(R.plurals.home_in_progress, s.cont.size, s.cont.size))
        }) {
            items(s.cont, key = { it.progress.itemKey }) { c ->
                ContinueCard(c, continueSub(c), sourceKindLabel(c.sourceKind), { onPlay(c) }, { keyTick(); onFocus(Ambient(c.ref.key, c.progress.backdrop ?: c.progress.poster)) },
                    Modifier.remoteOptions(options(c.ref, c.progress.poster)))
            }
        }
        HomeChapter.SPORTS -> {
            if (s.games.isEmpty() && s.sportsChannels.isEmpty()) return
            opener(R.string.home_ch_sports, {
                val n = s.games.count { it.followed && it.game.status == GameStatus.LIVE }
                if (n > 0) pluralStringResource(R.plurals.home_games_live, n, n) else stringResource(R.string.home_line_sports)
            }, ShashaColors.Live, live = s.games.any { it.game.status == GameStatus.LIVE })
            if (s.games.isNotEmpty()) row("games", {
                RowHeader(stringResource(if (s.games.any { it.followed }) R.string.home_row_your_games else R.string.home_row_games_today), stringResource(R.string.home_why_games), stringResource(R.string.home_all_sports_link))
            }) {
                items(s.games, key = { it.game.id }) { g ->
                    GameCard(g, time(g.game.kickoffMs), onClick = { g.best?.let { onChannel(it.channel.key) } ?: onNav(RailDest.Sports) }, onFocused = { keyTick(); onFocus(Ambient("game-" + g.game.id, null, title = false)) })
                }
                item(key = "all") { ViewAllTile(120.dp, 103.dp) { onNav(RailDest.Sports) } }
            }
            if (s.sportsChannels.isNotEmpty()) row("sports-ch", { RowHeader(stringResource(R.string.home_row_sports_channels), stringResource(R.string.home_why_sports_ch)) }) {
                items(s.sportsChannels, key = { it.channel.key }) { c -> LiveChannelCard(c, s.nowMs, time, { onChannel(c.channel.key) }) { keyTick(); onFocus(Ambient(c.channel.key, null, title = false)) } }
            }
        }
        HomeChapter.NEWS -> {
            if (s.news.isEmpty()) return
            opener(R.string.home_ch_news, { pluralStringResource(R.plurals.home_news_live, s.news.size, s.news.size) }, ShashaColors.Live, live = true)
            row("news", { RowHeader(stringResource(R.string.home_row_your_news), stringResource(R.string.home_why_your_news), stringResource(R.string.home_all_news_link)) }) {
                items(s.news, key = { it.channel.key }) { c -> ChannelTile(c, { onChannel(c.channel.key) }) { keyTick(); onFocus(Ambient(c.channel.key, null, title = false)) } }
                item(key = "all") { ViewAllTile(62.dp, 58.dp) { onNav(RailDest.Live) } }
            }
        }
        HomeChapter.LIVE -> {
            if (s.live.isEmpty() && s.tonight.isEmpty() && s.spotlight == null) return
            opener(R.string.home_ch_live, { stringResource(R.string.home_line_live) }, ShashaColors.Live, live = true)
            // Your channels: favourites, then what the profile watches most; one press tunes in.
            if (s.live.isNotEmpty()) row("live", { RowHeader(stringResource(R.string.home_row_your_channels), stringResource(R.string.home_why_your_channels), stringResource(R.string.home_all_channels_link)) }) {
                items(s.live, key = { it.channel.key }) { c -> ChannelTile(c, { onChannel(c.channel.key) }) { keyTick(); onFocus(Ambient(c.channel.key, null, title = false)) } }
                item(key = "all") { ViewAllTile(62.dp, 58.dp) { onNav(RailDest.Live) } }
            }
            if (s.tonight.isNotEmpty()) {
                val shown = s.tonight.forDay(x.day, s.nowMs, s.midnightMs)
                row("tonight", {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        RowHeader(stringResource(R.string.home_row_on_tonight), stringResource(R.string.home_why_tonight), stringResource(R.string.home_all_guide_link))
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            TonightDay.entries.forEach { d -> HomeChip(stringResource(d.label), d == x.day, { x.setDay(d) }, live = d == TonightDay.NOW) }
                        }
                    }
                }) {
                    if (shown.isEmpty()) item(key = "none") {
                        Box(Modifier.size(300.dp, 28.dp), contentAlignment = Alignment.CenterStart) {
                            Text(stringResource(R.string.home_tonight_empty), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp))
                        }
                    }
                    items(shown, key = { it.channel.key + "@" + it.startMs }) { g ->
                        GuideCard(g, s.nowMs, s.midnightMs, time, { if (g.onAt(s.nowMs)) onChannel(g.channel.key) else onNav(RailDest.Guide) }) { keyTick(); onFocus(Ambient(g.channel.key + g.startMs, g.image, title = false)) }
                    }
                    if (shown.isNotEmpty()) item(key = "all") { ViewAllTile(120.dp, 107.dp) { onNav(RailDest.Guide) } }
                }
            }
            spotlight()
        }
        HomeChapter.MOVIES -> {
            val spot = HomeChapter.LIVE !in s.chapters && s.spotlight != null
            if (s.newest.isEmpty() && s.because.isEmpty() && s.rated.isEmpty() && !spot) return
            opener(R.string.home_ch_movies, { stringResource(R.string.home_line_movies) }, ShashaColors.Stremio, live = false)
            if (spot) spotlight()
            s.becauseOf?.let { name -> posters("because", 0, R.string.home_why_because, s.because, RailDest.Movies, titleText = { stringResource(R.string.home_row_because, name) }) }
            posters("movies", R.string.home_row_new_sources, R.string.home_why_new_sources, s.newest, RailDest.Movies,
                badge = { Triple(stringResource(R.string.home_badge_new), ShashaColors.Accent, ShashaColors.Bg) })
            posters("rated", R.string.home_row_rated, R.string.home_why_rated, s.rated, RailDest.Movies,
                badge = { m -> m.scoreLabel()?.let { Triple("★ $it", ShashaColors.Glass88, ShashaColors.Warning) } })
        }
        HomeChapter.SERIES -> {
            if (s.series.isEmpty()) return
            opener(R.string.home_ch_series, { stringResource(R.string.home_line_series) }, ShashaColors.Accent, live = false)
            landscape("series", R.string.home_row_new_series, R.string.home_why_series, s.series, RailDest.Series)
        }
        HomeChapter.DOCUMENTARIES -> {
            if (s.docs.isEmpty()) return
            opener(R.string.home_ch_docs, { stringResource(R.string.home_line_docs) }, ShashaColors.Success, live = false)
            landscape("docs", R.string.home_row_docs, R.string.home_why_docs, s.docs, RailDest.Movies)
        }
        HomeChapter.POPULAR -> {
            if (s.topRated.size < 3 && s.watchAgain.isEmpty()) return
            opener(R.string.home_ch_popular, { stringResource(R.string.home_line_popular) }, ShashaColors.Accent, live = false)
            if (s.topRated.size >= 3) row("top10", { RowHeader(stringResource(R.string.home_row_top10), stringResource(R.string.home_why_top10)) }) {
                itemsIndexed(s.topRated, key = { _, m -> m.ref.key }) { i, m ->
                    TopTenCard(i + 1, m, { onDetails(m.ref) }) { keyTick(); onFocus(Ambient(m.ref.key, m.backdrop ?: m.poster)) }
                }
            }
            if (s.watchAgain.isNotEmpty()) row("again", { RowHeader(stringResource(R.string.home_row_watch_again), stringResource(R.string.home_why_watch_again)) }) {
                items(s.watchAgain, key = { "w-" + it.ref.key }) { w ->
                    WatchAgainCard(w, stringResource(if (w.series) R.string.vod_series else R.string.vod_movie), sourceKindLabel(w.sourceKind), { onDetails(w.ref) },
                        { keyTick(); onFocus(Ambient(w.ref.key, w.image)) }, Modifier.remoteOptions(options(w.ref, w.image)))
                }
            }
        }
        HomeChapter.KIDS -> {
            if (s.newest.isEmpty() && s.series.isEmpty()) return
            opener(R.string.home_ch_kids, { stringResource(R.string.home_line_kids) }, ShashaColors.Warning, live = false)
            posters("kids-movies", R.string.home_row_new_movies, R.string.home_why_movies, s.newest, RailDest.Movies)
            landscape("kids-series", R.string.home_row_new_series, R.string.home_why_series, s.series, RailDest.Series)
        }
        HomeChapter.ADDONS -> Unit // Stremio catalog rows: next step (Discover already shows them).
    }
}

/** "S2 · E4" or "Movie · 2024" under a Continue watching title. */
@Composable
private fun continueSub(c: ContinueItem): String {
    val p = c.progress
    return if (p.season != null) stringResource(R.string.vod_episode_code, p.season, p.episode ?: 0) else stringResource(R.string.vod_movie)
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

/** Title hero (Home-Film): two-part kicker, lettered title up to 150 px, meta, plot, Play / More info / + pills. */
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
    Column(Modifier.padding(top = 75.dp).width(470.dp)) {
        val kicker = when {
            p == null -> stringResource(R.string.home_kicker_new_week)
            p.positionMs <= 0 -> stringResource(R.string.home_kicker_next_episode)
            else -> stringResource(R.string.home_kicker_continue)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Kicker(kicker, if (series) ShashaColors.KickerSeries else ShashaColors.Stremio, dot = false)
            d?.metaFrom?.let {
                Box(Modifier.size(3.dp).background(ShashaColors.TextMuted, androidx.compose.foundation.shape.CircleShape))
                Kicker(it, ShashaColors.TextSecondary, dot = false)
            }
        }
        // 150 px for a short title, smaller as it grows, two lines at most.
        val size = when { h.title.length <= 10 -> 75.sp; h.title.length <= 18 -> 58.sp; else -> 44.sp }
        Box(Modifier.padding(top = 6.dp)) { HeroTitle(h.title, size = size, maxLines = if (size < 50.sp) 2 else 1) }
        val length = if (series) d?.seasons?.size?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.vod_seasons, it, it) } else runtimeLabel(d?.runtimeMin)
        Box(Modifier.padding(top = 10.dp)) {
            DotMeta(listOfNotNull(d?.yearLabel ?: d?.year?.toString(), length, d?.genres?.take(2)?.joinToString(", ")?.ifEmpty { null }), tags = listOfNotNull(d?.quality?.let(::qualityLabel)))
        }
        Box(Modifier.padding(top = 8.dp)) {
            Synopsis(p?.let { d?.episodes?.firstOrNull { e -> e.season == it.season && e.episode == it.episode }?.overview } ?: d?.plot, maxLines = 2, fontSize = 10.sp, width = 360.dp)
        }
        if (p != null && p.positionMs > 0) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                ProgressLine(h.cont.share, Modifier.width(140.dp), rounded = true)
                val left = leftLabel(h.cont.remainingMs)
                Text(if (p.season != null) stringResource(R.string.vod_episode_code, p.season, p.episode ?: 0) + " · " + left else left,
                    color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
            }
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            val cta = when {
                p == null -> stringResource(R.string.vod_play)
                p.season != null && p.positionMs <= 0 -> stringResource(R.string.vod_play_episode, p.season, p.episode ?: 0)
                p.season != null -> stringResource(R.string.vod_resume_episode, p.season, p.episode ?: 0)
                else -> stringResource(R.string.vod_resume)
            }
            HomePlay(cta, { onPlay(h) }, Modifier.focusRequester(mainButton), big = true)
            HomeSecondary(stringResource(R.string.home_more_info), { onDetails(h.ref) }, big = true)
            ListButton(inList, onToggleList, Modifier.size(32.dp))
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


