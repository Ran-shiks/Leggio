package app.leggio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.leggio.AppContainer
import app.leggio.R
import app.leggio.core.model.GuestInfo
import app.leggio.core.model.Shelf
import app.leggio.ui.components.GroupHeader
import app.leggio.ui.components.LeggioDestructiveButton
import app.leggio.ui.components.LeggioTextButton
import app.leggio.ui.components.LeggioTopBar
import app.leggio.ui.components.SwitchRow
import app.leggio.ui.theme.LeggioSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DETAIL_REFRESH_MS = 3_000L

/** One guest: shared shelves (checkboxes), Download and Upload switches, and "Delete guest". Changes apply at once. */
@Composable
fun GuestDetailScreen(
    guestId: String,
    container: AppContainer,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var guest by remember { mutableStateOf<GuestInfo?>(null) }
    var shelves by remember { mutableStateOf<List<Shelf>>(emptyList()) }
    var confirmDelete by remember { mutableStateOf(false) }

    suspend fun reload() {
        withContext(Dispatchers.IO) {
            guest = container.guests.list().firstOrNull { it.profile.id == guestId }
            shelves = container.shelves.list()
        }
    }

    fun act(block: () -> Unit) {
        scope.launch {
            withContext(Dispatchers.IO) { runCatching(block) }
            runCatching { reload() }
        }
    }
    LaunchedEffect(guestId) {
        while (true) {
            runCatching { reload() }
            delay(DETAIL_REFRESH_MS)
        }
    }
    val current = guest
    Scaffold(
        modifier = Modifier.testTag("guest-detail-screen"),
        topBar = { LeggioTopBar(current?.profile?.name.orEmpty(), onBack = onBack) },
    ) { padding ->
        if (current != null) {
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
                GroupHeader(stringResource(R.string.guest_detail_shared_shelves))
                if (shelves.isEmpty()) {
                    Text(stringResource(R.string.no_shelves_yet), modifier = Modifier.padding(horizontal = LeggioSpacing.lg))
                }
                shelves.forEach { shelf ->
                    val checked = shelf.id in current.shelfIds
                    val toggle = { on: Boolean ->
                        val next = if (on) current.shelfIds + shelf.id else current.shelfIds - shelf.id
                        act { container.guests.setShelves(guestId, shelves.map { it.id }.filter { it in next }) }
                    }
                    ListItem(
                        headlineContent = { Text(shelf.name) },
                        modifier = Modifier.fillMaxWidth().clickable { toggle(!checked) },
                        leadingContent = {
                            Checkbox(
                                checked,
                                onCheckedChange = null,
                                modifier = Modifier.testTag("guest-shelf-${shelf.id}"),
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
                GroupHeader(stringResource(R.string.guest_detail_permissions))
                SwitchRow(
                    stringResource(R.string.guest_download),
                    current.profile.canDownload,
                    { on -> act { container.guests.update(guestId, canDownload = on) } },
                    Modifier.testTag("guest-download-$guestId"),
                )
                SwitchRow(
                    stringResource(R.string.guest_upload),
                    current.profile.canUpload,
                    { on -> act { container.guests.update(guestId, canUpload = on) } },
                    Modifier.testTag("guest-upload-$guestId"),
                )
                LeggioDestructiveButton(
                    stringResource(R.string.guest_delete_button),
                    { confirmDelete = true },
                    Modifier.padding(LeggioSpacing.screenMargin).fillMaxWidth().testTag("guest-delete-$guestId"),
                )
            }
        }
    }
    if (confirmDelete && current != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            modifier = Modifier.testTag("guest-delete-dialog"),
            title = { Text(stringResource(R.string.guest_delete_title, current.profile.name)) },
            text = {
                val impact = current.impact
                if (impact.highlights > 0 || impact.notes > 0) Text(impactText(impact.highlights, impact.notes))
            },
            confirmButton = {
                LeggioTextButton(
                    stringResource(R.string.delete_confirm),
                    {
                        confirmDelete = false
                        scope.launch {
                            withContext(Dispatchers.IO) { runCatching { container.guests.delete(guestId) } }
                            onBack()
                        }
                    },
                    Modifier.testTag("guest-delete-confirm"),
                )
            },
            dismissButton = {
                LeggioTextButton(stringResource(R.string.cancel), { confirmDelete = false }, Modifier.testTag("guest-delete-cancel"))
            },
        )
    }
}
