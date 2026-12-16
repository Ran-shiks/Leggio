package app.leggio.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.leggio.AppContainer
import app.leggio.R
import app.leggio.core.model.LibraryEntry
import app.leggio.core.model.ReadingStatus
import app.leggio.ui.components.BookCard
import app.leggio.ui.theme.LeggioShapes
import app.leggio.ui.theme.LeggioSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The cover tag the UI tests look for: the image when the book has a cover, the placeholder otherwise. */
private fun coverTag(entry: LibraryEntry) =
    if (entry.book.coverPath !=
        null
    ) {
        "book-cover-${entry.book.id}"
    } else {
        "book-placeholder-${entry.book.id}"
    }

/** A book of the library grid: tap opens, long press or the small menu button opens the actions sheet. */
@Composable
fun LibraryBookCard(
    entry: LibraryEntry,
    container: AppContainer,
    coverStamp: Int,
    highlighted: Boolean,
    onOpen: () -> Unit,
    onActions: () -> Unit,
) {
    val book = entry.book
    val image = book.coverPath?.let { rememberCover(container, it, coverStamp) }
    val opened = entry.state?.lastOpenedAt != null
    Box {
        BookCard(
            bookId = book.id,
            title = book.title,
            author = book.author,
            image = image,
            modifier = Modifier.testTag("book-card-${book.id}"),
            format = book.format.name,
            progress = if (opened) entry.state!!.progression.toFloat() else null,
            finished = entry.state?.status == ReadingStatus.FINISHED,
            onClick = onOpen,
            onLongClick = onActions,
            progressModifier = Modifier.testTag("book-progress-${book.id}"),
            coverModifier = Modifier.testTag(coverTag(entry)),
            onMenu = onActions,
            menuModifier = Modifier.testTag("book-menu-${book.id}"),
        )
        if (highlighted) {
            Text(
                stringResource(R.string.book_new),
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.labelSmall,
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(LeggioSpacing.xs)
                        .background(MaterialTheme.colorScheme.primary, LeggioShapes.label)
                        .padding(horizontal = LeggioSpacing.sm, vertical = LeggioSpacing.xs)
                        .testTag("book-highlight-${book.id}"),
            )
        }
    }
}

/** Reads and decodes a stored cover at a reduced size; null while loading or if it cannot be read. */
@Composable
fun rememberCover(
    container: AppContainer,
    path: String,
    stamp: Int,
): ImageBitmap? =
    produceState<ImageBitmap?>(null, path, stamp) {
        value =
            withContext(Dispatchers.IO) {
                runCatching {
                    val bytes =
                        container.data.fileStore
                            .open(path)
                            .use { it.readBytes() }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / (sample * 2) >= COVER_WIDTH_PX) sample *= 2
                    BitmapFactory
                        .decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                        ?.asImageBitmap()
                }.getOrNull()
            }
    }.value

private const val COVER_WIDTH_PX = 400
