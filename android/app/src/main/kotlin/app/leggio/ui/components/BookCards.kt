package app.leggio.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.leggio.R
import app.leggio.ui.theme.LeggioShapes
import app.leggio.ui.theme.LeggioSpacing

/** The 3 dp reading progress bar of the design: `primary` on `surfaceContainerHighest`. */
@Composable
fun ReadingProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth().height(3.dp),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/**
 * A book in the library grid: cover, then the progress bar (only if the book was opened; [progress] = null when
 * never opened) or "Finished", the title on two lines and the author on one. Tap opens, long press opens the actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookCard(
    bookId: String,
    title: String,
    author: String,
    image: ImageBitmap?,
    modifier: Modifier = Modifier,
    format: String? = null,
    progress: Float? = null,
    finished: Boolean = false,
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
    progressModifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
    onMenu: (() -> Unit)? = null,
    menuModifier: Modifier = Modifier,
) {
    Column(modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Box {
            BookCover(bookId, title, author, image, Modifier.fillMaxWidth(), format, imageModifier = coverModifier)
            if (onMenu != null) {
                // A 28 dp scrim circle inside a 40 dp touch area, tucked into the cover's top-end corner.
                Box(
                    modifier =
                        menuModifier
                            .align(Alignment.TopEnd)
                            .offset(x = LeggioSpacing.xs / 2, y = -LeggioSpacing.xs / 2)
                            .size(40.dp)
                            .clickable(role = Role.Button, onClick = onMenu),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(28.dp)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.book_menu),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        if (progress != null) ReadingProgressBar(progress, progressModifier.padding(top = LeggioSpacing.xs))
        if (finished) {
            Text(
                stringResource(R.string.book_finished),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = LeggioSpacing.xs),
            )
        }
        Row(Modifier.padding(top = LeggioSpacing.xs), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    author,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** "Continue reading" card, 280 dp wide: cover on the left; title, "42% · Ch. 7", progress and a tonal button. */
@Composable
fun ContinueReadingCard(
    bookId: String,
    title: String,
    author: String,
    image: ImageBitmap?,
    progress: Float,
    summary: String,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    progressModifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
) {
    Card(
        modifier.width(LeggioSpacing.continueCardWidth),
        shape = LeggioShapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(LeggioSpacing.sm), horizontalArrangement = Arrangement.spacedBy(LeggioSpacing.md)) {
            BookCover(bookId, title, author, image, Modifier.width(72.dp), imageModifier = coverModifier)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(LeggioSpacing.xs)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ReadingProgressBar(progress, progressModifier)
                Spacer(Modifier.weight(1f))
                FilledTonalButton(onClick = onContinue) {
                    Text(stringResource(R.string.continue_button), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@LightDarkPreview
@Composable
private fun BookCardPreview() =
    PreviewSurface {
        Row(Modifier.padding(LeggioSpacing.lg), horizontalArrangement = Arrangement.spacedBy(LeggioSpacing.coverGap)) {
            BookCard(
                "a",
                "Designing Data-Intensive Applications",
                "Martin Kleppmann",
                null,
                Modifier.width(104.dp),
                "PDF",
                progress = 0.42f,
            )
            BookCard("b", "Dracula", "Bram Stoker", null, Modifier.width(104.dp), "EPUB", finished = true)
            BookCard("c", "Emma", "Jane Austen", null, Modifier.width(104.dp), "EPUB")
        }
    }

@LightDarkPreview
@Composable
private fun ContinueReadingCardPreview() =
    PreviewSurface {
        ContinueReadingCard(
            bookId = "a",
            title = "Designing Data-Intensive Applications",
            author = "Martin Kleppmann",
            image = null,
            progress = 0.42f,
            summary = "42% · Ch. 7",
            onContinue = {},
            modifier = Modifier.padding(LeggioSpacing.lg),
        )
    }
