package app.leggio.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.leggio.R
import app.leggio.ui.theme.extraColors

/** One tab of the bottom bar; [showDot] draws the green "running" dot on the icon. */
class BottomBarItem(
    val label: String,
    val icon: ImageVector,
    val tag: String,
    val showDot: Boolean = false,
)

/** Material 3 navigation bar on `surfaceContainerLow`; the active item has a `primaryContainer` indicator. */
@Composable
fun LeggioBottomBar(
    items: List<BottomBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    NavigationBar(modifier = modifier, containerColor = colors.surfaceContainerLow) {
        items.forEachIndexed { index, item ->
            NavigationBarItem(
                selected = index == selectedIndex,
                onClick = { onSelect(index) },
                modifier = Modifier.testTag(item.tag),
                icon = {
                    BadgedBox(
                        badge = {
                            if (item.showDot) {
                                Badge(
                                    modifier = Modifier.size(8.dp).testTag("${item.tag}-dot"),
                                    containerColor = MaterialTheme.extraColors.success,
                                )
                            }
                        },
                    ) { Icon(item.icon, contentDescription = null) }
                },
                label = { Text(item.label, style = MaterialTheme.typography.labelMedium) },
                colors =
                    NavigationBarItemDefaults.colors(
                        selectedIconColor = colors.onPrimaryContainer,
                        selectedTextColor = colors.onSurface,
                        indicatorColor = colors.primaryContainer,
                        unselectedIconColor = colors.onSurfaceVariant,
                        unselectedTextColor = colors.onSurfaceVariant,
                    ),
            )
        }
    }
}

/** The three tabs of the app: Library, Shelves, Server. */
@Composable
fun leggioBottomBarItems(serverRunning: Boolean): List<BottomBarItem> =
    listOf(
        BottomBarItem(stringResource(R.string.nav_library), Icons.AutoMirrored.Rounded.LibraryBooks, "nav-library"),
        BottomBarItem(stringResource(R.string.nav_shelves), Icons.Rounded.CollectionsBookmark, "nav-shelves"),
        BottomBarItem(stringResource(R.string.nav_server), Icons.Rounded.Wifi, "server-button", showDot = serverRunning),
    )

@LightDarkPreview
@Composable
private fun BottomBarPreview() =
    PreviewSurface { LeggioBottomBar(leggioBottomBarItems(serverRunning = true), selectedIndex = 0, onSelect = {}) }
