package app.leggio.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import app.leggio.AppContainer
import app.leggio.R
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Message
import app.leggio.core.model.Outcome
import app.leggio.core.service.BatteryPrompt
import app.leggio.core.service.LOCAL_DEVICE_ID
import app.leggio.core.service.SettingKeys
import app.leggio.ui.components.GroupHeader
import app.leggio.ui.components.LeggioListItem
import app.leggio.ui.components.LeggioSnackbarHost
import app.leggio.ui.components.LeggioTextButton
import app.leggio.ui.components.LeggioTopBar
import app.leggio.ui.theme.LeggioSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val REFRESH_MS = 3_000L
private const val MINUTE_MS = 60_000L
private val CompactHeight = LeggioSpacing.xxxl * 15

/** What the management rows say; refreshed every few seconds while the tab is open. */
private data class Summaries(
    val approved: Int = 0,
    val connected: Int = 0,
    val guests: Int = 0,
    val lastBackupAt: Long? = null,
    val port: Int = 0,
    val idleMin: Int = 0,
)

@Composable
fun ServerScreen(
    container: AppContainer,
    onSettings: () -> Unit,
    onDevices: () -> Unit,
    onGuests: () -> Unit,
    onBackup: () -> Unit,
    onTab: (Tab) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by container.serverController.status.collectAsState()
    var error by remember { mutableStateOf<Message?>(null) }
    var now by remember { mutableLongStateOf(container.clock.now()) }
    var summaries by remember { mutableStateOf(Summaries()) }
    val snackbar = remember { SnackbarHostState() }
    val copied = stringResource(R.string.server_address_copied)
    LaunchedEffect(Unit) {
        while (true) {
            now = container.clock.now()
            summaries = withContext(Dispatchers.IO) { runCatching { loadSummaries(container) }.getOrDefault(summaries) }
            delay(REFRESH_MS)
        }
    }
    var prompt by remember { mutableStateOf<BatteryPrompt>(BatteryPrompt.None) }
    val start: () -> Unit = {
        scope.launch {
            prompt =
                withContext(Dispatchers.IO) { runCatching { container.battery.promptForServerStart() }.getOrDefault(BatteryPrompt.None) }
            error = (container.serverController.start() as? Outcome.Failed)?.message
        }
    }
    val askNotifications =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { start() }

    if (prompt == BatteryPrompt.Explain) {
        BatteryExplainDialog(
            onAccept = {
                prompt = BatteryPrompt.None
                scope.launch(Dispatchers.IO) { container.battery.explanationAccepted() }
            },
            onLater = { prompt = BatteryPrompt.None },
        )
    }
    Scaffold(
        modifier = Modifier.testTag("server-screen"),
        topBar = { LeggioTopBar(stringResource(R.string.server_title)) },
        bottomBar = { AppBottomBar(Tab.SERVER, container, onTab) },
        snackbarHost = { LeggioSnackbarHost(snackbar) },
    ) { padding ->
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize()) {
            // On a short screen the management rows come first, so they never sit below the fold.
            val compact = maxHeight < CompactHeight
            val list = @Composable { ManagementList(summaries, now, onSettings, onDevices, onGuests, onBackup) }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Column(
                    Modifier.padding(horizontal = LeggioSpacing.screenMargin),
                    verticalArrangement = Arrangement.spacedBy(LeggioSpacing.md),
                ) {
                    if (prompt == BatteryPrompt.Warn) {
                        Text(
                            stringResource(R.string.battery_warning),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("battery-warning"),
                        )
                        LeggioTextButton(
                            stringResource(R.string.battery_warning_link),
                            onClick = { scope.launch(Dispatchers.IO) { container.battery.openSystemSettings() } },
                            modifier = Modifier.testTag("battery-settings-link"),
                        )
                    }
                }
                if (compact) list()
                Column(Modifier.padding(horizontal = LeggioSpacing.screenMargin)) {
                    if (status.running) {
                        ServerOnCard(
                            RunningServer(
                                minutes = ((now - (status.startedAt ?: now)) / MINUTE_MS).coerceAtLeast(0).toInt(),
                                code = status.accessCode,
                                addresses = status.addresses,
                                connectedDevices = summaries.connected,
                            ),
                            onStop = { scope.launch { container.serverController.stop() } },
                            onCopied = { scope.launch { snackbar.showSnackbar(copied) } },
                        )
                    } else {
                        ServerOffCard(
                            error = error?.let { errorText(it) },
                            onStart = {
                                error = null
                                val needsAsk =
                                    Build.VERSION.SDK_INT >= 33 &&
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                                        PackageManager.PERMISSION_GRANTED
                                if (needsAsk) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else start()
                            },
                        )
                    }
                }
                if (!compact) list()
            }
        }
    }
}

@Composable
private fun ManagementList(
    summaries: Summaries,
    now: Long,
    onSettings: () -> Unit,
    onDevices: () -> Unit,
    onGuests: () -> Unit,
    onBackup: () -> Unit,
) {
    GroupHeader(stringResource(R.string.manage_group))
    LeggioListItem(
        stringResource(R.string.devices_button),
        onDevices,
        Modifier.testTag("devices-button"),
        icon = Icons.Rounded.Devices,
        summary =
            when {
                summaries.approved == 0 -> stringResource(R.string.devices_summary_none)
                summaries.connected == 0 -> stringResource(R.string.devices_summary_approved, summaries.approved)
                else -> stringResource(R.string.devices_summary_connected, summaries.approved, summaries.connected)
            },
    )
    LeggioListItem(
        stringResource(R.string.guests_button),
        onGuests,
        Modifier.testTag("guests-button"),
        icon = Icons.Rounded.Group,
        summary =
            if (summaries.guests == 0) {
                stringResource(R.string.guests_summary_none)
            } else {
                pluralStringResource(R.plurals.guests_summary, summaries.guests, summaries.guests)
            },
    )
    LeggioListItem(
        stringResource(R.string.backup_button),
        onBackup,
        Modifier.testTag("backup-button"),
        icon = Icons.Rounded.Inventory2,
        summary =
            summaries.lastBackupAt?.let {
                stringResource(R.string.backup_summary_last, DateUtils.getRelativeTimeSpanString(it, now, DateUtils.DAY_IN_MILLIS))
            } ?: stringResource(R.string.backup_summary_never),
    )
    LeggioListItem(
        stringResource(R.string.server_settings_button),
        onSettings,
        Modifier.testTag("server-settings-button"),
        icon = Icons.Rounded.Settings,
        summary = if (summaries.port == 0) null else stringResource(R.string.settings_summary, summaries.port, summaries.idleMin),
    )
}

private fun loadSummaries(container: AppContainer): Summaries {
    val approved = container.devices.list().filter { it.id != LOCAL_DEVICE_ID && it.status == DeviceStatus.APPROVED }
    val settings = container.serverSettings.get()
    return Summaries(
        approved = approved.size,
        connected = approved.count { it.connected },
        guests = container.guests.list().size,
        lastBackupAt =
            container.data.settings
                .get(SettingKeys.BACKUP_LAST_AT)
                ?.toLongOrNull(),
        port = settings.port,
        idleMin = settings.idleTimeoutMin,
    )
}

@Composable
private fun BatteryExplainDialog(
    onAccept: () -> Unit,
    onLater: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onLater,
        text = {
            Column(Modifier.testTag("battery-explain-dialog"), verticalArrangement = Arrangement.spacedBy(LeggioSpacing.sm)) {
                Text(stringResource(R.string.battery_explain_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.battery_explain_body))
            }
        },
        confirmButton = {
            TextButton(onClick = onAccept, modifier = Modifier.testTag("battery-explain-button")) {
                Text(stringResource(R.string.battery_explain_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onLater, modifier = Modifier.testTag("battery-explain-later")) {
                Text(stringResource(R.string.battery_explain_later))
            }
        },
    )
}

@Composable
private fun errorText(message: Message): String =
    when (message.key) {
        "server.port_busy" -> stringResource(R.string.server_error_port_busy, message.args["port"].orEmpty())
        "server.no_network" -> stringResource(R.string.server_error_no_network)
        else -> stringResource(R.string.server_error_generic)
    }
