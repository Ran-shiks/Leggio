package app.leggio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.leggio.ui.theme.LeggioSpacing

private val ButtonMinHeight = LeggioSpacing.minTouch

/** The single filled button of a screen, for its main action. */
@Composable
fun LeggioButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(onClick, modifier.heightIn(min = ButtonMinHeight), enabled = enabled) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Tonal (`secondaryContainer`) button for secondary actions. */
@Composable
fun LeggioTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    FilledTonalButton(
        onClick,
        modifier.heightIn(min = ButtonMinHeight),
        enabled = enabled,
        colors =
            ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

/** Outlined button for alternatives. */
@Composable
fun LeggioOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick,
        modifier.heightIn(min = ButtonMinHeight),
        enabled = enabled,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

/** Destructive action ("Stop the server", "Delete"): outlined, text and border in `error`. */
@Composable
fun LeggioDestructiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick,
        modifier.heightIn(min = ButtonMinHeight),
        enabled = enabled,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

/** Text button: only in dialogs. */
@Composable
fun LeggioTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TextButton(onClick, modifier.heightIn(min = ButtonMinHeight), enabled = enabled) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Extended floating action button in `primaryContainer`, icon and label; with [expanded] false (while scrolling)
 * only the icon is shown, and [text] stays as its accessible description.
 */
@Composable
fun LeggioFab(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Rounded.Add,
    expanded: Boolean = true,
) {
    ExtendedFloatingActionButton(
        text = { Text(text, style = MaterialTheme.typography.labelLarge) },
        icon = { Icon(icon, contentDescription = null) },
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = text },
        expanded = expanded,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )
}

@LightDarkPreview
@Composable
private fun ButtonsPreview() =
    PreviewSurface {
        Column(Modifier.padding(LeggioSpacing.lg), verticalArrangement = Arrangement.spacedBy(LeggioSpacing.sm)) {
            LeggioButton("Start the server", {}, Modifier.fillMaxWidth())
            LeggioTonalButton("Continue", {}, Modifier.fillMaxWidth())
            LeggioOutlinedButton("Restore from file", {}, Modifier.fillMaxWidth())
            LeggioDestructiveButton("Stop the server", {}, Modifier.fillMaxWidth())
            LeggioTextButton("Cancel", {})
            LeggioButton("Disabled", {}, Modifier.fillMaxWidth(), enabled = false)
        }
    }

@LightDarkPreview
@Composable
private fun FabPreview() =
    PreviewSurface {
        Column(Modifier.padding(LeggioSpacing.lg), verticalArrangement = Arrangement.spacedBy(LeggioSpacing.sm)) {
            LeggioFab("Import", {})
            LeggioFab("Import", {}, expanded = false)
        }
    }
