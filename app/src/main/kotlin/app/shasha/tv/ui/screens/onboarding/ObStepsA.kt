package app.shasha.tv.ui.screens.onboarding

import app.shasha.tv.ui.components.ProfileColors

import android.app.Activity
import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.platform.ClockFormat
import app.shasha.tv.platform.FeatureFlags
import app.shasha.tv.platform.LocaleController
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.core.cast.FieldKind
import app.shasha.core.cast.PhoneAction
import app.shasha.core.cast.PhoneStatus
import app.shasha.tv.ui.components.ChoiceDialog
import app.shasha.tv.ui.components.PhoneQrCode
import app.shasha.tv.ui.components.QrCode
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import java.util.Locale

@Composable
private fun rememberPrimaryFocus(): FocusRequester {
    val f = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { f.requestFocus() } }
    return f
}

private val NativeNames = mapOf(
    "en" to "English", "ar" to "العربية", "fr" to "Français", "es" to "Español",
    "de" to "Deutsch", "tr" to "Türkçe", "pt" to "Português", "it" to "Italiano",
)

/** 01-02 Language. The UI language applies at once (the activity is recreated, Arabic mirrors). */
@Composable
fun LanguageStep(vm: OnboardingViewModel, onBack: () -> Unit, onNext: () -> Unit) {
    val draft by vm.draft.collectStateFlowValue()
    val context = LocalContext.current
    val current = LocaleController.effective(context)
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = rememberPrimaryFocus()

    val countries = remember {
        Locale.getISOCountries().map { it to Locale.Builder().setRegion(it).build().displayCountry }.sortedBy { it.second }
    }
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val clockLabels = listOf(
        stringResource(R.string.ob_clock_auto, stringResource(if (is24) R.string.ob_clock_24 else R.string.ob_clock_12)),
        stringResource(R.string.ob_clock_12), stringResource(R.string.ob_clock_24),
    )

    ObScaffold(
        step = ObStep.LANGUAGE,
        kicker = stringResource(R.string.ob_lang_kicker),
        title = stringResource(R.string.ob_lang_title),
        body = stringResource(R.string.ob_lang_body),
        onBack = onBack,
        primaryLabel = stringResource(R.string.ob_continue),
        onPrimary = onNext,
        primaryFocus = focus,
        phone = ObPhoneSpec(
            fields = listOf(
                phoneChoice("lang", stringResource(R.string.ob_step_language), current, LocaleController.offered.map { it to NativeNames.getValue(it) }),
                phoneChoice(
                    "region", stringResource(R.string.ob_region), draft.region ?: "auto",
                    listOf("auto" to stringResource(R.string.ob_region_auto)) + countries, sub = stringResource(R.string.ob_region_sub),
                ),
                phoneChoice("clock", stringResource(R.string.ob_clock), draft.clock.name, ClockFormat.entries.map { it.name to clockLabels[it.ordinal] }, sub = stringResource(R.string.ob_clock_sub)),
            ),
            onField = { id, v ->
                when (id) {
                    "lang" -> if (v in LocaleController.offered && v != current) { vm.onLanguagePicked(v); LocaleController.set(context as Activity, v) }
                    "region" -> vm.setRegion(v.takeIf { r -> r != "auto" && countries.any { it.first == r } })
                    "clock" -> ClockFormat.entries.firstOrNull { it.name == v }?.let(vm::setClock)
                }
            },
        ),
        leftExtras = {
            ValueRow(
                stringResource(R.string.ob_region), stringResource(R.string.ob_region_sub),
                draft.region?.let { r -> countries.firstOrNull { it.first == r }?.second } ?: stringResource(R.string.ob_region_auto),
                onClick = { dialog = "region" },
            )
            ValueRow(
                stringResource(R.string.ob_clock), stringResource(R.string.ob_clock_sub),
                when (draft.clock) { ClockFormat.AUTO -> stringResource(if (is24) R.string.ob_clock_24 else R.string.ob_clock_12); ClockFormat.H12 -> clockLabels[1]; ClockFormat.H24 -> clockLabels[2] },
                onClick = { dialog = "clock" },
            )
        },
    ) {
        val tiles = LocaleController.offered + "more"
        tiles.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                row.forEach { tag ->
                    val more = tag == "more"
                    val english = if (more) pluralStringResource(R.plurals.ob_lang_more_count, 24, 24) else Locale.forLanguageTag(tag).getDisplayLanguage(Locale.ENGLISH)
                    SelectCard(
                        selected = tag == current,
                        onClick = {
                            if (more) Toast.makeText(context, R.string.ob_lang_more_later, Toast.LENGTH_SHORT).show()
                            else { vm.onLanguagePicked(tag); LocaleController.set(context as Activity, tag) }
                        },
                        modifier = Modifier.weight(1f).height(66.dp),
                        radius = 10.dp,
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 11.dp).fillMaxWidth(), verticalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                if (more) stringResource(R.string.ob_lang_more) else NativeNames.getValue(tag), color = ShashaColors.TextPrimary,
                                style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                            )
                            Spacer(Modifier.weight(1f))
                            Row {
                                Text(english, color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp), modifier = Modifier.weight(1f))
                                when {
                                    tag == "ar" -> Text(stringResource(R.string.ob_lang_rtl), color = ShashaColors.Accent, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.5.sp))
                                    !more && tag !in LocaleController.translated ->
                                        Text(stringResource(R.string.ob_lang_english_for_now), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    when (dialog) {
        "region" -> ChoiceDialog(
            stringResource(R.string.ob_region), listOf(stringResource(R.string.ob_region_auto)) + countries.map { it.second },
            selected = draft.region?.let { r -> countries.indexOfFirst { it.first == r } + 1 } ?: 0,
            onPick = { i -> vm.setRegion(if (i == 0) null else countries[i - 1].first); dialog = null },
            onDismiss = { dialog = null },
        )
        "clock" -> ChoiceDialog(
            stringResource(R.string.ob_clock), clockLabels, selected = draft.clock.ordinal,
            onPick = { i -> vm.setClock(ClockFormat.entries[i]); dialog = null },
            onDismiss = { dialog = null },
        )
    }
}

private data class SourceKindUi(val choice: SourceChoice, val tag: String, val tone: androidx.compose.ui.graphics.Color, val title: Int, val desc: Int, val hint: Int)

private val SourceKinds = listOf(
    SourceKindUi(SourceChoice.XTREAM, "XTREAM", ShashaColors.Accent, R.string.ob_src_xtream, R.string.ob_src_xtream_d, R.string.ob_src_xtream_h),
    SourceKindUi(SourceChoice.M3U, "M3U", ShashaColors.Warning, R.string.ob_src_m3u, R.string.ob_src_m3u_d, R.string.ob_src_m3u_h),
    SourceKindUi(SourceChoice.STREMIO, "STREMIO", ShashaColors.Stremio, R.string.ob_src_stremio, R.string.ob_src_stremio_d, R.string.ob_src_stremio_h),
    SourceKindUi(SourceChoice.FILE, "USB", ShashaColors.Success, R.string.ob_src_file, R.string.ob_src_file_d, R.string.ob_src_file_h),
)

/** 01-03 First source: kind cards, form, Test connection. Add & continue tests before adding. */
@Composable
fun SourcesStep(vm: OnboardingViewModel, onBack: () -> Unit, onNext: () -> Unit) {
    val draft by vm.draft.collectStateFlowValue()
    val form = draft.form
    val context = LocalContext.current
    val focus = rememberPrimaryFocus()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importFile) }
    val kind = SourceKinds.first { it.choice == form.choice }

    ObScaffold(
        step = ObStep.SOURCES,
        kicker = stringResource(R.string.ob_src_kicker),
        title = stringResource(R.string.ob_src_title),
        body = stringResource(R.string.ob_src_body),
        onBack = onBack,
        onSkip = onNext,
        primaryLabel = stringResource(R.string.ob_add_continue),
        onPrimary = { vm.addSource(onNext) },
        primaryEnabled = form.test != TestUi.Running,
        primaryFocus = focus,
        phone = ObPhoneSpec(
            fields = buildList {
                add(
                    phoneChoice("kind", stringResource(R.string.phone_source_kind), form.choice.name, SourceKinds.map { it.choice.name to stringResource(it.title) })
                        .let { f -> f.copy(options = f.options.mapIndexed { n, o -> o.copy(sub = stringResource(SourceKinds[n].desc)) }) },
                )
                when (form.choice) {
                    SourceChoice.XTREAM -> {
                        add(phoneText("server", FieldKind.URL, stringResource(R.string.ob_f_server), form.server, placeholder = "http://server.example:8080"))
                        // Logins and playlist links (which often hold a login) are never sent back to the phone.
                        add(phoneText("username", FieldKind.TEXT, stringResource(R.string.ob_f_username), form.username, echo = false))
                        add(phoneText("password", FieldKind.PASSWORD, stringResource(R.string.ob_f_password), form.password, echo = false))
                    }
                    SourceChoice.M3U -> {
                        add(phoneText("m3u", FieldKind.URL, stringResource(R.string.ob_f_playlist), form.m3uUrl, echo = false, placeholder = "http://provider.example/playlist.m3u"))
                        add(phoneText("epg", FieldKind.URL, stringResource(R.string.ob_f_guide), form.epgUrl, echo = false, placeholder = stringResource(R.string.ob_f_guide_ph)))
                    }
                    SourceChoice.STREMIO -> add(phoneNote("note", stringResource(R.string.ob_src_stremio_note)))
                    SourceChoice.FILE -> {
                        add(phoneNote("note", stringResource(R.string.ob_src_file_note)))
                        add(phoneNote("file", form.fileName ?: stringResource(R.string.phone_file_on_tv)))
                    }
                }
                if (draft.sources.isNotEmpty()) add(phoneNote("added", pluralStringResourceCompat(R.plurals.ob_sources_added, draft.sources.size)))
            },
            actions = if (form.choice == SourceChoice.STREMIO) emptyList()
            else listOf(PhoneAction("test", stringResource(R.string.ob_test), enabled = form.test != TestUi.Running)),
            status = form.test.phoneStatus(stringResource(kind.hint), stringResource(R.string.ob_testing)),
            onField = { id, v ->
                when (id) {
                    "kind" -> SourceChoice.entries.firstOrNull { it.name == v }?.let(vm::chooseSource)
                    "server" -> vm.editForm { it.copy(server = v) }
                    "username" -> vm.editForm { it.copy(username = v) }
                    "password" -> vm.editForm { it.copy(password = v) }
                    "m3u" -> vm.editForm { it.copy(m3uUrl = v) }
                    "epg" -> vm.editForm { it.copy(epgUrl = v) }
                }
            },
            onAction = { id -> if (id == "test" && form.test != TestUi.Running) vm.testSource() },
        ),
        leftExtras = {
            Row(
                Modifier.fillMaxWidth().background(ShashaColors.GlassList, RoundedCornerShape(9.dp)).border(0.5.dp, ShashaColors.GlassBorder, RoundedCornerShape(9.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PhoneQrCode(66.dp)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(stringResource(R.string.ob_src_phone), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp))
                    Text(stringResource(R.string.ob_src_phone_d), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp, lineHeight = 11.25.sp))
                }
            }
        },
    ) {
        SourceKinds.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { k ->
                    SelectCard(form.choice == k.choice, { vm.chooseSource(k.choice) }, Modifier.weight(1f).height(59.dp), radius = 9.dp) {
                        Row(Modifier.padding(11.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Box(Modifier.size(28.dp).background(k.tone, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
                                Text(k.tag, color = ShashaColors.Bg, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.ExtraBold, fontSize = 5.5.sp))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(stringResource(k.title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 10.5.sp))
                                Text(stringResource(k.desc), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp, lineHeight = 10.9.sp))
                            }
                        }
                    }
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().background(ObColors.Panel, RoundedCornerShape(9.dp)).border(0.5.dp, ShashaColors.GlassBorder, RoundedCornerShape(9.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            val note = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp, lineHeight = 12.75.sp)
            when (form.choice) {
                SourceChoice.XTREAM -> {
                    TvTextField(form.server, { v -> vm.editForm { it.copy(server = v) } }, stringResource(R.string.ob_f_server), placeholder = "http://server.example:8080", imeAction = ImeAction.Next)
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        TvTextField(form.username, { v -> vm.editForm { it.copy(username = v) } }, stringResource(R.string.ob_f_username), Modifier.weight(1f), keyboardType = KeyboardType.Text, imeAction = ImeAction.Next)
                        TvTextField(form.password, { v -> vm.editForm { it.copy(password = v) } }, stringResource(R.string.ob_f_password), Modifier.weight(1f), password = true)
                    }
                }
                SourceChoice.M3U -> {
                    TvTextField(form.m3uUrl, { v -> vm.editForm { it.copy(m3uUrl = v) } }, stringResource(R.string.ob_f_playlist), placeholder = "http://provider.example/playlist.m3u", imeAction = ImeAction.Next)
                    TvTextField(form.epgUrl, { v -> vm.editForm { it.copy(epgUrl = v) } }, stringResource(R.string.ob_f_guide), placeholder = stringResource(R.string.ob_f_guide_ph))
                }
                SourceChoice.STREMIO -> Text(stringResource(R.string.ob_src_stremio_note), color = ShashaColors.TextSecondary, style = note)
                SourceChoice.FILE -> {
                    Text(stringResource(R.string.ob_src_file_note), color = ShashaColors.TextSecondary, style = note)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ShashaButton(stringResource(R.string.ob_choose_file), {
                            try { picker.launch(arrayOf("*/*")) } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, R.string.ob_no_file_picker, Toast.LENGTH_LONG).show()
                            }
                        }, padding = PaddingValues(horizontal = 11.dp, vertical = 6.5.dp), fontSize = 8.5f, radius = 6.dp)
                        form.fileName?.let { Text(it, color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.sp)) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (form.choice != SourceChoice.STREMIO) {
                    ShashaButton(
                        stringResource(R.string.ob_test), { vm.testSource() }, enabled = form.test != TestUi.Running,
                        padding = PaddingValues(horizontal = 11.dp, vertical = 6.5.dp), fontSize = 8.5f, radius = 6.dp,
                    )
                }
                val (text, color) = when (val t = form.test) {
                    null -> stringResource(kind.hint) to ShashaColors.TextMuted
                    TestUi.Running -> stringResource(R.string.ob_testing) to ShashaColors.TextMuted
                    is TestUi.Ok -> t.text to ShashaColors.Success
                    is TestUi.Failed -> t.text to ShashaColors.Warning
                }
                Text(text, color = color, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
            }
        }
        if (draft.sources.isNotEmpty()) {
            Text(
                pluralStringResourceCompat(R.plurals.ob_sources_added, draft.sources.size), color = ShashaColors.Success,
                style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp),
            )
        }
    }
}

/** 01-04 Stremio account: email sign-in (link code behind [FeatureFlags.STREMIO_LINK_CODE]). */
@Composable
fun StremioStep(vm: OnboardingViewModel, onBack: () -> Unit, onNext: () -> Unit) {
    val draft by vm.draft.collectStateFlowValue()
    val s = draft.stremio
    val focus = rememberPrimaryFocus()
    val tick = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp)

    ObScaffold(
        step = ObStep.STREMIO,
        kicker = stringResource(R.string.ob_stremio_kicker),
        kickerColor = ShashaColors.Stremio,
        title = stringResource(R.string.ob_stremio_title),
        body = stringResource(R.string.ob_stremio_body),
        onBack = { if (s.showEmail) vm.showStremioEmail(false) else onBack() },
        onSkip = { vm.clearStremio(); onNext() },
        primaryLabel = stringResource(R.string.ob_continue),
        onPrimary = onNext,
        primaryFocus = focus,
        phone = ObPhoneSpec(
            fields = if (s.connectedEmail != null) listOf(
                phoneNote("connected", stringResource(R.string.ob_stremio_connected, s.connectedEmail)),
                phoneNote("addons", pluralStringResourceCompat(R.plurals.ob_addons_found, s.addons.size)),
            ) else listOf(
                phoneText("email", FieldKind.EMAIL, stringResource(R.string.ob_f_email), s.email, echo = false),
                phoneText("password", FieldKind.PASSWORD, stringResource(R.string.ob_f_password), s.password, echo = false),
                phoneNote("privacy", stringResource(R.string.ob_stremio_privacy)),
            ),
            actions = if (s.connectedEmail != null || !FeatureFlags.STREMIO_ACCOUNT) emptyList() else listOf(
                PhoneAction("signin", stringResource(if (s.busy) R.string.ob_stremio_signing_in else R.string.ob_stremio_sign_in), enabled = !s.busy),
            ),
            status = s.error?.let { PhoneStatus(it, PhoneStatus.WARN) } ?: if (s.busy) PhoneStatus(stringResource(R.string.ob_stremio_signing_in), PhoneStatus.BUSY) else null,
            onField = { id, v ->
                // Typing on the phone opens the email form on the TV, so the TV follows along.
                if (s.connectedEmail == null && FeatureFlags.STREMIO_ACCOUNT) {
                    if (!s.showEmail) vm.showStremioEmail(true)
                    when (id) {
                        "email" -> vm.editStremio { it.copy(email = v) }
                        "password" -> vm.editStremio { it.copy(password = v) }
                    }
                }
            },
            onAction = { id -> if (id == "signin" && !s.busy && s.connectedEmail == null) { if (!s.showEmail) vm.showStremioEmail(true); vm.stremioSignIn() } },
        ),
        leftExtras = {
            listOf(R.string.ob_stremio_b1, R.string.ob_stremio_b2, R.string.ob_stremio_b3).forEach {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(14.dp).background(ObColors.StremioTick, CircleShape), contentAlignment = Alignment.Center) {
                        Image(painterResource(R.drawable.ic_check), null, Modifier.size(7.dp), colorFilter = ColorFilter.tint(ShashaColors.Stremio))
                    }
                    Text(stringResource(it), color = ShashaColors.TextPrimary, style = tick)
                }
            }
        },
    ) {
        when {
            s.connectedEmail != null -> StremioConnected(s)
            s.showEmail -> StremioEmailForm(vm, s)
            else -> {
                Row(
                    Modifier.fillMaxWidth().background(ObColors.StremioPanel, RoundedCornerShape(11.dp)).border(0.5.dp, ObColors.StremioBorder, RoundedCornerShape(11.dp)).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp),
                ) {
                    // Stremio's own link code (behind FeatureFlags.STREMIO_LINK_CODE), not Shasha Connect.
                    QrCode(null, 120.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(stringResource(R.string.ob_stremio_scan), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp))
                        Text(stringResource(R.string.ob_stremio_or_code), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp))
                        Text(
                            if (FeatureFlags.STREMIO_LINK_CODE) "" else "––––-––––", color = ShashaColors.TextPrimary,
                            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = .12.em),
                        )
                        Text(
                            stringResource(if (FeatureFlags.STREMIO_LINK_CODE) R.string.ob_stremio_waiting else R.string.ob_stremio_link_later),
                            color = ShashaColors.Stremio,
                            style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.sp),
                            modifier = Modifier.background(ObColors.StremioSoft, RoundedCornerShape(6.dp)).padding(horizontal = 9.dp, vertical = 6.dp),
                        )
                    }
                }
                if (FeatureFlags.STREMIO_ACCOUNT) {
                    ShashaButton(
                        stringResource(R.string.ob_stremio_email_link), { vm.showStremioEmail(true) }, kind = ButtonKind.Ghost,
                        padding = PaddingValues(horizontal = 0.dp, vertical = 2.dp), fontSize = 8f, radius = 4.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun StremioEmailForm(vm: OnboardingViewModel, s: StremioUi) {
    Column(
        Modifier.fillMaxWidth().background(ObColors.StremioPanel, RoundedCornerShape(11.dp)).border(0.5.dp, ObColors.StremioBorder, RoundedCornerShape(11.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.ob_stremio_email_title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp))
        TvTextField(s.email, { v -> vm.editStremio { it.copy(email = v) } }, stringResource(R.string.ob_f_email), keyboardType = KeyboardType.Email, imeAction = ImeAction.Next)
        TvTextField(s.password, { v -> vm.editStremio { it.copy(password = v) } }, stringResource(R.string.ob_f_password), password = true)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShashaButton(
                stringResource(if (s.busy) R.string.ob_stremio_signing_in else R.string.ob_stremio_sign_in), vm::stremioSignIn, enabled = !s.busy,
                padding = PaddingValues(horizontal = 12.dp, vertical = 6.5.dp), fontSize = 8.5f, radius = 6.dp,
            )
            s.error?.let { Text(it, color = ShashaColors.Warning, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp)) }
        }
        Text(stringResource(R.string.ob_stremio_privacy), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.sp))
    }
}

@Composable
private fun StremioConnected(s: StremioUi) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().background(ObColors.Ok, RoundedCornerShape(8.dp)).padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(Modifier.size(18.dp).background(ShashaColors.Success, CircleShape), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_check), null, Modifier.size(10.dp), colorFilter = ColorFilter.tint(ShashaColors.Bg))
            }
            Text(
                stringResource(R.string.ob_stremio_connected, s.connectedEmail.orEmpty()) + " · " + pluralStringResourceCompat(R.plurals.ob_addons_found, s.addons.size),
                color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.5.sp),
            )
        }
        s.addons.take(6).forEachIndexed { i, a ->
            Row(
                Modifier.fillMaxWidth().background(ShashaColors.Row, RoundedCornerShape(7.dp)).padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(20.dp).background(ProfileColors[i % ProfileColors.size].first, RoundedCornerShape(5.dp)))
                Text(a.name ?: stringResource(R.string.ob_stremio_addon), color = ShashaColors.TextPrimary, modifier = Modifier.weight(1f), style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
                Text(stringResource(R.string.ob_stremio_will_install), color = ShashaColors.Success, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 7.sp))
            }
        }
        if (s.addons.size > 6) {
            Text(pluralStringResource(R.plurals.ob_stremio_more, s.addons.size - 6, s.addons.size - 6), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
        }
    }
}
