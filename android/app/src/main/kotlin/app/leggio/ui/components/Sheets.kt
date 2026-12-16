package app.leggio.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import app.leggio.ui.theme.LeggioShapes
import app.leggio.ui.theme.LeggioSpacing

/** Modal bottom sheet on `surfaceContainerHigh`, 28 dp top corners, drag handle visible. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeggioBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
        shape = LeggioShapes.sheetTop,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        content = { Column(Modifier.navigationBarsPadding(), content = content) },
    )
}

/** One action of a sheet: 24 dp icon and label; [destructive] draws it in `error`. */
@Composable
fun SheetAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    ListItem(
        headlineContent = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        modifier = modifier.clickable(onClick = onClick),
        leadingContent = { Icon(icon, contentDescription = null) },
        colors =
            ListItemDefaults.colors(
                containerColor = Color.Transparent,
                headlineColor = color,
                leadingIconColor = if (destructive) color else MaterialTheme.colorScheme.onSurfaceVariant,
            ),
    )
}

// A ModalBottomSheet cannot be shown in a preview; this draws the same surface with its actions.
@LightDarkPreview
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetPreview() =
    PreviewSurface {
        Surface(
            Modifier.fillMaxWidth().padding(top = LeggioSpacing.lg),
            shape = LeggioShapes.sheetTop,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(vertical = LeggioSpacing.lg)) {
                BottomSheetDefaults.DragHandle(Modifier.padding(bottom = LeggioSpacing.sm))
                SheetAction("Details and edit", Icons.Rounded.Info, {})
                SheetAction("Delete", Icons.Rounded.Delete, {}, destructive = true)
            }
        }
    }
