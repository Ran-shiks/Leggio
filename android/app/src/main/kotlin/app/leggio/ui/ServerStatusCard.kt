package app.leggio.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.leggio.R
import app.leggio.core.model.NetworkKind
import app.leggio.core.model.ServerAddress
import app.leggio.ui.components.LeggioButton
import app.leggio.ui.components.LeggioDestructiveButton
import app.leggio.ui.components.LightDarkPreview
import app.leggio.ui.components.PreviewSurface
import app.leggio.ui.theme.LeggioShapes
import app.leggio.ui.theme.LeggioSpacing
import app.leggio.ui.theme.QrColors
import app.leggio.ui.theme.extraColors
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/** What the "Server on" card needs. [code] is the access code without spaces. */
data class RunningServer(
    val minutes: Int,
    val code: String?,
    val addresses: List<ServerAddress>,
    val connectedDevices: Int,
)

/** The card at the top of the Server tab while the server is off: a short text and the single filled button. */
@Composable
fun ServerOffCard(
    error: String?,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxWidth(), shape = LeggioShapes.statusCard, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(LeggioSpacing.lg), verticalArrangement = Arrangement.spacedBy(LeggioSpacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LeggioSpacing.md)) {
                Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.server_off_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                stringResource(R.string.server_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("server-error")) }
            LeggioButton(stringResource(R.string.server_start_button), onStart, Modifier.fillMaxWidth().testTag("server-start-button"))
        }
    }
}

/**
 * The card while the server is on: green dot with the uptime, access code in two groups, the QR code of the chosen
 * address (black on white always), the addresses (tap to show their QR, button to copy) and the Stop button.
 * Every address keeps its QR node in the tree; only the chosen one has a size.
 */
@Composable
fun ServerOnCard(
    server: RunningServer,
    onStop: () -> Unit,
    onCopied: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf<String?>(null) }
    val shownUrl = server.addresses.firstOrNull { it.url == chosen }?.url ?: server.addresses.firstOrNull()?.url
    Surface(modifier.fillMaxWidth(), shape = LeggioShapes.statusCard, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(LeggioSpacing.lg), verticalArrangement = Arrangement.spacedBy(LeggioSpacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LeggioSpacing.sm)) {
                Box(Modifier.size(LeggioSpacing.md).clip(CircleShape).background(MaterialTheme.extraColors.success))
                Text(stringResource(R.string.server_on_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.server_uptime, server.minutes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("server-running-time"),
                )
            }
            server.code?.let { code ->
                Text(
                    stringResource(R.string.server_code_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    code.chunked(CODE_GROUP).joinToString(" "),
                    style = MaterialTheme.typography.displaySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().testTag("server-code"),
                )
            }
            if (server.addresses.isEmpty()) {
                Text(stringResource(R.string.server_no_addresses), style = MaterialTheme.typography.bodyMedium)
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                server.addresses.forEach { address ->
                    QrCode(address, visible = address.url == shownUrl)
                }
            }
            server.addresses.forEach { address ->
                AddressRow(address, selected = address.url == shownUrl, onSelect = { chosen = address.url }) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText(address.url, address.url))
                    onCopied()
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LeggioSpacing.md)) {
                Text(
                    pluralStringResource(R.plurals.server_devices_connected, server.connectedDevices, server.connectedDevices),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).testTag("server-connected-count"),
                )
                LeggioDestructiveButton(stringResource(R.string.server_stop_button), onStop, Modifier.testTag("server-stop-button"))
            }
        }
    }
}

@Composable
private fun QrCode(
    address: ServerAddress,
    visible: Boolean,
) {
    val key = networkKey(address)
    val bitmap = remember(address.url) { qrBitmap(address.url) }
    val description = stringResource(R.string.server_qr_description, address.url)
    val size = if (visible) LeggioSpacing.qrSize + LeggioSpacing.xxl else 0.dp
    Box(
        Modifier
            .size(size)
            .clip(LeggioShapes.card)
            .background(QrColors.paper)
            .padding(if (visible) LeggioSpacing.lg else 0.dp),
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            filterQuality = FilterQuality.None,
            modifier = Modifier.fillMaxSize().testTag("server-qr-$key").semantics { contentDescription = description },
        )
    }
}

@Composable
private fun AddressRow(
    address: ServerAddress,
    selected: Boolean,
    onSelect: () -> Unit,
    onCopy: () -> Unit,
) {
    val key = networkKey(address)
    val label = if (address.kind == NetworkKind.WIFI) R.string.server_label_wifi else R.string.server_label_hotspot
    Row(
        Modifier.fillMaxWidth().heightIn(min = LeggioSpacing.minTouch).clickable(onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(LeggioSpacing.xxxl + LeggioSpacing.xl).testTag("server-address-label-$key"),
        )
        Text(
            address.url,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).testTag("server-address-$key"),
        )
        IconButton(onClick = onCopy) {
            Icon(
                Icons.Rounded.ContentCopy,
                contentDescription = stringResource(R.string.server_copy_address),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun networkKey(address: ServerAddress) = if (address.kind == NetworkKind.WIFI) "wifi" else "hotspot"

private const val CODE_GROUP = 3

/** One pixel per QR module, drawn without smoothing; the white margin is the box around it. */
private fun qrBitmap(text: String): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
    val pixels =
        IntArray(matrix.width * matrix.height) { i ->
            (if (matrix[i % matrix.width, i / matrix.width]) QrColors.ink else QrColors.paper).toArgb()
        }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
}

@LightDarkPreview
@Composable
private fun ServerCardsPreview() =
    PreviewSurface {
        Column(Modifier.padding(LeggioSpacing.lg), verticalArrangement = Arrangement.spacedBy(LeggioSpacing.lg)) {
            ServerOffCard(error = null, onStart = {})
            ServerOnCard(
                RunningServer(
                    25,
                    "481902",
                    listOf(
                        ServerAddress("http://192.168.1.23:8080", NetworkKind.WIFI),
                        ServerAddress("http://10.42.0.1:8080", NetworkKind.HOTSPOT),
                    ),
                    1,
                ),
                onStop = {},
                onCopied = {},
            )
        }
    }
