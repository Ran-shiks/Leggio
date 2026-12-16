package app.leggio.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.leggio.R
import app.leggio.core.model.Book
import app.leggio.ui.components.BookCover
import app.leggio.ui.components.LeggioTonalButton
import app.leggio.ui.components.LeggioTopBar
import app.leggio.ui.components.LeggioTopBarTextAction
import app.leggio.ui.theme.LeggioShapes
import app.leggio.ui.theme.LeggioSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val COVER_DECODE_WIDTH_PX = 600
private val CoverWidth = LeggioSpacing.qrSize

/** Big centred cover with "Change cover", Title and Author fields, "Save" in the top bar (route `book-details/{id}`). */
@Composable
fun BookDetailsScreen(
    bookId: String,
    vm: LibraryViewModel,
    onBack: () -> Unit,
) {
    val book by produceState<Book?>(null, bookId, vm.coverStamp) {
        value =
            withContext(Dispatchers.IO) {
                vm.container.data.books
                    .get(bookId)
            }
    }
    val current = book
    var title by remember(current?.id) { mutableStateOf(current?.title.orEmpty()) }
    var author by remember(current?.id) { mutableStateOf(current?.author.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) vm.replaceCover(bookId, uri)
        }
    val image by produceState<ImageBitmap?>(null, current?.coverPath, vm.coverStamp) {
        val path = current?.coverPath
        value = if (path == null) null else withContext(Dispatchers.IO) { decodeCover(vm, path) }
    }
    val changed = current != null && (title != current.title || author != current.author)
    Scaffold(
        modifier = Modifier.testTag("book-details-screen"),
        topBar = {
            LeggioTopBar(
                stringResource(R.string.book_details_title),
                onBack = onBack,
                actions = {
                    LeggioTopBarTextAction(
                        stringResource(R.string.save),
                        enabled = changed && title.isNotBlank(),
                        modifier = Modifier.testTag("edit-save"),
                        onClick = {
                            vm.editDetails(bookId, title, author) { message ->
                                error = message
                                if (message == null) onBack()
                            }
                        },
                    )
                },
            )
        },
    ) { padding ->
        if (current != null) {
            Column(
                Modifier
                    .padding(
                        padding,
                    ).padding(horizontal = LeggioSpacing.screenMargin)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(LeggioSpacing.lg),
            ) {
                BookCover(
                    current.id,
                    current.title,
                    current.author,
                    image,
                    Modifier.width(CoverWidth).testTag("book-details-cover"),
                    format = current.format.name,
                )
                LeggioTonalButton(
                    stringResource(R.string.book_change_cover),
                    { picker.launch("image/*") },
                    Modifier.testTag("book-change-cover"),
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.edit_field_title)) },
                    singleLine = true,
                    shape = LeggioShapes.field,
                    modifier = Modifier.fillMaxWidth().testTag("edit-title-field"),
                )
                OutlinedTextField(
                    value = author,
                    onValueChange = { author = it },
                    label = { Text(stringResource(R.string.edit_field_author)) },
                    singleLine = true,
                    shape = LeggioShapes.field,
                    isError = error != null,
                    supportingText = error?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                    modifier = Modifier.fillMaxWidth().testTag("edit-author-field"),
                )
            }
        }
    }
}

private fun decodeCover(
    vm: LibraryViewModel,
    path: String,
): ImageBitmap? =
    runCatching {
        val bytes =
            vm.container.data.fileStore
                .open(path)
                .use { it.readBytes() }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= COVER_DECODE_WIDTH_PX) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }.getOrNull()
