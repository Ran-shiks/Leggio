package app.leggio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.leggio.AppContainer
import app.leggio.R
import app.leggio.core.model.Outcome
import app.leggio.core.model.ServerSettings
import app.leggio.core.service.ServerSettingsService
import app.leggio.ui.components.GroupHeader
import app.leggio.ui.components.LeggioTextButton
import app.leggio.ui.components.LeggioTopBar
import app.leggio.ui.components.LeggioTopBarTextAction
import app.leggio.ui.components.NumericField
import app.leggio.ui.components.SwitchRow
import app.leggio.ui.theme.LeggioSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_DIGITS = 5
private const val DEFAULT_REMINDER_DAYS = 30

/** What the fields hold, as typed. [reminderOn] false stores 0 (reminder off). */
private data class Draft(
    val port: String,
    val idle: String,
    val clients: String,
    val upload: String,
    val reminderOn: Boolean,
    val reminderDays: String,
) {
    /** The value of each setting key, or null while its field is empty or off-range. */
    fun valueOf(key: String): Int? =
        when (key) {
            ServerSettingsService.PORT -> port.toIntOrNull()
            ServerSettingsService.IDLE -> idle.toIntOrNull()
            ServerSettingsService.CLIENTS -> clients.toIntOrNull()
            ServerSettingsService.UPLOAD -> upload.toIntOrNull()
            else -> if (reminderOn) reminderDays.toIntOrNull() else 0
        }

    fun toSettings(): ServerSettings? =
        ServerSettings(
            port = valueOf(ServerSettingsService.PORT) ?: return null,
            idleTimeoutMin = valueOf(ServerSettingsService.IDLE) ?: return null,
            maxClients = valueOf(ServerSettingsService.CLIENTS) ?: return null,
            maxUploadMb = valueOf(ServerSettingsService.UPLOAD) ?: return null,
            backupReminderDays = valueOf(ServerSettingsService.REMINDER) ?: return null,
        )
}

private fun ServerSettings.toDraft() =
    Draft(
        port.toString(),
        idleTimeoutMin.toString(),
        maxClients.toString(),
        maxUploadMb.toString(),
        reminderOn = backupReminderDays > 0,
        reminderDays = (if (backupReminderDays > 0) backupReminderDays else DEFAULT_REMINDER_DAYS).toString(),
    )

/** Port, idle timeout, limits and backup reminder. Ranges and error messages are `ServerSettingsService`'s (US-3.14). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServerSettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var base by remember { mutableStateOf<ServerSettings?>(null) }
    var draft by remember { mutableStateOf(ServerSettings().toDraft()) }
    var confirmDiscard by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { container.serverSettings.get() }
        base = loaded
        draft = loaded.toDraft()
    }

    // Read from the state at call time: Back can arrive before the recomposition that follows an edit.
    fun isDirty() = base?.let { draft.toSettings() != it } ?: false
    val dirty = isDirty()

    fun errorOf(key: String): Int? {
        val text =
            when (key) {
                ServerSettingsService.PORT -> draft.port
                ServerSettingsService.IDLE -> draft.idle
                ServerSettingsService.CLIENTS -> draft.clients
                ServerSettingsService.UPLOAD -> draft.upload
                else -> if (draft.reminderOn) draft.reminderDays else "0"
            }
        val value = draft.valueOf(key)
        return when {
            text.isEmpty() -> R.string.settings_error_empty
            value != null && value in ServerSettingsService.SETTING_RANGES.getValue(key) -> null
            value == 0 && key == ServerSettingsService.REMINDER && !draft.reminderOn -> null
            else -> errorString(key)
        }
    }
    val valid = ServerSettingsService.SETTING_RANGES.keys.all { errorOf(it) == null }
    val onClose = {
        if (isDirty()) confirmDiscard = true else onBack()
    }
    BackHandler(onBack = onClose)
    // Back with the keyboard open only hides the keyboard: with unsaved edits that press asks "Discard changes?" too.
    val imeVisible = WindowInsets.isImeVisible
    var keyboardDone by remember { mutableStateOf(false) }
    var wasImeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (wasImeVisible && !imeVisible && dirty && !keyboardDone) confirmDiscard = true
        if (imeVisible) keyboardDone = false
        wasImeVisible = imeVisible
    }

    Scaffold(
        modifier = Modifier.testTag("server-settings-screen"),
        topBar = {
            LeggioTopBar(
                stringResource(R.string.server_settings_button),
                onBack = onClose,
                actions = {
                    LeggioTopBarTextAction(
                        stringResource(R.string.save),
                        enabled = dirty && valid,
                        modifier = Modifier.testTag("settings-save"),
                        onClick = {
                            val updated = draft.toSettings() ?: return@LeggioTopBarTextAction
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { container.serverSettings.update(updated) }
                                if (result is Outcome.Ok) onBack()
                            }
                        },
                    )
                },
            )
        },
    ) { padding ->
        // The fields appear once the stored values are loaded, so that a quick edit is never overwritten by the load.
        if (base == null) return@Scaffold
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            GroupHeader(stringResource(R.string.settings_group_connection))
            Field(
                draft.port,
                { draft = draft.copy(port = it) },
                R.string.settings_label_port,
                null,
                R.string.settings_help_port,
                errorOf(ServerSettingsService.PORT),
                "settings-port",
                { keyboardDone = true },
            )
            GroupHeader(stringResource(R.string.settings_group_saving))
            Field(
                draft.idle,
                { draft = draft.copy(idle = it) },
                R.string.settings_label_idle,
                R.string.settings_unit_min,
                R.string.settings_help_idle,
                errorOf(ServerSettingsService.IDLE),
                "settings-idle-timeout",
                { keyboardDone = true },
            )
            GroupHeader(stringResource(R.string.settings_group_limits))
            Field(
                draft.clients,
                { draft = draft.copy(clients = it) },
                R.string.settings_label_clients,
                null,
                null,
                errorOf(ServerSettingsService.CLIENTS),
                "settings-max-clients",
                { keyboardDone = true },
            )
            Field(
                draft.upload,
                { draft = draft.copy(upload = it) },
                R.string.settings_label_upload,
                R.string.settings_unit_mb,
                null,
                errorOf(ServerSettingsService.UPLOAD),
                "settings-max-upload",
                { keyboardDone = true },
            )
            GroupHeader(stringResource(R.string.settings_group_backup))
            SwitchRow(
                stringResource(R.string.settings_label_reminder),
                checked = draft.reminderOn,
                onCheckedChange = { draft = draft.copy(reminderOn = it) },
                modifier = Modifier.testTag("settings-backup-reminder-switch"),
            )
            Text(
                stringResource(R.string.settings_help_reminder),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = LeggioSpacing.lg).padding(bottom = LeggioSpacing.sm),
            )
            if (draft.reminderOn) {
                Field(
                    draft.reminderDays,
                    { draft = draft.copy(reminderDays = it) },
                    R.string.settings_label_every,
                    R.string.settings_unit_days,
                    null,
                    errorOf(ServerSettingsService.REMINDER),
                    "settings-backup-reminder",
                    { keyboardDone = true },
                )
            }
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.discard_title)) },
            confirmButton = { LeggioTextButton(stringResource(R.string.discard_confirm), onBack, Modifier.testTag("discard-confirm")) },
            dismissButton = {
                LeggioTextButton(stringResource(R.string.discard_keep), { confirmDiscard = false }, Modifier.testTag("discard-keep"))
            },
        )
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: Int,
    unit: Int?,
    help: Int?,
    error: Int?,
    tag: String,
    onDone: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    var touched by remember { mutableStateOf(false) }
    NumericField(
        value = value,
        onValueChange = { text ->
            onChange(text.filter(Char::isDigit).take(MAX_DIGITS))
        },
        label = stringResource(label),
        modifier =
            Modifier
                .padding(horizontal = LeggioSpacing.screenMargin)
                .testTag(tag)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            touched = true
                        }
                    }
                }.onFocusChanged { focus ->
                    // Focus that did not come from a touch (accessibility, tests) must not raise the keyboard: it would eat Back.
                    if (focus.isFocused && !touched) keyboard?.hide()
                    if (!focus.isFocused) touched = false
                },
        suffix = unit?.let { stringResource(it) },
        helper = help?.let { stringResource(it) },
        error = error?.let { stringResource(it) },
        onDone = onDone,
    )
}

private fun errorString(key: String): Int =
    when (key) {
        ServerSettingsService.PORT -> R.string.settings_error_port
        ServerSettingsService.IDLE -> R.string.settings_error_idle_timeout
        ServerSettingsService.CLIENTS -> R.string.settings_error_max_clients
        ServerSettingsService.UPLOAD -> R.string.settings_error_max_upload
        else -> R.string.settings_error_reminder_days
    }
