package app.shasha.tv.ui.screens.vod

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.model.VodType
import app.shasha.tv.R
import app.shasha.tv.data.ContinueItem
import app.shasha.tv.data.LibraryItem
import app.shasha.tv.data.LiveChannel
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
import app.shasha.tv.ui.components.VodArt
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.screens.live.ChannelLogo
import app.shasha.tv.ui.screens.profiles.ClockText
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.Tokens

/** What the hero shows: a title in progress, or a recently added one when nothing is. */
private data class HeroItem(val ref: TitleRef, val title: String, val backdrop: String?, val poster: String?, val cont: ContinueItem?)

private fun ContinueItem.hero() = HeroItem(ref, progress.title, progress.backdrop, progress.poster, this)
private fun LibraryItem.hero() = HeroItem(ref, title, backdrop, poster, null)

/** 03-01 Home: the hero follows the focused card; Continue watching, then Live now. */
@OptIn(ExperimentalComposeUiApi::class)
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

    val heroes = state.cont.map { it.hero() }.ifEmpty { state.newest.map { it.hero() } }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val hero = heroes.firstOrNull { it.ref.key == selectedKey } ?: heroes.firstOrNull()
    LaunchedEffect(hero?.ref?.key) { hero?.let { vm.focus(it.ref) } }
    var lowerRow by remember { mutableStateOf(false) }
    val shift by animateDpAsState(if (lowerRow) (-92).dp else 0.dp, tween(Tokens.Motion.PanelMs), label = "home-shift")
    val heroButton = remember { FocusRequester() }

    fun play(h: HeroItem) {
        val p = h.cont?.progress
        onPlay(h.ref, p?.season ?: -1, p?.episode ?: -1)
    }

    val addLabel = stringResource(R.string.vod_add_to_list)
    val removeLabel = stringResource(R.string.vod_remove_from_list)
    val detailsLabel = stringResource(R.string.vod_details)
    val searchLabel = stringResource(R.string.hint_search)
    fun itemOptions(h: HeroItem) = listOf(
        RemoteOption(if (h.ref.key in listKeys) removeLabel else addLabel, colorKey = ColorKey.Blue) { vm.toggleList(h.ref, h.poster) },
        RemoteOption(detailsLabel) { onDetails(h.ref) },
    )
    RemoteActions(
        options = listOfNotNull(
            hero?.let { h -> RemoteOption(if (h.ref.key in listKeys) removeLabel else addLabel, colorKey = ColorKey.Blue) { vm.toggleList(h.ref, h.poster) } },
            RemoteOption(searchLabel, colorKey = ColorKey.Yellow, onSelect = onSearch),
        ),
        onAction = { a -> if (a == RemoteAction.Search) { onSearch(); true } else false },
    )

    MenuShell(
        active = RailDest.Home,
        backdrop = PlaceholderArt.backdropFor("home"),
        hints = listOf(
            Hint(HintKey.Ok, stringResource(if (hero?.cont != null) R.string.home_hint_resume else R.string.hint_open)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Colour(ColorKey.Blue), addLabel),
            Hint(HintKey.Mic, searchLabel),
            Hint(HintKey.Pill(if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Ltr) "◀" else "▶"), stringResource(R.string.hint_menu)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
        background = {
            Crossfade(hero?.ref?.key, animationSpec = tween(Tokens.Motion.BackdropFadeMs), label = "home-backdrop") { key ->
                val h = heroes.firstOrNull { it.ref.key == key }
                VodArt(h?.backdrop ?: h?.let { details[it.ref.key]?.backdrop }, key ?: "home", poster = false, 960.dp, 540.dp, Modifier.fillMaxSize(), fallback = h?.poster)
            }
            HeroScrims()
        },
        solidHints = false,
    ) {
        // Search pill and clock, top right.
        Row(
            Modifier.align(Alignment.TopEnd).padding(top = 22.dp, end = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchPill(onSearch)
            ClockText(settings?.clock ?: ClockFormat.AUTO)
        }
        Box(Modifier.fillMaxSize().offset { androidx.compose.ui.unit.IntOffset(0, shift.roundToPx()) }) {
            when {
                state.loading -> Unit
                !state.hasSources && heroes.isEmpty() -> PageMessage(
                    stringResource(R.string.home_no_sources), stringResource(R.string.home_no_sources_body),
                    stringResource(R.string.home_open_sources), { onNavigate(RailDest.Sources) },
                )
                hero == null && state.newestLoading -> Text(
                    stringResource(R.string.browse_loading), color = ShashaColors.TextMuted,
                    style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp), modifier = Modifier.padding(top = 75.dp),
                )
                hero == null -> EmptyHero { onNavigate(RailDest.Movies) }
                else -> Hero(hero, details[hero.ref.key], hero.ref.key in listKeys, heroButton, ::play, onDetails) { vm.toggleList(hero.ref, hero.poster) }
            }
            Column(
                Modifier.padding(top = 306.dp).fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (state.cont.isNotEmpty()) {
                    RowTitle(stringResource(R.string.home_continue))
                    LazyRow(
                        Modifier.focusRestorer().onFocusChanged { if (it.hasFocus) lowerRow = false },
                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                        contentPadding = PaddingValues(end = 48.dp),
                    ) {
                        items(state.cont, key = { it.progress.itemKey }) { c ->
                            val h = c.hero()
                            LandscapeCard(
                                title = c.progress.title,
                                meta = continueMeta(c),
                                image = c.progress.backdrop,
                                key = c.ref.key,
                                width = 190.dp, height = 107.dp, radius = 8.dp, titleSize = 9.5.sp,
                                badge = continueBadge(c),
                                progress = c.share,
                                onClick = { play(h) },
                                onFocused = { selectedKey = c.ref.key },
                                modifier = Modifier.remoteOptions(itemOptions(h)),
                            )
                        }
                    }
                } else if (state.newest.isNotEmpty()) {
                    RowTitle(stringResource(R.string.home_recently_added))
                    LazyRow(
                        Modifier.focusRestorer().onFocusChanged { if (it.hasFocus) lowerRow = false },
                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                        contentPadding = PaddingValues(end = 48.dp),
                    ) {
                        items(state.newest, key = { it.ref.key }) { m ->
                            LandscapeCard(
                                title = m.title, meta = listOfNotNull(m.genres.firstOrNull(), m.year?.toString()).joinToString(" · ").ifEmpty { null },
                                image = m.backdrop ?: m.poster, key = m.ref.key, width = 190.dp, height = 107.dp, radius = 8.dp, titleSize = 9.5.sp,
                                onClick = { onDetails(m.ref) }, onFocused = { selectedKey = m.ref.key },
                                modifier = Modifier.remoteOptions(itemOptions(m.hero())),
                            )
                        }
                    }
                }
                if (state.live.isNotEmpty()) {
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RowTitle(stringResource(R.string.home_live_now))
                        Text(
                            stringResource(R.string.home_live_badge), color = ShashaColors.OnLive,
                            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp),
                            modifier = Modifier.background(ShashaColors.Live, RoundedCornerShape(2.5.dp)).padding(horizontal = 4.dp, vertical = 1.5.dp),
                        )
                    }
                    LazyRow(
                        Modifier.focusRestorer().onFocusChanged { lowerRow = it.hasFocus },
                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                        contentPadding = PaddingValues(end = 48.dp, bottom = 8.dp),
                    ) {
                        items(state.live, key = { it.key }) { ch -> LiveCard(ch) { onChannel(ch.key) } }
                    }
                }
            }
        }
    }
    // First focus: the hero's main button, as drawn in 03-01.
    LaunchedEffect(hero != null) {
        if (hero != null) { kotlinx.coroutines.delay(48); runCatching { heroButton.requestFocus() } }
    }
}

@Composable
private fun RowTitle(text: String) {
    Text(text, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp))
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

/** Live now card (150×84.5): the channel's colour art, its logo or monogram top left. */
@Composable
private fun LiveCard(ch: LiveChannel, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.size(150.dp, 84.5.dp).focusRing(interaction, 7.dp, scale = 1.04f).clip(RoundedCornerShape(7.dp))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = ch.name },
    ) {
        VodArt(null, ch.key, poster = false, 150.dp, 84.5.dp, Modifier.fillMaxSize())
        ChannelLogo(ch, 22.dp, 5.dp, 6.sp, Modifier.padding(start = 7.dp, top = 7.dp))
    }
}
