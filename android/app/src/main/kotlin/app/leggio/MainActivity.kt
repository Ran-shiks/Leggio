package app.leggio

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.leggio.core.model.BookSource
import app.leggio.ui.ApprovalDialog
import app.leggio.ui.BackupReminderState
import app.leggio.ui.BackupScreen
import app.leggio.ui.BookDetailsScreen
import app.leggio.ui.DevicesScreen
import app.leggio.ui.GuestDetailScreen
import app.leggio.ui.GuestsScreen
import app.leggio.ui.LibraryScreen
import app.leggio.ui.LibraryViewModel
import app.leggio.ui.ReaderScreen
import app.leggio.ui.ServerScreen
import app.leggio.ui.ServerSettingsScreen
import app.leggio.ui.ShelvesScreen
import app.leggio.ui.Tab
import app.leggio.ui.theme.LeggioTheme

class MainActivity : ComponentActivity() {
    private val viewModel: LibraryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        BackupReminderState.dismissed = false
        setContent {
            LeggioTheme {
                val nav = rememberNavController()
                NavHost(nav, startDestination = "library") {
                    composable("library") {
                        val owner = LocalLifecycleOwner.current
                        DisposableEffect(owner) {
                            val observer =
                                LifecycleEventObserver { _, event ->
                                    if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
                                }
                            owner.lifecycle.addObserver(observer)
                            onDispose { owner.lifecycle.removeObserver(observer) }
                        }
                        LaunchedEffect(Unit) { viewModel.refresh() }
                        LibraryScreen(
                            viewModel,
                            onOpenBook = { bookId -> nav.navigate("reader/$bookId") },
                            onTab = { tab -> nav.goToTab(tab) },
                            onOpenBackup = { nav.navigate("backup") },
                        )
                    }
                    composable("shelves") { ShelvesScreen(viewModel) { tab -> nav.goToTab(tab) } }
                    composable("server") {
                        ServerScreen(
                            viewModel.container,
                            onSettings = { nav.navigate("server-settings") },
                            onDevices = { nav.navigate("devices") },
                            onGuests = { nav.navigate("guests") },
                            onBackup = { nav.navigate("backup") },
                            onTab = { tab -> nav.goToTab(tab) },
                        )
                    }
                    composable("server-settings") { ServerSettingsScreen(viewModel.container) { nav.popBackStack() } }
                    composable("backup") { BackupScreen(viewModel.container) { nav.popBackStack() } }
                    composable("guests") {
                        GuestsScreen(viewModel.container, onBack = { nav.popBackStack() }, onOpen = { id -> nav.navigate("guest/$id") })
                    }
                    composable("guest/{guestId}") { entry ->
                        GuestDetailScreen(entry.arguments?.getString("guestId").orEmpty(), viewModel.container) { nav.popBackStack() }
                    }
                    composable("book-details/{bookId}") { entry ->
                        BookDetailsScreen(entry.arguments?.getString("bookId").orEmpty(), viewModel) { nav.popBackStack() }
                    }
                    composable("devices") { DevicesScreen(viewModel.container) { nav.popBackStack() } }
                    composable("reader/{bookId}") { entry ->
                        ReaderScreen(entry.arguments?.getString("bookId").orEmpty(), viewModel.container) { nav.popBackStack() }
                    }
                }
                ApprovalDialog(viewModel.container)
            }
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** "Open with" and "Share": every file Uri of the intent is imported and its card highlighted. */
    private fun handleIntent(intent: Intent?) {
        val uris =
            when (intent?.action) {
                Intent.ACTION_VIEW -> listOfNotNull(intent.data)
                Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
                Intent.ACTION_SEND_MULTIPLE ->
                    IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                else -> emptyList()
            }
        viewModel.importUris(uris, BookSource.SHARE, highlight = true)
    }
}

private fun Tab.route() =
    when (this) {
        Tab.LIBRARY -> "library"
        Tab.SHELVES -> "shelves"
        Tab.SERVER -> "server"
    }

/** Switches to a tab; the library stays at the bottom of the back stack, so Back from another tab returns to it. */
private fun NavController.goToTab(tab: Tab) {
    if (tab == Tab.LIBRARY) {
        if (!popBackStack("library", inclusive = false)) navigate("library")
    } else {
        navigate(tab.route()) {
            popUpTo("library") { inclusive = false }
            launchSingleTop = true
        }
    }
}
