package app.shasha.tv.ui.screens.profiles

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.shasha.tv.R
import app.shasha.tv.data.db.ProfileEntity
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.DialogFrame
import app.shasha.tv.ui.components.RemoteOption
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.components.ProfileAvatar
import app.shasha.tv.ui.components.profileColors
import app.shasha.tv.ui.components.profileInitial
import app.shasha.tv.ui.components.remoteOptions
import app.shasha.tv.ui.screens.onboarding.MAX_PROFILES
import app.shasha.tv.ui.screens.pin.PinScreen
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.ShashaFocus
import app.shasha.tv.ui.theme.ShashaType
import kotlinx.coroutines.launch

/**
 * 02-02 Who's watching. OK picks a profile (PIN first when locked); Manage profiles switches to edit mode,
 * where OK edits. Hold OK on an avatar: Edit, Delete. Back leaves edit mode, then goes back.
 */
@Composable
fun WhoScreen(
    vm: WhoViewModel,
    onOpen: (ProfileEntity) -> Unit,
    onEdit: (Long) -> Unit,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val editMode by vm.editMode.collectAsStateWithLifecycle()
    val deleting by vm.deleting.collectAsStateWithLifecycle()
    val pin by vm.pin.ui.collectAsStateWithLifecycle()
    val clock by vm.clock.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val res = LocalResources.current
    val scope = rememberCoroutineScope()
    val focus = remember { mutableStateMapOf<Long, FocusRequester>() }
    val addFocus = remember { FocusRequester() }
    var focusedId by rememberSaveable { mutableStateOf<Long?>(null) }

    LaunchedEffect(vm) {
        vm.events.collect { e ->
            when (e) {
                is WhoEvent.Open -> onOpen(e.profile)
                is WhoEvent.Edit -> onEdit(e.profileId)
                WhoEvent.Add -> onAdd()
                is WhoEvent.Deleted -> Toast.makeText(context, res.getString(R.string.who_deleted, e.name), Toast.LENGTH_SHORT).show()
            }
        }
    }

    val list = profiles ?: return
    val editLabel = stringResource(R.string.who_edit)
    val deleteLabel = stringResource(R.string.who_delete)

    Box(Modifier.fillMaxSize()) {
        Image(painterResource(R.drawable.backdrop_ocean), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(ShashaColors.ProfilesScrimStart, ShashaColors.ProfilesScrimEnd))))

        Row(Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 27.dp), verticalAlignment = Alignment.CenterVertically) {
            LogoLockup()
            Spacer(Modifier.weight(1f))
            ClockText(clock)
        }

        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.who_title), color = ShashaColors.TextPrimary, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 32.sp))
            LazyRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
            ) {
                items(list, key = { it.id }) { p ->
                    val req = remember(p.id) { FocusRequester() }.also { focus[p.id] = it }
                    val (tone, ink) = profileColors(p.colorIndex)
                    val options = buildList {
                        add(RemoteOption(editLabel) { vm.edit(p) })
                        if (!p.owner && list.size > 1) add(RemoteOption(deleteLabel) { vm.askDelete(p) })
                    }
                    PersonCard(
                        name = p.name,
                        sub = if (editMode) editLabel else stringResource(R.string.who_opens_on, startLabel(p)),
                        locked = p.pinEnabled && !editMode,
                        editing = editMode,
                        avatar = { ProfileAvatar(profileInitial(p.name), tone, ink, 100.dp) },
                        description = buildString {
                            append(if (p.pinEnabled) stringResource(R.string.who_locked, p.name) else p.name)
                            if (p.kids) append(", ").append(stringResource(R.string.who_kids))
                        },
                        onClick = { focusedId = p.id; vm.pick(p) },
                        modifier = Modifier.focusRequester(req).remoteOptions(options),
                        onFocused = { focusedId = p.id },
                    )
                }
                if (list.size < MAX_PROFILES) {
                    item(key = "add") {
                        PersonCard(
                            name = stringResource(R.string.who_add),
                            sub = pluralStringResource(R.plurals.who_up_to, MAX_PROFILES, MAX_PROFILES),
                            locked = false, editing = false,
                            avatar = { ProfileAvatar("+", ShashaColors.AddProfileTone, ShashaColors.TextFaint, 100.dp, shade = ShashaColors.White6) },
                            description = stringResource(R.string.who_add),
                            onClick = { focusedId = null; vm.add() },
                            modifier = Modifier.focusRequester(addFocus),
                            onFocused = {},
                        )
                    }
                }
            }
            // Room for "Pick up where you left off" (shown once there is history, M5/M7) so the avatars sit where 02-02 draws them.
            Spacer(Modifier.height(48.dp))
        }

        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 27.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShashaButton(
                stringResource(if (editMode) R.string.who_done else R.string.who_manage), vm::toggleEditMode,
                padding = PaddingValues(horizontal = 14.dp, vertical = 7.dp), fontSize = 9f, radius = 6.dp,
                kind = if (editMode) ButtonKind.Primary else ButtonKind.Secondary,
            )
            ShashaButton(stringResource(R.string.nav_settings), onSettings, padding = PaddingValues(horizontal = 14.dp, vertical = 7.dp), fontSize = 9f, radius = 6.dp)
        }
    }

    // Initial focus: the profile picked last time (02-02 draws the ring on it), else the first.
    LaunchedEffect(list.isNotEmpty()) {
        val target = focusedId ?: vm.lastId.value?.takeIf { id -> list.any { it.id == id } } ?: list.firstOrNull()?.id
        runCatching { target?.let { focus[it]?.requestFocus() } ?: addFocus.requestFocus() }
    }

    deleting?.let { p ->
        DeleteDialog(p.name, onDelete = { vm.confirmDelete(); scope.launch { list.firstOrNull { it.owner }?.let { focus[it.id]?.requestFocus() } } }, onCancel = {
            vm.cancelDelete(); runCatching { focus[p.id]?.requestFocus() }
        })
    }

    pin?.let { ui ->
        PinScreen(
            ui,
            onDigit = vm.pin::digit, onDelete = vm.pin::delete, onClear = vm.pin::clear,
            onBack = { vm.pin.cancel(); runCatching { focusedId?.let { focus[it]?.requestFocus() } } },
            onContinue = vm.pin::proceed, onLockAgain = vm.pin::lockAgain,
        )
    }

    BackHandler(enabled = pin == null && deleting == null) {
        if (editMode) vm.leaveEditMode() else onBack()
    }
}

@Composable
private fun PersonCard(
    name: String,
    sub: String,
    locked: Boolean,
    editing: Boolean,
    avatar: @Composable () -> Unit,
    description: String,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    Column(
        modifier
            .width(110.dp)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$description, $sub" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            Modifier.size(100.dp).drawWithContent {
                drawContent()
                // 02-02: 5 px accent ring, 8 px outside the avatar.
                if (focused) {
                    val w = 2.5.dp.toPx()
                    drawCircle(ShashaFocus.RingColor, radius = size.minDimension / 2 + 4.dp.toPx() + w / 2, center = Offset(size.width / 2, size.height / 2), style = Stroke(w))
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            avatar()
            if (editing) {
                Box(Modifier.size(100.dp).background(ShashaColors.Bg.copy(alpha = .7f), CircleShape), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.ic_edit), null, Modifier.size(26.dp), colorFilter = ColorFilter.tint(ShashaColors.TextPrimary))
                }
            }
        }
        Text(
            name, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (focused) ShashaColors.TextPrimary else ShashaColors.ProfileNameIdle,
            style = TextStyle(fontFamily = BodyFamily, fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp),
        )
        Row(Modifier.heightIn(min = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (locked) Image(painterResource(R.drawable.ic_lock), null, Modifier.size(8.dp), colorFilter = ColorFilter.tint(ShashaColors.TextFaint))
            Text(
                sub, color = ShashaColors.TextFaint, textAlign = TextAlign.Center, maxLines = 2,
                style = TextStyle(fontFamily = BodyFamily, fontSize = 8.sp),
            )
        }
    }
}

@Composable
internal fun DeleteDialog(name: String, onDelete: () -> Unit, onCancel: () -> Unit) {
    val cancel = remember { FocusRequester() }
    DialogFrame(onCancel, width = 280.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.pe_delete_title, name), color = ShashaColors.TextPrimary, style = ShashaType.ScreenTitle)
            Text(stringResource(R.string.pe_delete_body), color = ShashaColors.TextSecondary, style = ShashaType.Body)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShashaButton(stringResource(R.string.pe_cancel), onCancel, Modifier.focusRequester(cancel))
                ShashaButton(stringResource(R.string.pe_delete), onDelete, kind = ButtonKind.Danger)
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { cancel.requestFocus() } }
}
