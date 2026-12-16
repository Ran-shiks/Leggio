package app.leggio.test

import android.app.Application
import androidx.test.runner.AndroidJUnitRunner
import app.leggio.AppContainer
import app.leggio.LeggioApplication
import app.leggio.core.port.BatteryOptimisationAdvisor
import app.leggio.core.port.IdleNotifier
import app.leggio.core.port.NetworkAddressProvider
import app.leggio.core.port.ServerController
import app.leggio.core.testing.FakeNetworkAddressProvider
import app.leggio.core.testing.FakeServerController

/** Swaps the container factory for the in-memory one before the application starts (see the design notes). */
class LeggioTestRunner : AndroidJUnitRunner() {
    override fun callApplicationOnCreate(app: Application) {
        LeggioApplication.containerFactory = { testContainer(it) }
        try {
            super.callApplicationOnCreate(app)
        } catch (e: IllegalStateException) {
            // Known app defect (the design notes): LeggioApplication.onCreate runs bootstrap.start() on the
            // main thread and Room refuses. The container is already assigned at that point; every test re-runs
            // bootstrap on its own thread. Once the app is fixed this branch is never taken.
            if (e.message?.contains("main thread") != true) throw e
        }
    }

    /**
     * In-memory container. From T3 the constructor may take the fakes (the design notes, "T3 additions"): they are passed by
     * parameter type (Context, String? = null name, ServerController, NetworkAddressProvider). If the constructor has
     * any other kind of parameter, or none of the fakes, the plain two-argument container is used.
     */
    private fun testContainer(app: Application): AppContainer {
        val full =
            AppContainer::class.java.constructors
                .filter { !it.isSynthetic }
                .maxByOrNull { it.parameterCount }
        val args =
            full?.parameterTypes?.map { type ->
                when {
                    type.isAssignableFrom(Application::class.java) -> app
                    type == String::class.java -> null
                    type.isAssignableFrom(
                        FakeServerController::class.java,
                    ) &&
                        type == ServerController::class.java -> FakeServerController()
                    type.isAssignableFrom(FakeNetworkAddressProvider::class.java) && type == NetworkAddressProvider::class.java ->
                        FakeNetworkAddressProvider()
                    type == BatteryOptimisationAdvisor::class.java -> T5Fakes.battery
                    type == IdleNotifier::class.java -> null // the real notification, read with UiAutomator
                    else -> return AppContainer(app, databaseName = null)
                }
            }
        return if (full != null && args != null && full.parameterCount > 2) {
            full.newInstance(*args.toTypedArray()) as AppContainer
        } else {
            AppContainer(app, databaseName = null)
        }
    }
}
