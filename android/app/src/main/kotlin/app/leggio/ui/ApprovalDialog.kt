package app.leggio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.leggio.AppContainer
import app.leggio.R
import app.leggio.core.model.ApprovalRequest
import app.leggio.ui.components.LeggioButton
import app.leggio.ui.components.LeggioOutlinedButton
import app.leggio.ui.components.LeggioTextButton
import app.leggio.ui.theme.LeggioSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TICK_MS = 1_000L
private const val RED_LAST_SECONDS = 30
private const val SECONDS_PER_MINUTE = 60

/** Shown over any screen while a browser waits; one request at a time, oldest first. Guest is the safe, filled choice. */
@Composable
fun ApprovalDialog(container: AppContainer) {
    val pending by container.approvalInbox.pending.collectAsState()
    val request = pending.firstOrNull() ?: return
    val scope = rememberCoroutineScope()
    var now by remember(request.id) { mutableLongStateOf(container.clock.now()) }
    LaunchedEffect(request.id) {
        while (true) {
            now = container.clock.now()
            delay(TICK_MS)
        }
    }

    fun answer(block: (ApprovalRequest) -> Unit) {
        scope.launch(Dispatchers.IO) {
            runCatching { block(request) }
            container.approvalInbox.requestClosed(request.id)
        }
    }
    val secondsLeft = ((request.expiresAt - now) / TICK_MS).coerceAtLeast(0)
    val countdownColor =
        if (secondsLeft <= RED_LAST_SECONDS) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    AlertDialog(
        onDismissRequest = {},
        modifier = Modifier.testTag("approval-dialog"),
        icon = { Icon(Icons.Rounded.Devices, contentDescription = null) },
        title = { Text(stringResource(R.string.approval_title)) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LeggioSpacing.sm)) {
                Text(request.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("approval-label"))
                Text(
                    request.remoteAddress,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("approval-address"),
                )
                Text(
                    stringResource(
                        R.string.approval_expires,
                        "%d:%02d".format(secondsLeft / SECONDS_PER_MINUTE, secondsLeft % SECONDS_PER_MINUTE),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = countdownColor,
                    modifier = Modifier.testTag("approval-countdown"),
                )
                LeggioButton(
                    stringResource(R.string.approval_guest),
                    { answer { container.guests.approveAsGuest(it.id) } },
                    Modifier.fillMaxWidth().testTag("approval-guest"),
                )
                LeggioOutlinedButton(
                    stringResource(R.string.approval_admin),
                    { answer { container.access.approveAsAdmin(it.id) } },
                    Modifier.fillMaxWidth().testTag("approval-admin"),
                )
                Text(
                    stringResource(R.string.approval_admin_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
                    LeggioTextButton(
                        stringResource(R.string.approval_reject),
                        { answer { container.access.reject(it.id) } },
                        Modifier.testTag("approval-reject"),
                    )
                }
            }
        },
        confirmButton = {},
    )
}
