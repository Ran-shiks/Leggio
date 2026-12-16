package app.leggio.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.leggio.R
import app.leggio.core.model.Book
import app.leggio.core.model.DeletionImpact
import app.leggio.core.model.Shelf

@Composable
fun EditBookDialog(
    book: Book,
    vm: LibraryViewModel,
    onClose: () -> Unit,
) {
    var title by remember { mutableStateOf(book.title) }
    var author by remember { mutableStateOf(book.author) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.edit_field_title)) },
                    singleLine = true,
                    modifier = Modifier.testTag("edit-title-field"),
                )
                OutlinedTextField(
                    value = author,
                    onValueChange = { author = it },
                    label = { Text(stringResource(R.string.edit_field_author)) },
                    singleLine = true,
                    modifier = Modifier.testTag("edit-author-field"),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    vm.editDetails(book.id, title, author) { message ->
                        error = message
                        if (message == null) onClose()
                    }
                },
                modifier = Modifier.testTag("edit-save"),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun DeleteBookDialog(
    book: Book,
    vm: LibraryViewModel,
    context: Context,
    onClose: () -> Unit,
) {
    val impact by produceState<DeletionImpact?>(null, book.id) { value = vm.deletionImpact(book.id) }
    val hasAnnotations = impact?.let { it.highlights > 0 } == true
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Text(
                if (hasAnnotations) {
                    stringResource(R.string.delete_title)
                } else {
                    stringResource(R.string.delete_title_simple, book.title)
                },
            )
        },
        text = {
            val found = impact
            if (found != null && hasAnnotations) {
                Column {
                    if (found.perProfile.size > 1) {
                        found.perProfile.forEach { Text("${it.profileId}: ${impactText(it.highlights, it.notes)}") }
                    } else {
                        Text(impactText(found.highlights, found.notes))
                    }
                }
            } else {
                Text(stringResource(R.string.delete_message))
            }
        },
        confirmButton = {
            Row {
                if (hasAnnotations) {
                    TextButton(
                        onClick = { vm.shareExport(book.id, context) },
                        modifier = Modifier.testTag("delete-export-first"),
                    ) { Text(stringResource(R.string.delete_export_first)) }
                }
                TextButton(
                    onClick = {
                        vm.deleteBook(book.id)
                        onClose()
                    },
                    enabled = impact != null,
                    modifier = Modifier.testTag("delete-confirm"),
                ) { Text(stringResource(R.string.delete_confirm)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onClose, modifier = Modifier.testTag("delete-cancel")) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
internal fun impactText(
    highlights: Int,
    notes: Int,
): String {
    val h = pluralStringResource(R.plurals.highlights_count, highlights, highlights)
    val n = pluralStringResource(R.plurals.notes_count, notes, notes)
    return stringResource(R.string.delete_impact, h, n)
}

@Composable
fun BookShelvesDialog(
    bookId: String,
    vm: LibraryViewModel,
    onClose: () -> Unit,
) {
    val initial by produceState<List<String>?>(null, bookId) { value = vm.shelfIdsOf(bookId) }
    var chosen by remember(initial) { mutableStateOf(initial.orEmpty().toSet()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.book_shelves_title)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                if (vm.shelves.isEmpty()) Text(stringResource(R.string.no_shelves_yet))
                vm.shelves.forEach { shelf ->
                    Row(
                        Modifier.fillMaxWidth().testTag("book-shelf-option-${shelf.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = shelf.id in chosen,
                            onCheckedChange = { on -> chosen = if (on) chosen + shelf.id else chosen - shelf.id },
                        )
                        Text(shelf.name)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    vm.setBookShelves(bookId, vm.shelves.map { it.id }.filter { it in chosen })
                    onClose()
                },
                enabled = initial != null,
                modifier = Modifier.testTag("book-shelves-save"),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ShelvesDialog(
    vm: LibraryViewModel,
    onClose: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<Shelf?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.shelves_title)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                val editing = renaming
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.shelf_new_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("shelf-name-field"),
                )
                TextButton(
                    onClick = {
                        val done = { message: String? ->
                            error = message
                            if (message == null) {
                                newName = ""
                                renaming = null
                            }
                        }
                        if (editing == null) vm.createShelf(newName, done) else vm.renameShelf(editing.id, newName, done)
                    },
                    modifier = Modifier.testTag("shelf-name-save"),
                ) { Text(stringResource(if (editing == null) R.string.shelf_create else R.string.shelf_rename)) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                vm.shelves.forEachIndexed { index, shelf ->
                    Column(Modifier.padding(vertical = 4.dp).testTag("shelf-row-${shelf.id}")) {
                        Text(shelf.name, style = MaterialTheme.typography.titleSmall)
                        Row {
                            TextButton(
                                onClick = {
                                    renaming = shelf
                                    newName = shelf.name
                                    error = null
                                },
                            ) { Text(stringResource(R.string.shelf_rename)) }
                            TextButton(onClick = { vm.deleteShelf(shelf.id) }) { Text(stringResource(R.string.shelf_delete)) }
                            TextButton(onClick = { vm.moveShelf(shelf.id, index - 1) }, enabled = index > 0) {
                                Text(stringResource(R.string.shelf_move_up))
                            }
                            TextButton(onClick = { vm.moveShelf(shelf.id, index + 1) }, enabled = index < vm.shelves.size - 1) {
                                Text(stringResource(R.string.shelf_move_down))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
fun ImportSummaryDialog(
    summary: ImportSummaryUi,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.import_summary_title)) },
        text = {
            Column(Modifier.testTag("import-summary"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(summary.summary, style = MaterialTheme.typography.titleSmall)
                summary.skipped.forEach { Text(it) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.ok)) } },
    )
}
