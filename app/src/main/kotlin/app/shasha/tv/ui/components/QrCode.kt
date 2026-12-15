package app.shasha.tv.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.qr.QrCode as QrMatrix
import app.shasha.tv.R
import app.shasha.tv.platform.cast.PhoneLink
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.ShashaColors

/**
 * A QR code on the light card of the design (Welcome 01-01, First source 01-03, Sources 07-01, Cast hub 08-01).
 * [text] null shows the card with "QR CODE" until there is something to encode (the server is still starting,
 * or the TV has no network). Modules are snapped to whole pixels so the code stays sharp at small sizes.
 */
@Composable
fun QrCode(text: String?, size: Dp, modifier: Modifier = Modifier, quietModules: Int = 3) {
    val qr = remember(text) { text?.let { runCatching { QrMatrix.encode(it) }.getOrNull() } }
    val desc = stringResource(if (qr != null) R.string.a11y_qr_phone else R.string.a11y_qr_placeholder)
    Box(
        modifier.size(size).background(ShashaColors.TextPrimary, RoundedCornerShape(size / 20)).semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) {
        if (qr == null) {
            Text(stringResource(R.string.qr_placeholder), color = ShashaColors.Bg, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = (size.value / 18).sp))
        } else {
            Canvas(Modifier.fillMaxSize()) {
                val n = qr.size
                val cell = kotlin.math.floor(this.size.minDimension / (n + quietModules * 2)).coerceAtLeast(1f)
                val origin = ((this.size.minDimension - cell * n) / 2f).let { kotlin.math.floor(it) }
                for (y in 0 until n) {
                    var x = 0
                    while (x < n) {
                        if (!qr[x, y]) { x++; continue }
                        var run = 1
                        while (x + run < n && qr[x + run, y]) run++
                        drawRect(ShashaColors.Bg, Offset(origin + x * cell, origin + y * cell), Size(cell * run, cell))
                        x += run
                    }
                }
            }
        }
    }
}

/** The phone pairing QR, from the cast server. */
@Composable
fun PhoneQrCode(size: Dp, modifier: Modifier = Modifier) {
    val link = LocalPhoneLink.current
    val pairing = link?.pairing?.collectAsState()?.value
    QrCode(pairing?.url, size, modifier)
}

/** The 4-digit pairing code shown next to the QR, or "––––" while there is none. */
@Composable
fun phonePairingCode(): String {
    val link = LocalPhoneLink.current
    val pairing: PhoneLink.Pairing? = link?.pairing?.collectAsState()?.value
    return pairing?.code ?: "––––"
}
