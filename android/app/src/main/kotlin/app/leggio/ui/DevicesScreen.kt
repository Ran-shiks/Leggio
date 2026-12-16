package app.leggio.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.leggio.AppContainer
import app.leggio.R
import app.leggio.core.model.DeviceInfo
import app.leggio.core.model.Role
import app.leggio.core.service.LOCAL_DEVICE_ID
import app.leggio.ui.components.EmptyState
import app.leggio.ui.components.LeggioBottomSheet
import app.leggio.ui.components.LeggioTopBar
import app.leggio.ui.components.SheetAction
import app.leggio.ui.theme.LeggioShapes
import app.leggio.ui.theme.LeggioSpacing
import app.leggio.ui.theme.extraColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val REFRESH_MS = 3_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf<List<DeviceInfo>>(emptyList()) }
    var menuFor by remember { mutableStateOf<DeviceInfo?>(null) }
    var toRevoke by remember { mutableStateOf<DeviceInfo?>(null) }
    var toDemote by remember { mutableStateOf<DeviceInfo?>(null) }
    var guestNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    suspend fun reload() {
        devices = withContext(Dispatchers.IO) { container.devices.list().filter { it.id != LOCAL_DEVICE_ID } }
        guestNames =
            withContext(Dispatchers.IO) {
                container.data.profiles
                    .list()
                    .associate { it.id to it.name }
            }
    }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { reload() }
            delay(REFRESH_MS)
        }
    }
    Scaffold(
        modifier = Modifier.testTag("devices-screen"),
        topBar = { LeggioTopBar(stringResource(R.string.devices_title), onBack = onBack) },
    ) { padding ->
        if (devices.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Devices,
                title = stringResource(R.string.devices_title),
                message = stringResource(R.string.devices_empty),
                modifier = Modifier.padding(padding),
            )
        } else {
            LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                items(devices, key = { it.id }) { info ->
                    DeviceRow(info, guestNames[info.profileId], onMenu = { menuFor = info })
                }
            }
        }
    }
    menuFor?.let { info ->
        LeggioBottomSheet(onDismiss = { menuFor = null }) {
            Text(
                info.label,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = LeggioSpacing.lg, vertical = LeggioSpacing.sm),
            )
            if (info.role == Role.OWNER) {
                SheetAction(
                    stringResource(R.string.device_demote),
                    Icons.Rounded.PersonOutline,
                    onClick = {
                        menuFor = null
                        toDemote = info
                    },
                    modifier = Modifier.testTag("device-demote-${info.id}"),
                )
            }
            SheetAction(
                stringResource(R.string.device_revoke),
                Icons.Rounded.Block,
                onClick = {
                    menuFor = null
                    toRevoke = info
                },
                modifier = Modifier.testTag("device-revoke-${info.id}"),
                destructive = true,
            )
        }
    }
    toDemote?.let { info ->
        var name by remember(info.id) { mutableStateOf(info.label) }
        AlertDialog(
            onDismissRequest = { toDemote = null },
            title = { Text(stringResource(R.string.device_demote_title, info.label)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.device_demote_name)) },
                    singleLine = true,
                    modifier = Modifier.testTag("demote-name"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        toDemote = null
                        scope.launch {
                            withContext(Dispatchers.IO) { runCatching { container.guests.demoteDevice(info.id, name) } }
                            reload()
                        }
                    },
                    modifier = Modifier.testTag("demote-confirm"),
                ) { Text(stringResource(R.string.device_demote)) }
            },
            dismissButton = { TextButton(onClick = { toDemote = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    toRevoke?.let { info ->
        AlertDialog(
            onDismissRequest = { toRevoke = null },
            title = { Text(stringResource(R.string.device_revoke_title, info.label)) },
            text = { Text(stringResource(R.string.device_revoke_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        toRevoke = null
                        scope.launch {
                            withContext(Dispatchers.IO) { container.devices.revoke(info.id) }
                            reload()
                        }
                    },
                    modifier = Modifier.testTag("revoke-confirm"),
                ) { Text(stringResource(R.string.device_revoke)) }
            },
            dismissButton = { TextButton(onClick = { toRevoke = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun DeviceRow(
    info: DeviceInfo,
    guestName: String?,
    onMenu: () -> Unit,
) {
    val last =
        info.lastSeenAt?.let {
            DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
        } ?: stringResource(R.string.device_never)
    val admin = info.role == Role.OWNER
    ListItem(
        headlineContent = { Text(info.label, style = MaterialTheme.typography.bodyLarge) },
        modifier = Modifier.heightIn(min = LeggioSpacing.xxxl + LeggioSpacing.sm).testTag("device-row-${info.id}"),
        overlineContent = {
            RoleChip(stringResource(if (admin) R.string.device_role_admin else R.string.device_role_guest), admin)
        },
        supportingContent = {
            Column {
                if (!admin && guestName != null) Text(stringResource(R.string.device_guest_of, guestName))
                Text(stringResource(R.string.device_last_access, last))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LeggioSpacing.sm)) {
                    if (info.connected) {
                        Box(Modifier.size(LeggioSpacing.sm).clip(CircleShape).background(MaterialTheme.extraColors.success))
                    }
                    Text(stringResource(if (info.connected) R.string.device_connected else R.string.device_not_connected))
                }
            }
        },
        trailingContent = {
            IconButton(onClick = onMenu) {
                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.device_menu_title))
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

/** Role label: Admin in `primaryContainer`, Guest in `secondaryContainer`. */
@Composable
private fun RoleChip(
    text: String,
    admin: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = LeggioShapes.label,
        color = if (admin) colors.primaryContainer else colors.secondaryContainer,
        contentColor = if (admin) colors.onPrimaryContainer else colors.onSecondaryContainer,
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = LeggioSpacing.sm))
    }
}
