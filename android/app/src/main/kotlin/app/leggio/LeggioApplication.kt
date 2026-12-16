package app.leggio

import android.app.Application
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class LeggioApplication : Application() {
    lateinit var container: AppContainer
        private set

    /** Completes when the first-start seed is done; the UI waits for it before reading the library. */
    val ready = CompletableDeferred<Unit>()

    override fun onCreate() {
        super.onCreate()
        container = containerFactory(this)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                container.bootstrap.start()
            } catch (e: android.database.sqlite.SQLiteConstraintException) {
                // the seed is idempotent; a concurrent run has already done the work
            } finally {
                ready.complete(Unit)
            }
        }
    }

    companion object {
        /** Instrumented tests replace this before the application starts (see the design notes). */
        @Volatile
        var containerFactory: (Application) -> AppContainer = { AppContainer(it) }
    }
}
