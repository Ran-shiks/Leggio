package app.leggio.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import app.leggio.AppContainer
import app.leggio.R
import app.leggio.core.model.DeviceInfo
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.GuestInfo
import app.leggio.core.model.Shelf
import app.leggio.ui.components.EmptyState
import app.leggio.ui.components.LeggioTopBar
import app.leggio.ui.theme.LeggioShapes
import app.leggio.ui.theme.LeggioSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val GUESTS_REFRESH_MS = 3_000L
private const val SCRIM_ALPHA = 0.4f

/** The phone's "Guests" screen (US-4.07, tag `guests-screen`). Tags and texts: the design notes "T4 additions". */
@Composable
fun GuestsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var guests by remember { mutableStateOf<List<GuestInfo>>(emptyList()) }
    var shelves by remember { mutableStateOf<List<Shelf>>(emptyList()) }
    var revoke by remember { mutableStateOf<DeviceInfo?>(null) }
    var promote by remember { mutableStateOf<Pair<DeviceInfo, GuestInfo>?>(null) }

    suspend fun reload() {
        withContext(Dispatchers.IO) {
            guests = container.guests.list()
            shelves = container.shelves.list()
        }
    }

    fun act(block: () -> Unit) {
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching(block)
            }
            runCatching { reload() }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { reload() }
            delay(GUESTS_REFRESH_MS)
        }
    }
    Scaffold(
        modifier = Modifier.testTag("guests-screen"),
        topBar = { LeggioTopBar(stringResource(R.string.guests_title), onBack = onBack) },
    ) { padding ->
        if (guests.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Group,
                title = stringResource(R.string.guests_title),
                message = stringResource(R.string.guests_empty),
                modifier = Modifier.padding(padding).testTag("guests-empty"),
            )
        } else {
            LazyColumn(
                Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(LeggioSpacing.screenMargin),
                verticalArrangement = Arrangement.spacedBy(LeggioSpacing.md),
            ) {
                items(guests, key = { it.profile.id }) { guest ->
                    GuestRow(guest, shelves, onOpen = { onOpen(guest.profile.id) }, onRevoke = { revoke = it }, onPromote = {
                        promote = it to guest
                    })
                }
            }
        }
    }
    revoke?.let { info ->
        AlertDialog(
            onDismissRequest = { revoke = null },
            title = { Text(stringResource(R.string.device_revoke_title, info.label)) },
            text = { Text(stringResource(R.string.device_revoke_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        revoke = null
                        act { container.devices.revoke(info.id) }
                    },
                    modifier = Modifier.testTag("revoke-confirm"),
                ) { Text(stringResource(R.string.device_revoke)) }
            },
            dismissButton = { TextButton(onClick = { revoke = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    promote?.let { (device, guest) ->
        InlineConfirm(
            title = stringResource(R.string.guest_make_admin_title),
            message = stringResource(R.string.guest_make_admin_message, device.label, guest.profile.name),
            confirmText = stringResource(R.string.guest_make_admin),
            onConfirm = {
                promote = null
                act { container.guests.promoteDevice(device.id) }
            },
            onCancel = { promote = null },
        )
    }
}

@Composable
private fun GuestRow(
    guest: GuestInfo,
    shelves: List<Shelf>,
    onOpen: () -> Unit,
    onRevoke: (DeviceInfo) -> Unit,
    onPromote: (DeviceInfo) -> Unit,
) {
    val id = guest.profile.id
    val shelfNames = shelves.filter { it.id in guest.shelfIds }.joinToString(", ") { it.name }
    val permissions =
        when {
            guest.profile.canDownload && guest.profile.canUpload -> R.string.guest_perm_both
            guest.profile.canDownload -> R.string.guest_perm_download
            guest.profile.canUpload -> R.string.guest_perm_upload
            else -> R.string.guest_perm_none
        }
    val last =
        guest.lastAccessAt?.let {
            DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
        } ?: stringResource(R.string.device_never)
    Surface(
        Modifier
            .fillMaxWidth()
            .testTag("guest-row-$id")
            .clickable(onClick = onOpen)
            .semantics(mergeDescendants = true) {},
        shape = LeggioShapes.card,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(LeggioSpacing.lg), verticalArrangement = Arrangement.spacedBy(LeggioSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(guest.profile.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            guest.devices.filter { it.status == DeviceStatus.APPROVED }.forEach { device ->
                Row(Modifier.fillMaxWidth().testTag("guest-device-${device.id}"), verticalAlignment = Alignment.CenterVertically) {
                    Text(device.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { onPromote(device) }, modifier = Modifier.testTag("guest-device-admin-${device.id}")) {
                        Text(stringResource(R.string.guest_make_admin))
                    }
                    TextButton(onClick = { onRevoke(device) }, modifier = Modifier.testTag("guest-device-revoke-${device.id}")) {
                        Text(stringResource(R.string.device_revoke))
                    }
                }
            }
            val summaryColor = MaterialTheme.colorScheme.onSurfaceVariant
            Text(
                shelfNames.ifEmpty { stringResource(R.string.guest_no_shelves) },
                style = MaterialTheme.typography.bodyMedium,
                color = summaryColor,
            )
            Text(stringResource(permissions), style = MaterialTheme.typography.bodyMedium, color = summaryColor)
            Text(stringResource(R.string.device_last_access, last), style = MaterialTheme.typography.bodyMedium, color = summaryColor)
        }
    }
}

/**
 * Confirmation drawn inside the screen, not in a separate window: a window that is still being removed keeps the
 * system Back key, so Back right after "Make admin" would not leave the screen (found by US407).
 */
@Composable
private fun InlineConfirm(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                MaterialTheme.colorScheme.scrim.copy(alpha = SCRIM_ALPHA),
            ).clickable(enabled = true, onClick = onCancel),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.padding(LeggioSpacing.xl).clickable(enabled = false, onClick = {}),
        ) {
            Column(Modifier.padding(LeggioSpacing.xl), verticalArrangement = Arrangement.spacedBy(LeggioSpacing.lg)) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                Text(message)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel, modifier = Modifier.testTag("make-admin-cancel")) {
                        Text(stringResource(R.string.cancel))
                    }
                    TextButton(onClick = onConfirm, modifier = Modifier.testTag("make-admin-confirm")) { Text(confirmText) }
                }
            }
        }
    }
}
