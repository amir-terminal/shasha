package app.shasha.tv.ui.screens.onboarding

import app.shasha.core.cast.FieldKind
import app.shasha.core.cast.PhoneAction
import app.shasha.tv.ui.components.ProfileColors

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.focusGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.ui.components.DialogFrame
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaType

@Composable
private fun primaryFocus(): FocusRequester {
    val f = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { f.requestFocus() } }
    return f
}

/**
 * 01-05 Profiles. Hold OK on a profile: Rename, Kids profile, Remove. The PIN itself is created with the
 * PIN pad in milestone 4; until then the switch records the choice.
 */
@Composable
fun ProfilesStep(vm: OnboardingViewModel, onBack: () -> Unit, onNext: () -> Unit) {
    val draft by vm.draft.collectStateFlowValue()
    val focus = primaryFocus()
    var renaming by rememberSaveable { mutableStateOf<Int?>(null) }
    val sel = draft.profiles.getOrNull(draft.selectedProfile) ?: draft.profiles.first()
    val renameLabel = stringResource(R.string.ob_profile_rename)
    val kidsOn = stringResource(R.string.ob_profile_kids_on)
    val kidsOff = stringResource(R.string.ob_profile_kids_off)
    val removeLabel = stringResource(R.string.ob_profile_remove)

    ObScaffold(
        step = ObStep.PROFILES,
        kicker = stringResource(R.string.ob_prof_kicker),
        title = stringResource(R.string.ob_prof_title),
        body = stringResource(R.string.ob_prof_body),
        onBack = onBack,
        onSkip = onNext,
        primaryLabel = stringResource(R.string.ob_continue),
        onPrimary = onNext,
        primaryFocus = focus,
        phone = ObPhoneSpec(
            fields = draft.profiles.flatMapIndexed { i, p ->
                // One card per profile. Labels stay put while the name is typed, so the phone keeps its keyboard.
                val group = stringResource(R.string.ob_profile_new, i + 1).let { if (p.owner) "$it · ${stringResource(R.string.ob_profile_owner)}" else it }
                buildList {
                    add(phoneText("name:$i", FieldKind.TEXT, stringResource(R.string.ob_f_name), p.name))
                    if (!p.owner) add(phoneToggle("kids:$i", stringResource(R.string.phone_kids_profile), p.kids, sub = stringResource(R.string.ob_profile_kids_sub)))
                    add(phoneChoice("start:$i", stringResource(R.string.phone_opens_on), p.start.name, SetupStartScreens.map { it.name to stringResource(it.label()) }))
                    add(phoneToggle("pin:$i", stringResource(R.string.ob_profile_pin), p.pin))
                }.map { it.copy(group = group) }
            },
            actions = if (draft.profiles.size < MAX_PROFILES) listOf(PhoneAction("add", stringResource(R.string.phone_add_profile))) else emptyList(),
            onField = { id, v ->
                val i = id.substringAfter(':').toIntOrNull()
                if (i != null && i in draft.profiles.indices) when (id.substringBefore(':')) {
                    "name" -> vm.editProfile(i) { it.copy(name = v.take(20)) }
                    "kids" -> if (!draft.profiles[i].owner) vm.editProfile(i) { it.copy(kids = v == "true") }
                    "start" -> SetupStartScreens.firstOrNull { it.name == v }?.let { st -> vm.editProfile(i) { it.copy(start = st) } }
                    "pin" -> vm.editProfile(i) { it.copy(pin = v == "true") }
                }
            },
            onAction = { id -> if (id == "add") vm.addProfile() },
        ),
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(11.dp), contentPadding = PaddingValues(4.dp)) {
            itemsIndexed(draft.profiles, key = { _, p -> p.key }) { i, p ->
                val (tone, ink) = ProfileColors[p.colorIndex % ProfileColors.size]
                val options = buildList {
                    add(RemoteOption(renameLabel) { renaming = i })
                    if (!p.owner) add(RemoteOption(if (p.kids) kidsOff else kidsOn) { vm.editProfile(i) { it.copy(kids = !it.kids) } })
                    if (!p.owner) add(RemoteOption(removeLabel) { vm.removeProfile(i) })
                }
                ProfileCard(
                    initial = p.name.firstOrNull()?.uppercase() ?: "?", tone = tone, ink = ink, kids = p.kids,
                    name = p.name,
                    sub = stringResource(if (p.owner) R.string.ob_profile_owner else if (p.kids) R.string.ob_profile_kids_sub else R.string.ob_profile_member) +
                        " · " + stringResource(R.string.ob_profile_opens_on, stringResource(p.start.label())),
                    selected = i == draft.selectedProfile,
                    onClick = { vm.selectProfile(i) },
                    modifier = Modifier.remoteOptions(options),
                )
            }
            if (draft.profiles.size < MAX_PROFILES) {
                item {
                    ProfileCard(
                        initial = "+", tone = ObColors.Soft, ink = ShashaColors.TextMuted, kids = false,
                        name = stringResource(R.string.ob_profile_add), sub = pluralStringResource(R.plurals.ob_profile_max, MAX_PROFILES, MAX_PROFILES),
                        selected = false, onClick = vm::addProfile, idle = ObColors.Faint,
                    )
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().background(ObColors.Panel, RoundedCornerShape(9.dp)).border(0.5.dp, ShashaColors.GlassBorder, RoundedCornerShape(9.dp)).padding(horizontal = 12.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            ObSectionLabel(stringResource(R.string.ob_profile_opens_on_label, sel.name))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                SetupStartScreens.forEach { s ->
                    ObChip(stringResource(s.label()), sel.start == s, { vm.editProfile(draft.selectedProfile) { it.copy(start = s) } })
                }
            }
            ToggleRow(
                stringResource(R.string.ob_profile_pin), sel.pin, { on -> vm.editProfile(draft.selectedProfile) { it.copy(pin = on) } },
                background = Color.Transparent, padding = PaddingValues(0.dp), titleSize = 8.5f,
            )
        }
    }

    renaming?.let { i ->
        val p = draft.profiles.getOrNull(i) ?: return@let
        RenameDialog(p.name, onSave = { name -> vm.editProfile(i) { it.copy(name = name) }; renaming = null }, onDismiss = { renaming = null })
    }
}

@Composable
private fun ProfileCard(
    initial: String,
    tone: Color,
    ink: Color,
    kids: Boolean,
    name: String,
    sub: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    idle: Color = ShashaColors.Row,
) {
    SelectCard(selected, onClick, modifier.width(85.dp), radius = 11.dp, idleBg = idle, description = "$name, $sub") {
        Column(Modifier.padding(horizontal = 5.dp, vertical = 11.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.size(54.dp)) {
                Box(Modifier.fillMaxSize().background(tone, CircleShape), contentAlignment = Alignment.Center) {
                    Text(initial, color = ink, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp))
                }
                if (kids) {
                    Text(
                        stringResource(R.string.ob_kids_badge), color = ShashaColors.Bg,
                        style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.ExtraBold, fontSize = 6.sp),
                        modifier = Modifier.align(Alignment.BottomEnd).offset(3.dp, 2.dp).background(ShashaColors.Success, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
            Text(name, color = ShashaColors.TextPrimary, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp))
            Text(sub, color = ShashaColors.TextMuted, textAlign = TextAlign.Center, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
        }
    }
}

@Composable
private fun RenameDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    val first = remember { FocusRequester() }
    DialogFrame(onDismiss, width = 280.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.ob_profile_rename), color = ShashaColors.TextPrimary, style = ShashaType.ScreenTitle)
            TvTextField(name, { name = it.take(20) }, stringResource(R.string.ob_f_name), keyboardType = KeyboardType.Text)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShashaButton(stringResource(R.string.ob_save), { if (name.isNotBlank()) onSave(name.trim()) }, Modifier.focusRequester(first), kind = ButtonKind.Primary)
                ShashaButton(stringResource(R.string.ob_cancel), onDismiss)
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

/**
 * 1.6 What gets you excited? (ObFollow, replaces 01-06): leagues, teams and tournaments with a mode each,
 * and a preview of the Home they make. Teams come from the sports proxy; fighters wait for an MMA source.
 */
@Composable
fun SportsStep(vm: OnboardingViewModel, onBack: () -> Unit, onNext: () -> Unit) {
    val follows = vm.follows
    val state by follows.state.collectStateFlowValue()
    val teams by follows.teams.state.collectStateFlowValue()
    val firstTile = remember { FocusRequester() }
    LaunchedEffect(Unit) { vm.startFollows() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(64)
        runCatching { firstTile.requestFocus() }
    }
    val total = state.competitions.size + teams.picked.size
    ObPhone(
        ObStep.SPORTS, stringResource(R.string.follow_kicker), stringResource(R.string.follow_title), stringResource(R.string.follow_body),
        pluralStringResource(R.plurals.follow_continue, total, total), onBack, onNext, onSkip = onNext, skipLabel = stringResource(R.string.follow_skip),
        spec = ObPhoneSpec(fields = listOf(phoneNote("tv", stringResource(R.string.phone_sports_on_tv)))),
    )

    Box(Modifier.fillMaxSize().background(ShashaColors.Bg)) {
        Image(painterResource(ObStep.SPORTS.backdrop), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().alpha(.55f))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to ShashaColors.FollowScrimTop, .4f to ShashaColors.FollowScrimMid, 1f to ShashaColors.Bg)))

        ObHeader(ObStep.SPORTS, Modifier.padding(start = 60.dp, end = 60.dp, top = 26.dp), note = stringResource(R.string.follow_note, ObStep.SPORTS.number))
        ObSteps(ObStep.SPORTS, Modifier.padding(start = 60.dp, top = 56.dp).width(800.dp))

        Column(Modifier.padding(start = 60.dp, top = 98.dp).width(580.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(stringResource(R.string.follow_kicker).uppercase(), color = ShashaColors.FollowKicker, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp, letterSpacing = .16.em))
            Text(stringResource(R.string.follow_title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 30.sp))
            Text(stringResource(R.string.follow_body), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 10.sp, lineHeight = 15.sp))
        }
        app.shasha.tv.ui.screens.teams.FollowList(
            follows, firstTile,
            Modifier.padding(start = 60.dp, top = 183.dp, bottom = 71.dp).width(580.dp).focusGroup(),
        )
        app.shasha.tv.ui.screens.teams.FollowSummary(
            follows,
            Modifier.align(Alignment.TopEnd).padding(end = 60.dp, top = 98.dp, bottom = 71.dp).width(240.dp).fillMaxHeight(),
        )
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 60.dp, end = 60.dp, bottom = 28.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            ShashaButton(stringResource(R.string.follow_skip), onNext, padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), fontSize = 9f, radius = 7.dp)
            Spacer(Modifier.weight(1f))
            ShashaButton(stringResource(R.string.hint_back), onBack, padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), fontSize = 9f, radius = 7.dp)
            ShashaButton(
                pluralStringResource(R.plurals.follow_continue, total, total), onNext, kind = ButtonKind.Primary,
                padding = PaddingValues(horizontal = 17.dp, vertical = 9.dp), fontSize = 10.5f, radius = 8.dp,
                trailing = { tint -> Image(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(9.dp), colorFilter = ColorFilter.tint(tint)) },
            )
        }
    }
    BackHandler(onBack = onBack)
}

/** 01-07 Interests & cleanup. Nothing is deleted; hidden groups stay one click away. */
@Composable
fun InterestsStep(vm: OnboardingViewModel, onBack: () -> Unit, onNext: () -> Unit) {
    val draft by vm.draft.collectStateFlowValue()
    val focus = primaryFocus()

    ObScaffold(
        step = ObStep.INTERESTS,
        kicker = stringResource(R.string.ob_taste_kicker),
        title = stringResource(R.string.ob_taste_title),
        body = stringResource(R.string.ob_taste_body),
        onBack = onBack,
        onSkip = onNext,
        primaryLabel = stringResource(R.string.ob_continue),
        onPrimary = onNext,
        primaryFocus = focus,
        phone = ObPhoneSpec(
            fields = listOf(
                phoneMulti("genres", stringResource(R.string.ob_taste_genres), draft.genres, SetupGenres.map { it.key to stringResource(it.label) }),
                phoneMulti(
                    "languages", stringResource(R.string.ob_taste_languages), draft.languages,
                    SetupChannelLanguages.map { it to java.util.Locale.forLanguageTag(it).getDisplayLanguage(LocalLocale.current.platformLocale).replaceFirstChar { c -> c.titlecase() } },
                ),
                phoneToggle("adult", stringResource(R.string.ob_taste_adult), draft.hideAdult, stringResource(R.string.ob_taste_adult_d)),
                phoneToggle("loops", stringResource(R.string.ob_taste_loops), draft.hideLoops, stringResource(R.string.ob_taste_loops_d)),
                phoneToggle("other", stringResource(R.string.ob_taste_other), draft.hideOther, stringResource(R.string.ob_taste_other_d)),
            ),
            onField = { id, v ->
                val on = v == "true"
                when (id) {
                    "genres" -> if (SetupGenres.any { it.key == v }) vm.update { d -> d.copy(genres = if (v in d.genres) d.genres - v else d.genres + v) }
                    "languages" -> if (v in SetupChannelLanguages) vm.update { d -> d.copy(languages = if (v in d.languages) d.languages - v else d.languages + v) }
                    "adult" -> vm.update { it.copy(hideAdult = on) }
                    "loops" -> vm.update { it.copy(hideLoops = on) }
                    "other" -> vm.update { it.copy(hideOther = on) }
                }
            },
        ),
    ) {
        ObSectionLabel(stringResource(R.string.ob_taste_genres))
        SetupGenres.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { g ->
                    val on = g.key in draft.genres
                    SelectCard(
                        on, { vm.update { d -> d.copy(genres = if (on) d.genres - g.key else d.genres + g.key) } },
                        Modifier.weight(1f).height(48.dp), radius = 8.dp, role = androidx.compose.ui.semantics.Role.Checkbox,
                    ) {
                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))) {
                            Image(painterResource(g.art), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().alpha(if (on) 1f else .55f))
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x1A05070A), 1f to Color(0xD905070A))))
                            Text(
                                stringResource(g.label), color = ShashaColors.TextPrimary,
                                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp),
                                modifier = Modifier.align(Alignment.BottomStart).padding(start = 7.dp, bottom = 6.dp),
                            )
                            Box(
                                Modifier.align(Alignment.TopEnd).padding(5.dp).size(14.dp).background(if (on) ShashaColors.Accent else Color(0x40FFFFFF), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (on) Image(painterResource(R.drawable.ic_check), null, Modifier.size(8.dp), colorFilter = ColorFilter.tint(ShashaColors.Bg))
                            }
                        }
                    }
                }
            }
        }
        ObSectionLabel(stringResource(R.string.ob_taste_languages), Modifier.padding(top = 2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            SetupChannelLanguages.forEach { lang ->
                val on = lang in draft.languages
                ObChip(
                    java.util.Locale.forLanguageTag(lang).getDisplayLanguage(LocalLocale.current.platformLocale).replaceFirstChar { it.titlecase() }, on,
                    { vm.update { d -> d.copy(languages = if (on) d.languages - lang else d.languages + lang) } }, mark = ChipMark.Check,
                )
            }
        }
        Column(
            Modifier.fillMaxWidth().background(ObColors.Panel, RoundedCornerShape(8.dp)).border(0.5.dp, ShashaColors.GlassBorder, RoundedCornerShape(8.dp)).padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val rows = listOf(
                Triple(R.string.ob_taste_adult, R.string.ob_taste_adult_d, draft.hideAdult),
                Triple(R.string.ob_taste_loops, R.string.ob_taste_loops_d, draft.hideLoops),
                Triple(R.string.ob_taste_other, R.string.ob_taste_other_d, draft.hideOther),
            )
            rows.forEachIndexed { i, (t, d, checked) ->
                ToggleRow(
                    stringResource(t), checked, { on ->
                        vm.update { when (i) { 0 -> it.copy(hideAdult = on); 1 -> it.copy(hideLoops = on); else -> it.copy(hideOther = on) } }
                    },
                    subtitle = stringResource(d), background = Color.Transparent, padding = PaddingValues(vertical = 1.dp), titleSize = 8.5f,
                )
            }
        }
    }
}

private data class PrefUi(val title: Int, val sub: Int, val icon: Int, val tint: Color)

private val Prefs = listOf(
    PrefUi(R.string.ob_pref_autoplay, R.string.ob_pref_autoplay_d, R.drawable.ic_pref_autoplay, ShashaColors.Accent),
    PrefUi(R.string.ob_pref_instant, R.string.ob_pref_instant_d, R.drawable.ic_pref_instant, ShashaColors.Accent),
    PrefUi(R.string.ob_pref_framerate, R.string.ob_pref_framerate_d, R.drawable.ic_pref_framerate, ShashaColors.Warning),
    PrefUi(R.string.ob_pref_cast, R.string.ob_pref_cast_d, R.drawable.ic_pref_cast, ShashaColors.Cast),
    PrefUi(R.string.ob_pref_ask, R.string.ob_pref_ask_d, R.drawable.ic_pref_ask, ShashaColors.Cast),
    PrefUi(R.string.ob_pref_ambient, R.string.ob_pref_ambient_d, R.drawable.ic_pref_ambient, ShashaColors.Stremio),
    PrefUi(R.string.ob_pref_dead, R.string.ob_pref_dead_d, R.drawable.ic_pref_deadcheck, ShashaColors.Success),
    PrefUi(R.string.ob_pref_crash, R.string.ob_pref_crash_d, R.drawable.ic_pref_crash, ShashaColors.TextMuted),
)

/** 01-08 Preferences. Finish setup applies the whole draft. */
@Composable
fun PrefsStep(vm: OnboardingViewModel, onBack: () -> Unit, onFinished: () -> Unit) {
    val draft by vm.draft.collectStateFlowValue()
    val focus = primaryFocus()
    var finishing by remember { mutableStateOf(false) }

    ObScaffold(
        step = ObStep.PREFERENCES,
        kicker = stringResource(R.string.ob_prefs_kicker),
        title = stringResource(R.string.ob_prefs_title),
        body = stringResource(R.string.ob_prefs_body),
        onBack = onBack,
        primaryLabel = stringResource(R.string.ob_finish),
        onPrimary = { if (!finishing) { finishing = true; vm.finish(onFinished) } },
        primaryEnabled = !finishing,
        primaryFocus = focus,
        phone = ObPhoneSpec(
            fields = Prefs.mapIndexed { i, p -> phoneToggle("pref:$i", stringResource(p.title), draft.prefs[i], stringResource(p.sub)) },
            onField = { id, v ->
                val i = id.removePrefix("pref:").toIntOrNull()
                if (i != null && i in Prefs.indices) vm.update { d -> d.copy(prefs = d.prefs.toMutableList().also { it[i] = v == "true" }) }
            },
        ),
    ) {
        Prefs.chunked(2).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEachIndexed { c, p ->
                    val i = r * 2 + c
                    ToggleRow(
                        stringResource(p.title), draft.prefs[i], { on -> vm.update { d -> d.copy(prefs = d.prefs.toMutableList().also { it[i] = on }) } },
                        Modifier.weight(1f), subtitle = stringResource(p.sub), padding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                        leading = { IconTile(p.icon, p.tint) },
                    )
                }
            }
        }
    }
}
