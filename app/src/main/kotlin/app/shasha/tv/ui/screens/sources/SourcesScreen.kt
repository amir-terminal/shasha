package app.shasha.tv.ui.screens.sources

import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.core.model.SourceKind
import app.shasha.tv.R
import app.shasha.tv.data.db.SourceEntity
import app.shasha.tv.platform.ColorKey
import app.shasha.tv.platform.RemoteAction
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.DialogFrame
import app.shasha.tv.ui.components.Hint
import app.shasha.tv.ui.components.HintKey
import app.shasha.tv.ui.components.LocalRemoteActions
import app.shasha.tv.ui.components.MenuShell
import app.shasha.tv.ui.components.RailDest
import app.shasha.tv.ui.components.RemoteActions
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.focusRing
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.components.PhoneQrCode
import app.shasha.tv.ui.components.phonePairingCode
import app.shasha.tv.ui.screens.onboarding.TestUi
import app.shasha.tv.ui.screens.onboarding.TvTextField
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaType
import app.shasha.tv.ui.theme.Tokens
import java.text.NumberFormat

/**
 * 07-01 Sources. Left: every source with its status; Blue refreshes and Yellow removes the focused one
 * (both also in Hold OK). Right: "Add a source" with four type tabs (◀ ▶ or L1/R1), the form and Test.
 */
@Composable
fun SourcesScreen(vm: SourcesViewModel, onNavigate: (RailDest) -> Unit, onProfiles: () -> Unit, onNotReady: () -> Unit, onStremioAccount: () -> Unit = {}) {
    val sources by vm.sources.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val form by vm.form.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    val firstRow = remember { FocusRequester() }
    val firstTab = remember { FocusRequester() }
    val rowFocus = remember { mutableMapOf<String, FocusRequester>() }
    // After the remove dialog closes, focus goes back to that row (or, once removed, to the list or tabs).
    var returnTo by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(removing, sources) {
        val id = returnTo ?: return@LaunchedEffect
        if (removing != null) return@LaunchedEffect
        val list = sources ?: return@LaunchedEffect
        val target = rowFocus[id]?.takeIf { list.any { it.id == id } } ?: list.firstOrNull()?.let { rowFocus[it.id] } ?: firstTab
        if (runCatching { target.requestFocus() }.isSuccess) returnTo = null
    }

    LaunchedEffect(message) {
        message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show(); vm.messageShown() }
    }
    // Initial focus: the first source, or the selected tab when there is none yet.
    var focused by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(sources == null) {
        val list = sources ?: return@LaunchedEffect
        if (!focused) { focused = true; runCatching { if (list.isEmpty()) firstTab.requestFocus() else firstRow.requestFocus() } }
    }
    RemoteActions(onAction = { if (it is RemoteAction.Tab) { vm.moveTab(it.delta); true } else false })

    MenuShell(
        active = RailDest.Sources,
        backdrop = R.drawable.backdrop_alps,
        dim = .85f,
        hints = listOf(
            Hint(HintKey.Ok, stringResource(R.string.src_hint_edit)),
            Hint(HintKey.Back, stringResource(R.string.hint_back)),
            Hint(HintKey.Colour(ColorKey.Blue), stringResource(R.string.src_refresh)),
            Hint(HintKey.Colour(ColorKey.Yellow), stringResource(R.string.src_remove)),
            Hint(HintKey.Pill("◀ ▶"), stringResource(R.string.src_hint_type)),
        ),
        onNavigate = onNavigate,
        onProfiles = onProfiles,
    ) {
        // 07-01 starts its list 56 px after the rail, closer than the shell's usual content inset,
        // and its add panel runs to the screen edge: widen this row back to the rail.
        Row(
            Modifier.fillMaxSize().layout { m, c ->
                val ext = (Tokens.Space.ContentLeft - Tokens.Space.RailCollapsed).roundToPx()
                val p = m.measure(c.copy(minWidth = c.maxWidth + ext, maxWidth = c.maxWidth + ext))
                layout(c.maxWidth, p.height) { p.placeRelative(-ext, 0) }
            },
        ) {
            Column(
                Modifier.width(320.dp).fillMaxHeight().padding(start = 28.dp, end = 20.dp, top = 27.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.nav_sources), color = ShashaColors.TextRail, modifier = Modifier.weight(1f), style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp))
                    ShashaButton(
                        stringResource(R.string.src_health), onNotReady, kind = ButtonKind.Warning,
                        padding = PaddingValues(horizontal = 8.dp, vertical = 5.dp), fontSize = 8f, radius = 5.dp,
                    )
                }
                Text(stringResource(R.string.src_subtitle), color = ShashaColors.TextMuted, modifier = Modifier.padding(bottom = 5.dp), style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp))
                val list = sources
                when {
                    list == null -> Unit // loading: Room answers within a frame or two
                    list.isEmpty() -> EmptyRow()
                    else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        items(list, key = { it.id }) { s ->
                            val requester = remember(s.id) { rowFocus.getOrPut(s.id) { if (s.id == list.first().id) firstRow else FocusRequester() } }
                            SourceRow(
                                s, running,
                                onRefresh = { vm.refresh(s.id) },
                                onRemove = { removing = s.id; returnTo = s.id },
                                modifier = Modifier.focusRequester(requester),
                            )
                        }
                    }
                }
            }
            AddPanel(vm, form, firstTab, Modifier.weight(1f).fillMaxHeight(), onStremioAccount)
        }
    }

    removing?.let { id ->
        val name = sources?.firstOrNull { it.id == id }?.name.orEmpty()
        RemoveDialog(name, onConfirm = { vm.remove(id); removing = null }, onDismiss = { removing = null })
    }
}

@Composable
private fun EmptyRow() {
    Column(
        Modifier.fillMaxWidth().background(ShashaColors.White7, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(stringResource(R.string.src_empty), color = ShashaColors.TextRail, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp))
        Text(stringResource(R.string.src_empty_d), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
    }
}

private fun kindOf(s: SourceEntity) = runCatching { SourceKind.valueOf(s.kind) }.getOrNull()

@Composable
internal fun KindTag(kind: SourceKind?) {
    val (label, bg) = when (kind) {
        SourceKind.XTREAM -> R.string.kind_xtream to ShashaColors.Accent
        SourceKind.M3U -> R.string.kind_m3u to ShashaColors.Warning
        SourceKind.XMLTV -> R.string.kind_epg to ShashaColors.TextSecondary
        else -> R.string.kind_addon to ShashaColors.Stremio
    }
    Box(Modifier.width(32.dp).background(bg, RoundedCornerShape(4.dp)).padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(label), color = ShashaColors.Bg, maxLines = 1, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 6.5.sp, letterSpacing = .06.em))
    }
}

@Composable
private fun SourceRow(s: SourceEntity, syncing: Boolean, onRefresh: () -> Unit, onRemove: () -> Unit, modifier: Modifier) {
    val host = LocalRemoteActions.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val kind = kindOf(s)
    val (status, color) = when {
        syncing && s.lastOk == null -> stringResource(R.string.src_updating) to ShashaColors.Warning
        s.lastOk == false -> stringResource(R.string.src_failed) to ShashaColors.DangerFg
        kind == SourceKind.STREMIO_ADDON -> stringResource(R.string.src_active) to ShashaColors.Success
        s.lastOk == true -> stringResource(R.string.src_synced) to ShashaColors.Success
        else -> stringResource(R.string.job_waiting) to ShashaColors.TextMuted
    }
    val info = infoLine(s, kind)
    val options = listOf(
        RemoteOption(stringResource(R.string.src_refresh), ColorKey.Blue, onSelect = onRefresh),
        RemoteOption(stringResource(R.string.src_remove), ColorKey.Yellow, onSelect = onRemove),
    )
    Row(
        modifier
            .fillMaxWidth()
            .remoteOptions(options)
            .focusRing(interaction, 8.dp)
            .background(if (focused) ShashaColors.White13 else ShashaColors.White7, RoundedCornerShape(8.dp))
            // OK on a source opens its options (refresh, remove); the colour keys do the same directly.
            .clickable(interaction, indication = null, role = Role.Button) { host.openMenu() }
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        KindTag(kind)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(s.name, color = ShashaColors.TextRail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp))
            Text(info, color = ShashaColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(5.dp).background(color, CircleShape))
            Text(status, color = color, style = TextStyle(fontFamily = BodyFamily, fontSize = 7.5.sp))
        }
    }
}

@Composable
private fun infoLine(s: SourceEntity, kind: SourceKind?): String {
    val nf = remember { NumberFormat.getIntegerInstance() }
    val refreshed = s.lastSyncMs?.let {
        stringResource(R.string.src_refreshed, DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS).toString().lowercase())
    }
    val parts = buildList {
        when (kind) {
            SourceKind.XTREAM -> {
                add(pluralStringResource(R.plurals.src_live, s.liveCount, nf.format(s.liveCount)))
                add(pluralStringResource(R.plurals.src_movies, s.movieCount, nf.format(s.movieCount)))
                add(pluralStringResource(R.plurals.src_series, s.seriesCount, nf.format(s.seriesCount)))
                s.accountExpiresMs?.let { add(stringResource(R.string.ob_test_expires, java.text.DateFormat.getDateInstance().format(java.util.Date(it)))) }
            }
            SourceKind.M3U -> {
                add(pluralStringResource(R.plurals.count_channels, s.liveCount, s.liveCount))
                if (s.movieCount > 0) add(pluralStringResource(R.plurals.count_titles, s.movieCount, s.movieCount))
                refreshed?.let { add(it) }
            }
            SourceKind.XMLTV -> {
                add(pluralStringResource(R.plurals.count_guide_channels, s.guideChannelCount, s.guideChannelCount))
                refreshed?.let { add(it) }
            }
            else -> add(s.addonName?.let { stringResource(R.string.src_addon_named, it) } ?: stringResource(R.string.src_addon))
        }
    }
    return if (s.lastOk == false) stringResource(R.string.job_failed) else parts.joinToString(" · ")
}

@Composable
private fun AddPanel(vm: SourcesViewModel, form: AddForm, firstTab: FocusRequester, modifier: Modifier, onStremioAccount: () -> Unit) {
    val labelStyle = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp, color = ShashaColors.TextSecondary)
    Column(
        modifier.background(ShashaColors.Glass74).padding(start = 20.dp, end = 48.dp, top = 27.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.src_add_title), color = ShashaColors.TextRail, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            AddTab.entries.forEach { tab ->
                TypeTab(
                    tabLabel(tab), selected = tab == form.tab, onFocus = { if (tab != form.tab) vm.selectTab(tab) },
                    modifier = if (tab == AddTab.M3U) Modifier.focusRequester(firstTab) else Modifier,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val field = @Composable { value: String, label: Int, placeholder: String, type: KeyboardType, password: Boolean, change: (AddForm, String) -> AddForm ->
                    TvTextField(value, { v -> vm.edit { change(it, v) } }, stringResource(label), placeholder = placeholder, password = password, keyboardType = type, labelStyle = labelStyle, gap = 4.dp, fieldPadding = 9.5.dp)
                }
                field(form.name, R.string.src_name, vm.defaultName(form.tab), KeyboardType.Text, false) { f, v -> f.copy(name = v) }
                when (form.tab) {
                    AddTab.M3U -> {
                        field(form.url, R.string.src_m3u_url, "http://provider.example/playlist.m3u", KeyboardType.Uri, false) { f, v -> f.copy(url = v) }
                        field(form.epgUrl, R.string.src_m3u_epg, "http://provider.example/epg.xml.gz", KeyboardType.Uri, false) { f, v -> f.copy(epgUrl = v) }
                        field(form.userAgent, R.string.src_user_agent, stringResource(R.string.src_default), KeyboardType.Text, false) { f, v -> f.copy(userAgent = v) }
                    }
                    AddTab.XTREAM -> {
                        field(form.server, R.string.src_server, "http://server.example:8080", KeyboardType.Uri, false) { f, v -> f.copy(server = v) }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.weight(1f)) { field(form.username, R.string.ob_f_username, "", KeyboardType.Text, false) { f, v -> f.copy(username = v) } }
                            Box(Modifier.weight(1f)) { field(form.password, R.string.ob_f_password, "", KeyboardType.Password, true) { f, v -> f.copy(password = v) } }
                        }
                        Note(stringResource(R.string.src_xtream_note))
                    }
                    AddTab.EPG -> {
                        field(form.url, R.string.src_epg_url, "http://guide.example/epg.xml.gz", KeyboardType.Uri, false) { f, v -> f.copy(url = v) }
                        field(form.shiftHours, R.string.src_shift, "0", KeyboardType.Decimal, false) { f, v -> f.copy(shiftHours = v) }
                        Note(stringResource(R.string.src_epg_note))
                    }
                    AddTab.STREMIO -> {
                        field(form.url, R.string.src_manifest, "https://addon.example/manifest.json", KeyboardType.Uri, false) { f, v -> f.copy(url = v) }
                        Column(
                            Modifier.fillMaxWidth().background(ShashaColors.White7, RoundedCornerShape(7.dp)).padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(stringResource(R.string.src_preview), color = ShashaColors.TextRail, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp))
                            val p = form.preview
                            if (p == null) {
                                Text(stringResource(R.string.src_preview_d), color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.5.sp))
                            } else {
                                Text(stringResource(R.string.src_preview_name, p.name, p.version), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
                                p.description?.let { Text(it, color = ShashaColors.TextMuted, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp)) }
                                val gives = listOfNotNull(
                                    if (p.catalogs > 0) androidx.compose.ui.res.pluralStringResource(R.plurals.src_preview_catalogs, p.catalogs, p.catalogs) else null,
                                    if ("meta" in p.resources) stringResource(R.string.src_res_meta) else null,
                                    if ("stream" in p.resources) stringResource(R.string.src_res_stream) else null,
                                    if ("subtitles" in p.resources) stringResource(R.string.src_res_subtitles) else null,
                                )
                                if (gives.isNotEmpty()) Text(gives.joinToString(" · "), color = ShashaColors.TextRail, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
                                if ("stream" !in p.resources) Text(stringResource(R.string.src_preview_no_streams), color = ShashaColors.Warning, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
                            }
                        }
                        // 02-05: install every addon of a Stremio account instead of one by URL.
                        ShashaButton(stringResource(R.string.stremio_connect_account), onStremioAccount, kind = ButtonKind.Secondary, fontSize = 8.5f, padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 11.dp, vertical = 6.dp), radius = 6.dp)
                    }
                }
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    ShashaButton(
                        stringResource(ctaLabel(form.tab)), vm::add, kind = ButtonKind.Primary, enabled = !form.busy,
                        padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), fontSize = 9.5f, radius = 6.dp,
                    )
                    ShashaButton(
                        stringResource(R.string.ob_test), vm::test, enabled = !form.busy,
                        padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), fontSize = 9.5f, radius = 6.dp,
                    )
                    val test = form.test
                    if (test != null) {
                        val (text, color) = when (test) {
                            TestUi.Running -> stringResource(R.string.ob_testing) to ShashaColors.TextSecondary
                            is TestUi.Ok -> test.text to ShashaColors.Success
                            is TestUi.Failed -> test.text to ShashaColors.Warning
                        }
                        Text(text, color = color, modifier = Modifier.weight(1f), maxLines = 2, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
                    }
                }
            }
            PhoneCard()
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, color = ShashaColors.TextMuted, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp, lineHeight = 12.sp))
}

/** Phone companion card: QR and pairing code from the cast server. A paired phone types into the focused field. */
@Composable
private fun PhoneCard() {
    Column(
        Modifier.width(174.dp).background(ShashaColors.White7, RoundedCornerShape(9.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.src_phone), color = ShashaColors.TextRail, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp))
        PhoneQrCode(126.dp)
        Text(stringResource(R.string.src_phone_d), color = ShashaColors.TextSecondary, style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp))
        val code = phonePairingCode()
        val described = stringResource(R.string.a11y_pairing_code, code)
        Text(
            code, color = ShashaColors.Accent, modifier = Modifier.semantics { contentDescription = described },
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, letterSpacing = .2.em),
        )
    }
}

@Composable
private fun TypeTab(label: String, selected: Boolean, onFocus: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier
            .onFocusChanged { if (it.isFocused) onFocus() }
            .focusRing(interaction, 14.dp)
            .background(if (selected) ShashaColors.TextRail else if (focused) ShashaColors.White20 else ShashaColors.White13, RoundedCornerShape(14.dp))
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onFocus)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    ) {
        Text(label, color = if (selected) ShashaColors.Bg else ShashaColors.TextRail, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp))
    }
}

@Composable
private fun tabLabel(tab: AddTab) = stringResource(
    when (tab) {
        AddTab.M3U -> R.string.src_tab_m3u
        AddTab.XTREAM -> R.string.src_tab_xtream
        AddTab.EPG -> R.string.src_tab_epg
        AddTab.STREMIO -> R.string.src_tab_addon
    },
)

private fun ctaLabel(tab: AddTab) = when (tab) {
    AddTab.M3U -> R.string.src_cta_m3u
    AddTab.XTREAM -> R.string.src_cta_xtream
    AddTab.EPG -> R.string.src_cta_epg
    AddTab.STREMIO -> R.string.src_cta_addon
}

@Composable
private fun RemoveDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val cancel = remember { FocusRequester() }
    DialogFrame(onDismiss, width = 280.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.src_remove_title, name), color = ShashaColors.TextPrimary, style = ShashaType.ScreenTitle)
            Text(stringResource(R.string.src_remove_body), color = ShashaColors.TextSecondary, style = ShashaType.Body)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShashaButton(stringResource(R.string.src_cancel), onDismiss, Modifier.focusRequester(cancel), kind = ButtonKind.Primary)
                ShashaButton(stringResource(R.string.src_remove), onConfirm, kind = ButtonKind.Danger)
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { cancel.requestFocus() } }
}

