package app.shasha.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.os.ConfigurationCompat
import app.shasha.core.cast.PhoneEvent
import app.shasha.core.cast.PhoneForm
import app.shasha.tv.platform.cast.PhoneLink

/** The app's [PhoneLink], provided by MainActivity; null in previews. */
val LocalPhoneLink = staticCompositionLocalOf<PhoneLink?> { null }

/**
 * Shows [form] on a paired phone while this composable is on screen, and passes the phone's events to
 * [onEvent] (on the main thread). The form's language and direction follow the TV.
 */
@Composable
fun PhoneMirror(form: PhoneForm, onEvent: (PhoneEvent) -> Unit) {
    val link = LocalPhoneLink.current ?: return
    val owner = remember { Any() }
    val handler by rememberUpdatedState(onEvent)
    val lang = ConfigurationCompat.getLocales(LocalConfiguration.current)[0]?.language ?: "en"
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val full = form.copy(lang = lang, rtl = rtl)
    LaunchedEffect(full) { link.publish(owner, full) { handler(it) } }
    DisposableEffect(owner) { onDispose { link.withdraw(owner) } }
}
