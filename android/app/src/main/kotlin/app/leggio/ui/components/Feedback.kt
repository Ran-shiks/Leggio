package app.leggio.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import app.leggio.ui.theme.LeggioShapes
import app.leggio.ui.theme.LeggioSpacing

/**
 * Snackbars at the bottom (put it in the `snackbarHost` slot of a `Scaffold`, so it sits above the bottom bar),
 * with an optional action such as "Undo" or "Details". [tag] is applied to each snackbar.
 */
@Composable
fun LeggioSnackbarHost(
    state: SnackbarHostState,
    modifier: Modifier = Modifier,
    tag: String? = null,
) {
    SnackbarHost(state, modifier) { data ->
        Snackbar(
            snackbarData = data,
            modifier = if (tag != null) Modifier.testTag(tag) else Modifier,
            shape = LeggioShapes.cover,
        )
    }
}

/** Centered empty state: 48 dp icon, title, one line of text and an optional filled button. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    actionModifier: Modifier = Modifier,
    messageModifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxSize().padding(LeggioSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(LeggioSpacing.sm, Alignment.CenterVertically),
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(LeggioSpacing.xxxl),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = messageModifier)
        if (message.isNotEmpty()) {
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null) {
            LeggioButton(actionLabel, onAction, actionModifier.padding(top = LeggioSpacing.sm))
        }
    }
}

@LightDarkPreview
@Composable
private fun EmptyStatePreview() =
    PreviewSurface {
        EmptyState(
            icon = Icons.AutoMirrored.Rounded.LibraryBooks,
            title = "Your library is empty",
            message = "Import an EPUB or PDF to start.",
            actionLabel = "Import",
        )
    }

@LightDarkPreview
@Composable
private fun SnackbarPreview() =
    PreviewSurface {
        Snackbar(Modifier.padding(LeggioSpacing.lg), shape = LeggioShapes.cover, action = { Text("Details") }) { Text("3 books imported") }
    }
