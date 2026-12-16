package app.leggio.test

import app.leggio.core.port.BatteryOptimisationAdvisor

/** Battery advisor of the T5 UI tests: the test decides whether Leggio is excluded and counts the system screens opened. */
class FakeBatteryAdvisor : BatteryOptimisationAdvisor {
    @Volatile var ignoring = false

    @Volatile var requestOpened = 0

    @Volatile var settingsOpened = 0

    override fun isIgnoringOptimisations() = ignoring

    override fun openSystemRequest() {
        requestOpened++
    }

    override fun openSystemSettings() {
        settingsOpened++
    }

    fun reset() {
        ignoring = false
        requestOpened = 0
        settingsOpened = 0
    }
}

/** The fakes the test runner hands to the container (the design notes, "T5 additions"). The idle notifier is the real one. */
object T5Fakes {
    val battery = FakeBatteryAdvisor()
}
