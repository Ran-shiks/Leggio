package app.leggio.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.leggio.ui.theme.LeggioSpacing

/**
 * List row: icon at the left, title, optional summary line and an arrow at the right (a custom [trailing] replaces
 * the arrow). At least 56 dp high. Pass [contentColor] for a destructive row.
 */
@Composable
fun LeggioListItem(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    summary: String? = null,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    trailing: (@Composable () -> Unit)? = {
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    },
) {
    ListItem(
        headlineContent = { Text(title, style = MaterialTheme.typography.bodyLarge) },
        modifier = modifier.heightIn(min = LeggioSpacing.xxxl + LeggioSpacing.sm).clickable(onClick = onClick),
        supportingContent =
            summary?.let { { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        leadingContent = icon?.let { { Icon(it, contentDescription = null) } },
        trailingContent = trailing,
        colors =
            ListItemDefaults.colors(
                containerColor = Color.Transparent,
                headlineColor = contentColor,
                leadingIconColor =
                    if (contentColor ==
                        MaterialTheme.colorScheme.onSurface
                    ) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        contentColor
                    },
            ),
    )
}

/** Group heading: `labelMedium` in `primary`, 24 dp above and 8 dp below. */
@Composable
fun GroupHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier =
            modifier
                .padding(start = LeggioSpacing.lg, end = LeggioSpacing.lg, top = LeggioSpacing.xl, bottom = LeggioSpacing.sm)
                .semantics { heading() },
    )
}

@LightDarkPreview
@Composable
private fun ListPreview() =
    PreviewSurface {
        Column {
            GroupHeader("Management")
            LeggioListItem("Guests", {}, icon = Icons.Rounded.Group, summary = "3 guests")
            LeggioListItem("Server settings", {}, icon = Icons.Rounded.Settings, summary = "Port 8080 · stops after 30 min")
        }
    }
