package app.leggio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.leggio.R
import app.leggio.core.model.Shelf
import app.leggio.ui.components.EmptyState
import app.leggio.ui.components.LeggioBottomSheet
import app.leggio.ui.components.LeggioFab
import app.leggio.ui.components.LeggioListItem
import app.leggio.ui.components.LeggioTextButton
import app.leggio.ui.components.LeggioTopBar
import app.leggio.ui.components.LeggioTopBarTextAction
import app.leggio.ui.components.SheetAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the name dialog is doing: creating a shelf or renaming [shelf]. */
private data class NameDialog(
    val shelf: Shelf?,
)

/**
 * The Shelves tab: shelves with their book counts; a tap shows the library filtered by that shelf, the "more" button
 * opens rename and delete, the button "New shelf" creates one, and "Reorder" shows arrows to move shelves.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelvesScreen(
    vm: LibraryViewModel,
    onTab: (Tab) -> Unit,
) {
    var reordering by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<NameDialog?>(null) }
    var menuFor by remember { mutableStateOf<Shelf?>(null) }
    val counts by produceState(emptyMap<String, Int>(), vm.shelves, vm.entries) {
        value =
            withContext(Dispatchers.IO) {
                vm.shelves.associate {
                    it.id to
                        vm.container.shelves
                            .bookIds(it.id)
                            .size
                }
            }
    }
    Scaffold(
        modifier = Modifier.testTag("shelves-screen"),
        topBar = {
            LeggioTopBar(
                stringResource(R.string.nav_shelves),
                actions = {
                    if (vm.shelves.size > 1) {
                        LeggioTopBarTextAction(
                            stringResource(if (reordering) R.string.shelves_reorder_done else R.string.shelves_reorder),
                            onClick = { reordering = !reordering },
                            modifier = Modifier.testTag("shelves-reorder-button"),
                        )
                    }
                },
            )
        },
        bottomBar = { AppBottomBar(Tab.SHELVES, vm.container, onTab) },
        floatingActionButton = {
            LeggioFab(stringResource(R.string.shelf_new_button), { naming = NameDialog(null) }, Modifier.testTag("shelves-new-button"))
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            if (vm.shelves.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.CollectionsBookmark,
                    title = stringResource(R.string.nav_shelves),
                    message = stringResource(R.string.shelves_empty_hint),
                )
            } else {
                LazyColumn {
                    items(vm.shelves.size, key = { vm.shelves[it].id }) { index ->
                        val shelf = vm.shelves[index]
                        val count = counts[shelf.id] ?: 0
                        LeggioListItem(
                            title = shelf.name,
                            icon = Icons.Rounded.CollectionsBookmark,
                            summary = pluralStringResource(R.plurals.shelf_count_books, count, count),
                            onClick = {
                                if (!reordering) {
                                    vm.setShelf(shelf.id)
                                    onTab(Tab.LIBRARY)
                                }
                            },
                            modifier = Modifier.testTag("shelf-row-${shelf.id}"),
                            trailing = {
                                if (reordering) {
                                    ReorderButtons(index, vm.shelves.size) { vm.moveShelf(shelf.id, it) }
                                } else {
                                    IconButton(onClick = { menuFor = shelf }, modifier = Modifier.testTag("shelf-menu-${shelf.id}")) {
                                        Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.shelf_options))
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
    menuFor?.let { shelf ->
        LeggioBottomSheet(onDismiss = { menuFor = null }) {
            SheetAction(stringResource(R.string.shelf_rename), Icons.Rounded.Edit, {
                menuFor = null
                naming = NameDialog(shelf)
            })
            SheetAction(stringResource(R.string.shelf_delete), Icons.Rounded.Delete, {
                menuFor = null
                vm.deleteShelf(shelf.id)
            }, destructive = true)
        }
    }
    naming?.let { dialog -> ShelfNameDialog(vm, dialog.shelf) { naming = null } }
}

@Composable
private fun ReorderButtons(
    index: Int,
    count: Int,
    move: (Int) -> Unit,
) {
    Row {
        IconButton(onClick = { move(index - 1) }, enabled = index > 0) {
            Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.shelf_move_up_desc))
        }
        IconButton(onClick = { move(index + 1) }, enabled = index < count - 1) {
            Icon(Icons.Rounded.ArrowDownward, contentDescription = stringResource(R.string.shelf_move_down_desc))
        }
    }
}

@Composable
private fun ShelfNameDialog(
    vm: LibraryViewModel,
    shelf: Shelf?,
    onClose: () -> Unit,
) {
    var name by remember { mutableStateOf(shelf?.name.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(if (shelf == null) R.string.shelf_new_title else R.string.shelf_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.shelf_name_label)) },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                modifier = Modifier.testTag("shelf-name-field"),
            )
        },
        confirmButton = {
            LeggioTextButton(
                stringResource(if (shelf == null) R.string.shelf_create else R.string.shelf_rename),
                {
                    val done = { message: String? ->
                        error = message
                        if (message == null) onClose()
                    }
                    if (shelf == null) vm.createShelf(name, done) else vm.renameShelf(shelf.id, name, done)
                },
                Modifier.testTag("shelf-name-save"),
            )
        },
        dismissButton = { LeggioTextButton(stringResource(R.string.cancel), onClose) },
    )
}
