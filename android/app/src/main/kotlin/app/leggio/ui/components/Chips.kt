package app.leggio.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.leggio.ui.theme.LeggioShapes
import app.leggio.ui.theme.LeggioSpacing

/** Filter chip: 8 dp corners, `primaryContainer` with a check when selected. [dropdown] adds a "▾" arrow. */
@Composable
fun LeggioFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dropdown: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        shape = LeggioShapes.cover,
        leadingIcon = if (selected) ({ Icon(Icons.Rounded.Check, null) }) else null,
        trailingIcon = if (dropdown) ({ Icon(Icons.Rounded.KeyboardArrowDown, null) }) else null,
        colors =
            FilterChipDefaults.filterChipColors(
                selectedContainerColor = colors.primaryContainer,
                selectedLabelColor = colors.onPrimaryContainer,
                selectedLeadingIconColor = colors.onPrimaryContainer,
                labelColor = colors.onSurfaceVariant,
                iconColor = colors.onSurfaceVariant,
            ),
        border =
            FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = selected,
                borderColor = colors.outlineVariant,
                selectedBorderColor = colors.primaryContainer,
            ),
    )
}

/** A row of chips that scrolls horizontally, with the screen margin at both ends. */
@Composable
fun FilterChipRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(PaddingValues(horizontal = LeggioSpacing.screenMargin)),
        horizontalArrangement = Arrangement.spacedBy(LeggioSpacing.sm),
        content = content,
    )
}

@LightDarkPreview
@Composable
private fun ChipsPreview() =
    PreviewSurface {
        FilterChipRow(Modifier.padding(vertical = LeggioSpacing.sm)) {
            LeggioFilterChip("Shelf: All", selected = false, onClick = {}, dropdown = true)
            LeggioFilterChip("All", selected = true, onClick = {})
            LeggioFilterChip("Reading", selected = false, onClick = {})
            LeggioFilterChip("To read", selected = false, onClick = {})
        }
    }
