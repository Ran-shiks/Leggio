package app.leggio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.leggio.R
import app.leggio.ui.theme.HighlightColors
import app.leggio.ui.theme.LeggioShapes
import app.leggio.ui.theme.LeggioSpacing

/** A highlight color offered by the [SelectionBar]: the dot [color] and its [name] shown below it. */
class HighlightChoice(
    val color: Color,
    val name: String,
)

/** The five default highlight colors with their names. */
@Composable
fun defaultHighlightChoices(): List<HighlightChoice> {
    val names =
        listOf(
            R.string.highlight_yellow,
            R.string.highlight_green,
            R.string.highlight_blue,
            R.string.highlight_pink,
            R.string.highlight_orange,
        )
    return HighlightColors.zip(names) { color, name -> HighlightChoice(color, stringResource(name)) }
}

/**
 * The bar floating above selected text in the reader: five 32 dp dots with the color name below, then Note and Copy.
 */
@Composable
fun SelectionBar(
    choices: List<HighlightChoice>,
    onPick: (Int) -> Unit,
    onNote: () -> Unit,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier,
        shape = LeggioShapes.selectionBar,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 4.dp,
    ) {
        Row(
            Modifier.padding(horizontal = LeggioSpacing.sm, vertical = LeggioSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LeggioSpacing.xs),
        ) {
            choices.forEachIndexed { index, choice ->
                Column(
                    Modifier.clip(LeggioShapes.cover).clickable(role = Role.Button) { onPick(index) }.padding(LeggioSpacing.xs),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(LeggioSpacing.xxl).clip(CircleShape).background(choice.color))
                    Text(choice.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = onNote) {
                Icon(
                    Icons.Rounded.EditNote,
                    contentDescription = stringResource(R.string.selection_note),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onCopy) {
                Icon(
                    Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.selection_copy),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@LightDarkPreview
@Composable
private fun SelectionBarPreview() =
    PreviewSurface {
        SelectionBar(defaultHighlightChoices(), onPick = {}, onNote = {}, onCopy = {}, modifier = Modifier.padding(LeggioSpacing.lg))
    }
