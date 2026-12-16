package app.leggio.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.leggio.ui.theme.CoverPlaceholderTitle
import app.leggio.ui.theme.CoverPlaceholderTones
import app.leggio.ui.theme.LeggioShapes
import app.leggio.ui.theme.LeggioSpacing
import app.leggio.ui.theme.LightOnSurface
import app.leggio.ui.theme.LightOnSurfaceVariant

/**
 * A book cover: always 2:3, 8 dp corners, 1 dp `outlineVariant` border, image cropped at the center.
 * Without an [image] it shows a [CoverPlaceholder]. [format] ("EPUB" or "PDF") is the label at the bottom left.
 */
@Composable
fun BookCover(
    bookId: String,
    title: String,
    author: String,
    image: ImageBitmap?,
    modifier: Modifier = Modifier,
    format: String? = null,
    imageModifier: Modifier = Modifier,
) {
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .clip(LeggioShapes.cover)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, LeggioShapes.cover),
    ) {
        if (image != null) {
            Image(image, contentDescription = null, modifier = imageModifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            CoverPlaceholder(bookId, title, author, imageModifier)
        }
        if (format != null) {
            Text(
                format,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier =
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(LeggioSpacing.xs)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f), LeggioShapes.label)
                        .padding(horizontal = LeggioSpacing.xs, vertical = 2.dp),
            )
        }
    }
}

/**
 * Stand-in for a missing or blank cover: one of six warm tones chosen from the book id, with title and author.
 * The tones are light in both themes, so the text uses the light-theme ink colors.
 */
@Composable
fun CoverPlaceholder(
    bookId: String,
    title: String,
    author: String,
    modifier: Modifier = Modifier,
) {
    val tone = CoverPlaceholderTones[Math.floorMod(bookId.hashCode(), CoverPlaceholderTones.size)]
    Column(
        modifier.fillMaxSize().background(tone).padding(LeggioSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Text(
            title,
            style = CoverPlaceholderTitle,
            color = LightOnSurface,
            textAlign = TextAlign.Center,
            maxLines = 5,
            overflow = TextOverflow.Ellipsis,
        )
        if (author.isNotEmpty()) {
            Text(
                author,
                style = MaterialTheme.typography.bodySmall,
                color = LightOnSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = LeggioSpacing.xs),
            )
        }
    }
}

@LightDarkPreview
@Composable
private fun CoverPreview() =
    PreviewSurface {
        androidx.compose.foundation.layout.Row(Modifier.padding(LeggioSpacing.lg)) {
            BookCover("a", "Dracula", "Bram Stoker", null, Modifier.width(104.dp), format = "EPUB")
            androidx.compose.foundation.layout
                .Spacer(Modifier.width(LeggioSpacing.coverGap))
            BookCover("b", "Designing Data-Intensive Applications", "Martin Kleppmann", null, Modifier.width(104.dp), format = "PDF")
        }
    }
