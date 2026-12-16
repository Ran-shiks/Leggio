package app.leggio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import app.leggio.AppContainer
import app.leggio.ui.components.LeggioBottomBar
import app.leggio.ui.components.leggioBottomBarItems

/** The three main tabs of the app, in bottom bar order. */
enum class Tab { LIBRARY, SHELVES, SERVER }

/** The bottom bar of the three tab screens; the Server tab shows a green dot while the server is running. */
@Composable
fun AppBottomBar(
    selected: Tab,
    container: AppContainer,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val status by container.serverController.status.collectAsState()
    LeggioBottomBar(
        leggioBottomBarItems(serverRunning = status.running),
        selectedIndex = selected.ordinal,
        onSelect = { onSelect(Tab.entries[it]) },
        modifier = modifier,
    )
}
