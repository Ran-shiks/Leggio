package app.leggio.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.leggio.AppContainer
import app.leggio.R
import app.leggio.core.model.BackupReminder
import app.leggio.core.model.Message
import app.leggio.core.model.Outcome
import app.leggio.core.service.SettingKeys
import app.leggio.ui.components.LeggioButton
import app.leggio.ui.components.LeggioOutlinedButton
import app.leggio.ui.components.LeggioTopBar
import app.leggio.ui.theme.LeggioShapes
import app.leggio.ui.theme.LeggioSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** "Later" on the reminder hides it until the app is opened again (reset by MainActivity.onCreate). */
object BackupReminderState {
    @Volatile
    var dismissed = false
}

@Composable
fun BackupReminderCard(
    container: AppContainer,
    onBackupNow: () -> Unit,
) {
    var reminder by remember { mutableStateOf<BackupReminder?>(null) }
    var hidden by remember { mutableStateOf(BackupReminderState.dismissed) }
    LaunchedEffect(Unit) {
        reminder = withContext(Dispatchers.IO) { runCatching { container.backup.reminder() }.getOrNull() }
    }
    val current = reminder
    if (current == null || hidden) return
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).testTag("backup-reminder")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.backup_reminder, current.daysSinceLast))
            Row {
                TextButton(onClick = onBackupNow, modifier = Modifier.testTag("backup-reminder-now")) {
                    Text(stringResource(R.string.backup_reminder_now))
                }
                TextButton(
                    onClick = {
                        BackupReminderState.dismissed = true
                        hidden = true
                    },
                    modifier = Modifier.testTag("backup-reminder-later"),
                ) { Text(stringResource(R.string.backup_reminder_later)) }
            }
        }
    }
}

@Composable
fun BackupScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var pending by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun restore(uri: Uri) {
        scope.launch {
            busy = true
            val outcome =
                withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)!!.use { container.backup.restore(it) }
                    }.getOrElse { Outcome.Failed(Message("backup.not_leggio")) }
                }
            busy = false
            result =
                when (outcome) {
                    is Outcome.Ok -> {
                        scope.launch { container.restartServer() }
                        "restore-result" to R.string.backup_restored
                    }
                    is Outcome.Failed -> "restore-result" to failureText(outcome.message)
                }
        }
    }

    val createLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            if (uri != null) {
                scope.launch {
                    busy = true
                    val outcome =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver.openOutputStream(uri)!!.use { container.backup.create(it) }
                            }.getOrElse { Outcome.Failed(Message("backup.restore_failed")) }
                        }
                    busy = false
                    result =
                        "backup-result" to
                        when (outcome) {
                            is Outcome.Ok -> R.string.backup_created
                            is Outcome.Failed -> failureText(outcome.message)
                        }
                }
            }
        }
    val pickLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    val notEmpty =
                        withContext(Dispatchers.IO) {
                            container.data.books
                                .list()
                                .isNotEmpty()
                        }
                    if (notEmpty) pending = uri else restore(uri)
                }
            }
        }

    var lastBackupAt by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(result) {
        lastBackupAt =
            withContext(Dispatchers.IO) {
                container.data.settings
                    .get(SettingKeys.BACKUP_LAST_AT)
                    ?.toLongOrNull()
            }
    }
    Scaffold(
        modifier = Modifier.testTag("backup-screen"),
        topBar = { LeggioTopBar(stringResource(R.string.backup_title), onBack = onBack) },
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(horizontal = LeggioSpacing.screenMargin).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(LeggioSpacing.md),
        ) {
            Surface(Modifier.fillMaxWidth(), shape = LeggioShapes.card, color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    Modifier.padding(LeggioSpacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LeggioSpacing.lg),
                ) {
                    Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column {
                        Text(stringResource(R.string.backup_last_card), style = MaterialTheme.typography.titleMedium)
                        Text(
                            lastBackupAt?.let { DateFormat.getDateInstance(DateFormat.LONG).format(Date(it)) }
                                ?: stringResource(R.string.backup_never_card),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("backup-last-date"),
                        )
                    }
                }
            }
            LeggioButton(
                stringResource(R.string.backup_create_button),
                onClick = {
                    result = null
                    createLauncher.launch(container.backup.fileName())
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("backup-create"),
            )
            LeggioOutlinedButton(
                stringResource(R.string.backup_restore_button),
                onClick = {
                    result = null
                    pickLauncher.launch(arrayOf("*/*"))
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("backup-restore"),
            )
            if (busy) Text(stringResource(R.string.backup_restore_busy), style = MaterialTheme.typography.bodyMedium)
            result?.let { (tag, text) ->
                Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag(tag))
            }
        }
    }

    pending?.let { uri ->
        AlertDialog(
            onDismissRequest = { pending = null },
            text = { Text(stringResource(R.string.backup_restore_confirm), modifier = Modifier.testTag("restore-confirm-dialog")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pending = null
                        restore(uri)
                    },
                    modifier = Modifier.testTag("restore-confirm"),
                ) { Text(stringResource(R.string.backup_restore_continue)) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }, modifier = Modifier.testTag("restore-cancel")) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

private fun failureText(message: Message): Int =
    when (message.key) {
        "backup.not_leggio" -> R.string.backup_not_leggio
        "backup.newer_version" -> R.string.backup_newer_version
        else -> R.string.backup_restore_failed
    }
