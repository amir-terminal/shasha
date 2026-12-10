package app.shasha.tv.ui.screens.vod

import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.composed
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.foundation.layout.widthIn
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.model.VodType
import app.shasha.core.service.HeroKind
import app.shasha.core.service.HomeChapter
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.core.sports.EventImportance
import app.shasha.core.sports.EventSkin
import app.shasha.core.sports.RowFilter
import app.shasha.core.sports.RowFilters
import app.shasha.tv.R
import app.shasha.tv.data.ContinueItem
import app.shasha.tv.data.LibraryItem
import app.shasha.tv.data.TitleDetails
import app.shasha.tv.data.TitleRef
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.platform.RemoteAction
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
        // Fully in view (above the hint bar): stay put, so the page never moves for a row the eye can already
        // see, as on board 3.3 where the first row and the strip sit under the hero. Cut off: up to the pivot.
        return if (offset >= 0f && offset + size <= containerSize) 0f else offset - pivot
    }
}

private const val CAROUSEL_MS = 8_000L
private const val PREVIEW_GRACE_MS = 1_500L

/**
 * 03-01 Home, ordered for the profile: the hero leads with what this profile cares about (a game on a Sport
 * Home, a title on a Movies Home), then one strip of rows in [HomeChapter] order. The page takes the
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
    onEditHome: () -> Unit = {},
    /** 3.3 clash: both games side by side, sound on tile [audio]. */
    onMultiview: (first: String, second: String, audio: Int) -> Unit = { _, _, _ -> },
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val details by vm.details.collectAsStateWithLifecycle()
    val listKeys by vm.listKeys.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val time = rememberTimeFormat(settings?.clock ?: ClockFormat.AUTO)
    val reduceMotion = LocalReduceMotion.current

    // Title hero: Continue watching first, then recently added; a slow carousel while nothing is pressed.
    val heroes = remember(state.cont, state.newest) { (state.cont.take(4).map { it.hero() } + state.newest.take(3).map { it.hero() }).distinctBy { it.ref.key } }
    var heroIndex by rememberSaveable { mutableIntStateOf(0) }
    val hero = heroes.getOrNull(heroIndex % heroes.size.coerceAtLeast(1))
    LaunchedEffect(hero?.ref?.key) { hero?.let { vm.focus(it.ref) } }
    var keyTick by remember { mutableIntStateOf(0) }
    val heroKind = state.heroKind
    // Game hero: turns through the games that may lead, like the title carousel.
    var gameIndex by rememberSaveable { mutableIntStateOf(0) }
    val slides = state.heroSlides
    val shownSlide = slides.getOrNull(gameIndex % slides.size.coerceAtLeast(1))
    val shownGame = shownSlide?.item ?: state.heroGame
    // 10.1: a game that hasn't started gets the Match night hero; its own night stadium replaces the sport scene.
    val matchNight = heroKind == HeroKind.GAME && shownSlide?.matchNight() == true
    var tabsFocused by remember { mutableStateOf(false) }
    // Where the slide tabs start and the top-right group (switch hint, clock, profile) begins, in root pixels.
    var tabsLeftPx by remember { mutableStateOf(0f) }
    var topRightLeftPx by remember { mutableStateOf(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val listState = rememberLazyListState()
    val atTop by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 120 } }
    var heroFocused by remember { mutableStateOf(false) }
    val heroButton = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    // Turning the slide while a hero button has focus: a slide of another kind (clash ↔ match night) brings
    // other buttons, so the focused one goes away. Focus then lands on the new hero's main button, not the rail.
    fun turnSlide(to: Int) {
        val keep = heroFocused && !tabsFocused
        gameIndex = to
        if (keep) scope.launch {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            if (!heroFocused) runCatching { heroButton.requestFocus() }
        }
    }
    // The carousel only turns while the hero is on screen and nothing is being pressed.
    LaunchedEffect(heroes.size, slides.size, keyTick, reduceMotion, atTop, heroKind, tabsFocused, gameIndex) {
        if (reduceMotion || !atTop) return@LaunchedEffect
        when (heroKind) {
            HeroKind.TITLE -> if (heroes.size > 1) while (true) { kotlinx.coroutines.delay(CAROUSEL_MS); heroIndex = (heroIndex + 1) % heroes.size }
            // Still while the slide tabs have focus: the viewer is choosing.
            HeroKind.GAME -> if (slides.size > 1 && !tabsFocused) { kotlinx.coroutines.delay(CAROUSEL_MS); turnSlide((gameIndex + 1) % slides.size) }
        }
    }
    var pageFocused by remember { mutableStateOf(false) }
    var ambient by remember { mutableStateOf<Ambient?>(null) }
    var tonightDay by rememberSaveable { mutableStateOf(TonightDay.ALL) }
    val focusedRow = remember { mutableStateOf<String?>(null) }
    val rowFilters = remember { androidx.compose.runtime.mutableStateMapOf<app.shasha.core.sports.SportKind, RowFilter>() }
    // Game panel (04-04): open over Home; Back returns focus to the card (or hero button) that opened it.
    var panelGameId by rememberSaveable { mutableStateOf<String?>(null) }
    var returnTo by rememberSaveable { mutableStateOf<String?>(null) }
    val gameReturn = remember { FocusRequester() }
    val gameDetail by vm.gameDetail.collectAsStateWithLifecycle()
    val pausedUntil by vm.scoresPausedUntil.collectAsStateWithLifecycle()
    val clockTime = rememberTimeFormat(settings?.clock ?: ClockFormat.AUTO, withPeriod = true)
    val paused: (Game) -> String? = { g -> pausedUntil[g.sport]?.let(clockTime) }
    LaunchedEffect(panelGameId) { panelGameId?.let(vm::loadGame) }
    // The panel shows the card's game with the events and stats the detail request brought.
    val panelGame = panelGameId?.let { id -> state.games.firstOrNull { it.game.id == id } ?: slides.flatMap { listOfNotNull(it.item, it.partner) }.firstOrNull { it.game.id == id } }
        ?.let { item -> gameDetail[item.game.id]?.let { d -> item.copy(game = item.game.copy(events = d.events.ifEmpty { item.game.events }, stats = d.stats.ifEmpty { item.game.stats }, lineups = d.lineups.ifEmpty { item.game.lineups }, clock = d.clock ?: item.game.clock)) } ?: item }
    fun watchGame(item: GameItem, c: GameChannel) { vm.watchGame(item, c); onChannel(c.channel.key) }
    fun openGame(item: GameItem, from: String) { returnTo = from; panelGameId = item.game.id }


    fun play(h: HeroItem) {
        val p = h.cont?.progress
        onPlay(h.ref, p?.season ?: -1, p?.episode ?: -1)
    }

    val addLabel = stringResource(R.string.vod_add_to_list)
    val removeLabel = stringResource(R.string.vod_remove_from_list)
    val detailsLabel = stringResource(R.string.vod_details)
    val searchLabel = stringResource(R.string.hint_search)
    val editHomeLabel = stringResource(R.string.home_opt_edit_home)
    val remindLabel = stringResource(R.string.wk_remind)
    val remindOffLabel = stringResource(R.string.home_game_remind_off)
    val gameDetailsLabel = stringResource(R.string.sp_act_details)
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    /** 3.3: a game still to come with a channel takes a reminder in one press. */
    fun remindable(g: GameItem) = g.game.status == app.shasha.core.sports.GameStatus.SCHEDULED && g.best != null
    fun itemOptions(ref: TitleRef, poster: String?) = listOf(
        RemoteOption(if (ref.key in listKeys) removeLabel else addLabel, colorKey = ColorKey.Blue) { vm.toggleList(ref, poster) },
        RemoteOption(detailsLabel) { onDetails(ref) },
    )
    RemoteActions(
        options = listOfNotNull(
            hero?.takeIf { heroKind == HeroKind.TITLE }?.let { h -> RemoteOption(if (h.ref.key in listKeys) removeLabel else addLabel, colorKey = ColorKey.Blue) { vm.toggleList(h.ref, h.poster) } },
            RemoteOption(searchLabel, colorKey = ColorKey.Yellow, onSelect = onSearch),
            // 10.5: Hold OK › Edit Home (Menu key too); kids profiles keep Home as it is.
            RemoteOption(editHomeLabel, onSelect = onEditHome).takeIf { profile?.kids != true },
        ),
        onAction = { a ->
            keyTick++
            when {
                a == RemoteAction.Search -> { onSearch(); true }
                else -> false
            }
        },
    )

    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    MenuShell(
        // The match panel sits over the rail and hint bar, so its scrim quiets the whole screen.
        overlay = {
            panelGame?.let { g ->
                GamePanel(g, time(g.game.kickoffMs), paused(g.game), onWatch = { c -> panelGameId = null; watchGame(g, c) }, onAllSports = { panelGameId = null; onNavigate(RailDest.Sports) },
                    onClose = {
                        panelGameId = null
                        scope.launch {
                            kotlinx.coroutines.delay(32)
                            runCatching { if (returnTo == HERO_RETURN) heroButton.requestFocus() else gameReturn.requestFocus() }
                        }
                    })
            }
        },
        active = RailDest.Home,
        backdrop = PlaceholderArt.backdropFor("home"),
        hints = listOf(
            Hint(HintKey.Ok, stringResource(if (hero?.cont != null && heroKind == HeroKind.TITLE) R.string.home_hint_resume else R.string.hint_open)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
        ) + listOfNotNull(
            // My list only applies to titles: no Blue hint on channels, games or a game hero.
            Hint(HintKey.Colour(ColorKey.Blue), addLabel).takeIf { if (heroFocused || !pageFocused) heroKind == HeroKind.TITLE else ambient?.title == true },
        ) + listOf(
            Hint(HintKey.Mic, searchLabel),
            Hint(HintKey.Pill(if (ltr) "◀" else "▶"), stringResource(R.string.hint_menu)),
        ) + listOfNotNull(
            Hint(HintKey.Pill(stringResource(R.string.home_hint_hold_ok)), editHomeLabel).takeIf { profile?.kids != true },
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        background = {
            Box(Modifier.fillMaxSize().background(ShashaColors.Bg))
            Crossfade(atTop, animationSpec = tween(Tokens.Motion.BackdropFadeMs), label = "home-layer") { top ->
                Box(Modifier.fillMaxSize()) {
                    when {
                        top && heroKind == HeroKind.GAME && shownGame != null -> Crossfade(shownGame.game.id, animationSpec = tween(Tokens.Motion.BackdropFadeMs), label = "scene") { id ->
                            val s = slides.firstOrNull { it.id == id }
                            val g = s?.item ?: shownGame
                            if (s?.games != null) GamesScene(Modifier.fillMaxSize())
                            else if (s != null && s.matchNight() && s.skin == EventSkin.FIGHT_NIGHT) FightScene(Modifier.fillMaxSize())
                            else if (s != null && s.matchNight() && s.skin == EventSkin.MATCH_NIGHT) MatchNightScene(EventImportance.mood(g.game, java.time.ZoneId.systemDefault()), Modifier.fillMaxSize())
                            else SportScene(g.game.sport, g.game.home.tone(), g.game.away.tone(), Modifier.fillMaxSize())
                        }
                        top -> Crossfade(hero?.ref?.key, animationSpec = tween(Tokens.Motion.BackdropFadeMs), label = "home-backdrop") { key ->
                            val h = heroes.firstOrNull { it.ref.key == key }
                            VodArt(h?.backdrop ?: h?.let { details[it.ref.key]?.backdrop }, key ?: "home", poster = false, 960.dp, 540.dp, Modifier.fillMaxSize(), fallback = h?.poster)
                        }
                        // Below the hero the page takes the colour of the focused card: a tiny copy stretched up is a cheap blur on every API level.
                        else -> Crossfade(ambient, animationSpec = tween(Tokens.Motion.BackdropFadeMs), label = "home-ambient") { a ->
                            VodArt(a?.image, a?.key ?: "home", poster = false, 32.dp, 18.dp, Modifier.fillMaxSize().blur(48.dp))
                        }
                    }
                    if (top && !(matchNight && shownSlide?.skin == EventSkin.MATCH_NIGHT)) HeroScrims() else if (!top) Box(Modifier.fillMaxSize().background(ShashaColors.Bg.copy(alpha = .62f)))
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
                            // Heights put the first row header where each board has it (318 / 356 dp); a live game's
                            // timeline adds 44 dp, or its buttons would sit under the first row.
                            val heroHeight = when {
                                // Every game slide is as tall, so the rows below don't move when the carousel turns.
                                heroKind == HeroKind.GAME && shownGame != null -> GAME_HERO_HEIGHT
                                else -> TITLE_HERO_HEIGHT
                            }
                            Box(Modifier.fillMaxWidth().height(heroHeight).onFocusChanged {
                                val was = heroFocused
                                heroFocused = it.hasFocus
                                if (it.hasFocus) focusedRow.value = null
                                // Coming back up from a row: show all of the hero again (not on moves between its buttons).
                                if (it.hasFocus && !was && (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)) scope.launch { listState.animateScrollToItem(0) }
                            }) {
                                if (heroKind == HeroKind.GAME && slides.isNotEmpty()) {
                                    SlideTabs(slides, gameIndex % slides.size, time, CAROUSEL_MS, running = atTop && !reduceMotion && !tabsFocused && slides.size > 1,
                                        onPick = { gameIndex = it }, onFocused = { tabsFocused = it },
                                        // One header row as on the board (10.1): the tabs end before the switch hint and clock.
                                        // Down from any tab goes to the hero's main button, not the nearest button or tile under it.
                                        modifier = Modifier.padding(top = 22.dp).focusProperties { down = heroButton }
                                            .onGloballyPositioned { tabsLeftPx = it.positionInRoot().x }
                                            .then(if (topRightLeftPx > tabsLeftPx) Modifier.widthIn(max = with(density) { (topRightLeftPx - tabsLeftPx).toDp() } - 9.dp) else Modifier))
                                } else Greeting(state, Modifier.padding(top = 29.dp))
                                // The hero holds the screen down to the first row: its content moves down with it (tabs stay on top).
                                val shift = if (heroKind == HeroKind.GAME && shownGame != null) GAME_HERO_SHIFT else TITLE_HERO_SHIFT
                                // A new slide's words ease in (fade, a 4 dp rise) as its backdrop crossfades; the same
                                // composables stay, so the focused button keeps focus through the change.
                                val slideKey = if (heroKind == HeroKind.GAME) shownGame?.game?.id else hero?.ref?.key
                                val entry = remember { androidx.compose.animation.core.Animatable(1f) }
                                LaunchedEffect(slideKey) {
                                    if (reduceMotion) { entry.snapTo(1f); return@LaunchedEffect }
                                    entry.snapTo(0f)
                                    entry.animateTo(1f, tween(Tokens.Motion.BackdropFadeMs, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                                }
                                val rise = with(density) { 4.dp.toPx() }
                                Box(Modifier.fillMaxSize().padding(top = shift).graphicsLayer { alpha = entry.value; translationY = (1f - entry.value) * rise }) {
                                when {
                                    heroKind == HeroKind.GAME && shownSlide?.games != null -> MedalHero(shownSlide.games, state.nowMs, time, heroButton,
                                        // No source yet, so no channels per event: the closest screens.
                                        onWatch = { onNavigate(RailDest.Live) }, onLive = { onNavigate(RailDest.Sports) },
                                        onNext = if (slides.size > 1) ({ turnSlide((gameIndex + 1) % slides.size) }) else null)
                                    heroKind == HeroKind.GAME && shownSlide?.reason == app.shasha.core.sports.HeroReason.Clash && shownSlide.partner != null -> ClashHero(
                                        shownSlide, slides.filter { it.id != shownSlide.id }, state.follows, time, heroButton,
                                        onMultiview = { audio ->
                                            val a = shownSlide.item.best?.channel?.key
                                            val b = shownSlide.partner.best?.channel?.key
                                            when {
                                                a != null && b != null -> onMultiview(a, b, audio)
                                                a == null -> openGame(shownSlide.item, HERO_RETURN)
                                                else -> openGame(shownSlide.partner, HERO_RETURN)
                                            }
                                        },
                                        onOnly = { shownSlide.item.best?.let { watchGame(shownSlide.item, it) } ?: openGame(shownSlide.item, HERO_RETURN) },
                                        onPin = vm::pinTeam,
                                        onNext = if (slides.size > 1) ({ turnSlide((gameIndex + 1) % slides.size) }) else null)
                                    matchNight && shownSlide != null && shownSlide.skin == EventSkin.FIGHT_NIGHT -> FightHero(
                                        shownSlide, state.fights[shownSlide.id], time, heroButton,
                                        reminded = if (remindable(shownSlide.item)) vm.reminderKey(shownSlide.item) in reminders else null,
                                        onWatch = { shownSlide.item.best?.let { watchGame(shownSlide.item, it) } ?: openGame(shownSlide.item, HERO_RETURN) },
                                        onRemind = { vm.toggleReminder(shownSlide.item) },
                                        onFullCard = { onNavigate(RailDest.Sports) },
                                        onMore = { openGame(shownSlide.item, HERO_RETURN) },
                                        onNext = if (slides.size > 1) ({ turnSlide((gameIndex + 1) % slides.size) }) else null)
                                    matchNight && shownSlide != null -> MatchNightHero(withFacts(shownSlide, state.matchFacts[shownSlide.id]), time, heroButton,
                                        onWatch = { shownSlide.item.best?.let { watchGame(shownSlide.item, it) } ?: openGame(shownSlide.item, HERO_RETURN) },
                                        onMore = { openGame(shownSlide.item, HERO_RETURN) },
                                        onPartner = { shownSlide.partner?.let { p -> p.best?.let { watchGame(p, it) } ?: openGame(p, HERO_RETURN) } },
                                        onNext = if (slides.size > 1) ({ turnSlide((gameIndex + 1) % slides.size) }) else null)
                                    heroKind == HeroKind.GAME && shownGame != null -> GameHero(shownGame, time(shownGame.game.kickoffMs), paused(shownGame.game), heroButton, slides.size, gameIndex % slides.size.coerceAtLeast(1),
                                        onWatch = { shownGame.best?.let { watchGame(shownGame, it) } ?: openGame(shownGame, HERO_RETURN) },
                                        onCentre = { openGame(shownGame, HERO_RETURN) }, onAll = { onNavigate(RailDest.Sports) })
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
                        }
                        val strip = Strip()
                        val extras = HomeExtras(tonightDay, { tonightDay = it }, listKeys, vm::toggleList, { onPlay(it, -1, -1) }, focusedRow, rowFilters)
                        // 10.5: the profile's row order; the first sport row is the full one, later ones are strips.
                        val firstSport = state.rows.firstOrNull { it is app.shasha.core.service.HomeRowId.Sport }
                        state.rows.forEach { id ->
                            val ch = when (id) { is app.shasha.core.service.HomeRowId.Chapter -> id.chapter; is app.shasha.core.service.HomeRowId.Sport -> HomeChapter.SPORTS }
                            chapter(ch, state, strip, outerSpec, time, onFocus = { ambient = it }, keyTick = { keyTick++ }, onNav = onNavigate,
                                onPlay = play2(onPlay), onDetails = onDetails, onChannel = onChannel, options = ::itemOptions, x = extras,
                                onGame = { g -> if (remindable(g)) vm.toggleReminder(g) else openGame(g, g.game.id) },
                                gameFocus = { gid -> if (gid == returnTo) Modifier.focusRequester(gameReturn) else Modifier },
                                reminded = { g -> if (remindable(g)) vm.reminderKey(g) in reminders else null },
                                sport = (id as? app.shasha.core.service.HomeRowId.Sport)?.sport, firstSport = id == firstSport,
                                gameOptions = { g -> listOfNotNull(
                                    // The long-press menu keeps the panel one press away, and the reminder for games still to come.
                                    if (remindable(g)) RemoteOption(if (vm.reminderKey(g) in reminders) remindOffLabel else remindLabel, colorKey = ColorKey.Blue) { vm.toggleReminder(g) } else null,
                                    RemoteOption(gameDetailsLabel) { openGame(g, g.game.id) },
                                ) })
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
                Modifier.padding(top = 25.dp, end = 48.dp).onGloballyPositioned { topRightLeftPx = it.positionInRoot().x },
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (heroKind == HeroKind.GAME && slides.size > 1) Text(stringResource(R.string.mn_switch_hint), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
                ClockText(settings?.clock ?: ClockFormat.AUTO)
                profile?.let { p -> val (tone, ink) = profileColors(p.colorIndex); ProfileDot(profileInitial(p.name), tone, ink) }
            }
        }
    }
    // A new slide may bring other buttons: keep focus on the hero's main button (not when choosing on the tabs).
    LaunchedEffect(gameIndex) {
        if (!heroFocused || tabsFocused) return@LaunchedEffect
        kotlinx.coroutines.delay(32)
        runCatching { heroButton.requestFocus() }
    }
    // First focus: the hero's main button.
    LaunchedEffect(state.loading, heroKind, hero != null) {
        if (state.loading || (pageFocused && !heroFocused)) return@LaunchedEffect
        kotlinx.coroutines.delay(48)
        runCatching { heroButton.requestFocus() }
    }
}

private const val HERO_RETURN = "hero"

/**
 * Home's hero holds the screen down to the first row; the second row starts below the screen's edge (owner's
 * call, 2026-12-07: the boards showed a second row). Heights put the first row's cards just above the hint bar.
 */
private val TITLE_HERO_HEIGHT = 372.dp
private val TITLE_HERO_SHIFT = 26.dp
private val GAME_HERO_SHIFT = 0.dp

/** Room one goal label needs on the timeline, in dp. */
private const val LABEL_GAP = 62f

private fun play2(onPlay: (TitleRef, Int, Int) -> Unit): (ContinueItem) -> Unit = { c -> onPlay(c.ref, c.progress.season ?: -1, c.progress.episode ?: -1) }

/** Greeting line: time of day, then the most important live thing for this profile. */
@Composable
private fun Greeting(state: HomeUiState, modifier: Modifier) {
    val hour = LocalTime.now().hour
    val greet = stringResource(when (hour) { in 5..11 -> R.string.home_greet_morning; in 12..17 -> R.string.home_greet_afternoon; else -> R.string.home_greet_evening })
    val liveGames = state.games.count { it.followed && it.game.status == GameStatus.LIVE }
    val live = if (liveGames > 0) pluralStringResource(R.plurals.home_games_live, liveGames, liveGames) else null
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
private fun GameHero(item: GameItem, kickoff: String, paused: String?, mainButton: FocusRequester, count: Int, index: Int, onWatch: () -> Unit, onCentre: () -> Unit, onAll: () -> Unit) {
    val g = item.game
    Box {
    // Score, timeline and channel sit on the buttons, which stay where every slide has them.
    Column(Modifier.padding(top = 66.dp).height(HERO_BUTTONS_TOP - 79.dp), verticalArrangement = Arrangement.Bottom) {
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
            // On the channel line, so the hero keeps its height: a frozen score must not pass for a live one.
            if (paused != null && g.status != GameStatus.FINISHED) ScoresPaused(stringResource(R.string.game_scores_paused_short, paused), Modifier.padding(start = 6.dp))
        }
        }
        Row(Modifier.padding(top = HERO_BUTTONS_TOP), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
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

internal fun sportName(kind: app.shasha.core.sports.SportKind): Int = when (kind) {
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
    app.shasha.core.sports.SportKind.BASEBALL -> R.string.sport_baseball
    app.shasha.core.sports.SportKind.HANDBALL -> R.string.sport_handball
    app.shasha.core.sports.SportKind.VOLLEYBALL -> R.string.sport_volleyball
    app.shasha.core.sports.SportKind.RUGBY -> R.string.sport_rugby
    app.shasha.core.sports.SportKind.AMERICAN_FOOTBALL -> R.string.sport_american_football
    app.shasha.core.sports.SportKind.GOLF -> R.string.sport_golf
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
        // Every goal gets a dot; a name only where it has room (home above the line, away below, clear of 0′ · HT · 90′).
        val taken = mutableListOf<Pair<Boolean, Dp>>(false to 0.dp, false to w / 2, false to w)
        g.events.filter { it.kind == app.shasha.core.sports.EventKind.GOAL }.sortedBy { it.minute }.forEach { e ->
            val x = w * (e.minute / len).coerceIn(0f, 1f)
            val home = e.teamId == g.home.id
            val tone = if (home) g.home.tone() else g.away.tone()
            Box(Modifier.padding(start = (x - 2.5.dp).coerceAtLeast(0.dp), top = 12.dp).size(5.dp).background(tone, RoundedCornerShape(50)).border(1.dp, ShashaColors.TextPrimary, RoundedCornerShape(50)))
            if (taken.none { (row, at) -> row == home && (x - at).value.let { it > -LABEL_GAP && it < LABEL_GAP } }) {
                taken += home to x
                Text("${e.minute}′ ${e.player}", color = if (home) ShashaColors.TextPrimary else ShashaColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp),
                    modifier = Modifier.padding(start = (x - 20.dp).coerceAtLeast(0.dp), top = if (home) 0.dp else 21.dp).widthIn(max = (LABEL_GAP - 4).dp))
            }
        }
        Box(Modifier.padding(start = (w * share - 4.dp).coerceAtLeast(0.dp), top = 10.5.dp)) { PulseDot(8.dp) }
    }
}


/** Running layout state while the strip is built: how many rows are in it so far. */
/** Rows laid so far; [afterSport] = the last one was a sport row (3.3: the next one follows it closely). */
/** Room left of a row's first card for its focus ring and 1.05 scale, which the row would otherwise clip. */
private val ROW_BLEED = 12.dp

/** Widens a row by [by] on the start side without moving it, so content padding of [by] keeps the cards in place. */
private fun Modifier.bleedStart(by: Dp): Modifier = layout { m, c ->
    val extra = by.roundToPx()
    val p = m.measure(if (c.hasBoundedWidth) c.copy(minWidth = c.minWidth + extra, maxWidth = c.maxWidth + extra) else c)
    layout((p.width - extra).coerceAtLeast(0), p.height) { p.placeRelative(-extra, 0) }
}

/**
 * Past a row's last card, Right (Left in Arabic) stays put: otherwise focus search finds the nearest thing that
 * way, often a hero button far above, and the page leaps up. Toward the rail and up or down still leave.
 */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.holdRowEnd(): Modifier = composed {
    val end = if (LocalLayoutDirection.current == LayoutDirection.Ltr) FocusDirection.Right else FocusDirection.Left
    focusProperties { onExit = { if (requestedFocusDirection == end) cancelFocusChange() } }
}

private class Strip(var rows: Int = 0, var afterSport: Boolean = false) {
    /** Space above the next row: none for the first, 6 dp for a sport strip under a sport row (12 dp with its card margin), else 32 dp. */
    fun nextTop(strip: Boolean = false): Dp = (if (rows == 0) 0.dp else if (afterSport && strip) 6.dp else 32.dp).also { afterSport = false }
}

/** What the newer rows need from the screen: the day chip, My list, play and back to top. */
private class HomeExtras(
    val day: TonightDay,
    val setDay: (TonightDay) -> Unit,
    val listKeys: Set<String>,
    val toggleList: (TitleRef, String?) -> Unit,
    val playTitle: (TitleRef) -> Unit,
    /** The row that holds focus; the others dim a little so the eye lands on it. Null while the hero has focus. */
    val focusedRow: MutableState<String?>,
    /** The chip picked on each sport row (All when none). */
    val filters: MutableMap<app.shasha.core.sports.SportKind, RowFilter>,
)

/** Rows other than the focused one sit back a little (1 → 0.7). */
@Composable
private fun Modifier.rowFocus(key: String, x: HomeExtras): Modifier {
    val target = if (x.focusedRow.value.let { it == null || it == key }) 1f else 0.7f
    val alpha by androidx.compose.animation.core.animateFloatAsState(target, tween(Tokens.Motion.BackdropFadeMs / 2), label = "row-dim")
    return onFocusChanged { if (it.hasFocus) x.focusedRow.value = key }.graphicsLayer { this.alpha = alpha }
}

/**
 * One chapter's rows. Home is one strip: rows follow each other 32 dp apart with no headings between
 * chapters, and empty rows hide.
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
    onGame: (GameItem) -> Unit,
    gameFocus: (String) -> Modifier,
    /** Null when the game can't take a reminder (started, or no channel); else whether it has one. */
    reminded: (GameItem) -> Boolean?,
    gameOptions: (GameItem) -> List<RemoteOption>,
    /** For the Sports chapter: the one sport's row to lay out (null = all), and whether it is Home's first sport row. */
    sport: app.shasha.core.sports.SportKind? = null,
    firstSport: Boolean = true,
) {
    /** A row: header, then a lazy row of cards; spacing from the board. */
    fun row(key: String, header: @Composable () -> Unit, gap: Dp = 11.dp, cards: LazyListScope.() -> Unit) {
        val top = strip.nextTop()
        strip.rows++
        item(key = key) {
            Column(Modifier.padding(top = top).rowFocus(key, x), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                header()
                CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                    LazyRow(Modifier.bleedStart(ROW_BLEED).holdRowEnd().focusRestorer(), horizontalArrangement = Arrangement.spacedBy(gap), contentPadding = PaddingValues(start = ROW_BLEED, end = 48.dp, top = 6.dp, bottom = 6.dp), content = cards)
                }
            }
        }
    }
    /** A row without a card strip (Spotlight): same spacing as [row]. */
    fun block(key: String, content: @Composable () -> Unit) {
        val top = strip.nextTop()
        strip.rows++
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
        // 10.1: one row per followed sport, each with its chips; a card opens its panel with every channel showing it.
        HomeChapter.SPORTS -> s.sportRows.filter { sport == null || it.sport == sport }.forEachIndexed { n, r ->
            val i = if (firstSport) n else n + 1
            val focusGame = { g: GameItem -> keyTick(); onFocus(Ambient("game-" + g.game.id, null, title = false)) }
            if (i == 0) {
                val selected = x.filters[r.sport]?.takeIf { it in r.filters } ?: RowFilter.All
                val ids = RowFilters.apply(r.games.map { it.game }, selected, s.follows).mapTo(HashSet()) { it.id }
                val shown = r.games.filter { it.game.id in ids }
                row("sport-" + r.sport.name, { SportRowHeader(r, selected) { x.filters[r.sport] = it } }, gap = 8.dp) {
                    if (shown.isEmpty()) item(key = "none") { SportRowEmpty() }
                    items(shown, key = { it.game.id }) { g ->
                        GameCard(g, time(g.game.kickoffMs), reminded(g), onClick = { onGame(g) }, onFocused = { focusGame(g) }, modifier = gameFocus(g.game.id).remoteOptions(gameOptions(g)))
                    }
                    item(key = "all") { ViewAllTile(80.dp, SPORT_CARD_H) { onNav(RailDest.Sports) } }
                }
            } else {
                // 3.3: every later sport is a compact strip, its name on the start side, no chips.
                val top = strip.nextTop(strip = true)
                strip.rows++
                val key = "sport-" + r.sport.name
                item(key = key) {
                    Row(Modifier.padding(top = top).rowFocus(key, x), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SportStripLabel(r)
                        CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                            LazyRow(Modifier.bleedStart(ROW_BLEED).holdRowEnd().focusRestorer(), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(start = ROW_BLEED, end = 48.dp, top = 6.dp, bottom = 6.dp)) {
                                items(r.games, key = { it.game.id }) { g ->
                                    StripGameCard(g, time(g.game.kickoffMs), reminded(g), onClick = { onGame(g) }, onFocused = { focusGame(g) }, modifier = gameFocus(g.game.id).remoteOptions(gameOptions(g)))
                                }
                                item(key = "all") { ViewAllTile(60.dp, STRIP_CARD_H) { onNav(RailDest.Sports) } }
                            }
                        }
                    }
                }
            }
            strip.afterSport = true
        }
        HomeChapter.LIVE -> {
            // Most watched channels: only once the profile keeps coming back to a few; one press tunes in.
            if (s.live.isEmpty()) return
            row("live", { RowHeader(stringResource(R.string.home_row_most_watched), stringResource(R.string.home_why_most_watched), stringResource(R.string.home_all_channels_link)) }) {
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
        }
        HomeChapter.MOVIES -> {
            spotlight()
            s.becauseOf?.let { name -> posters("because", 0, R.string.home_why_because, s.because, RailDest.Movies, titleText = { stringResource(R.string.home_row_because, name) }) }
            posters("movies", R.string.home_row_new_sources, R.string.home_why_new_sources, s.newest, RailDest.Movies,
                badge = { Triple(stringResource(R.string.home_badge_new), ShashaColors.Accent, ShashaColors.Bg) })
            posters("rated", R.string.home_row_rated, R.string.home_why_rated, s.rated, RailDest.Movies,
                badge = { m -> m.scoreLabel()?.let { Triple("★ $it", ShashaColors.Glass88, ShashaColors.Warning) } })
        }
        HomeChapter.SERIES -> {
            landscape("series", R.string.home_row_new_series, R.string.home_why_series, s.series, RailDest.Series)
        }
        HomeChapter.POPULAR -> {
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



/** The slide with its game's details merged in: positions, form and the last meetings when the details have them. */
private fun withFacts(slide: HeroSlide, d: app.shasha.core.sports.Game?): HeroSlide {
    if (d == null) return slide
    val g = slide.item.game
    val merged = g.copy(
        homeSpot = d.homeSpot ?: g.homeSpot, awaySpot = d.awaySpot ?: g.awaySpot,
        tableGap = d.tableGap ?: g.tableGap,
        homeForm = d.homeForm ?: g.homeForm, awayForm = d.awayForm ?: g.awayForm,
        headToHead = d.headToHead ?: g.headToHead,
        lineups = d.lineups.ifEmpty { g.lineups },
    )
    return slide.copy(item = slide.item.copy(game = merged))
}
