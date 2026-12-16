package app.leggio.test

import app.leggio.core.model.ServerStatus
import org.junit.Before
import org.junit.Test

class US505BatteryUiTest : T3UiTest() {
    private val advisor get() = T5Fakes.battery

    @Before
    fun openServer() {
        advisor.reset()
        fakeNetwork.set(listOf(wifiAddress))
        launch()
        waitForTag("library-screen")
        openServerScreen()
    }

    private fun stopServer() {
        fakeServer.setStatus(ServerStatus.STOPPED)
        waitForTag("server-start-button")
    }

    /** Scenario: Explain before asking */
    @Test
    fun explainBeforeAsking() {
        // Given I start the server for the first time
        clickTag("server-start-button")

        // Then I see a short explanation of why Leggio must be excluded from battery optimisation
        waitForTag("battery-explain-dialog")
        waitForTagText("battery-explain-dialog", "Keep Leggio running")
        // And a button that opens the system request
        waitForTag("battery-explain-button")
        clickTag("battery-explain-button")
        eventually("the system request was opened") { advisor.requestOpened == 1 }
        eventually("the dialog closed") { !tagExists("battery-explain-dialog") }
    }

    /** Scenario: Accepted */
    @Test
    fun accepted() {
        // Given the explanation is shown
        clickTag("server-start-button")
        waitForTag("battery-explain-dialog")

        // When I allow the exclusion in the system request
        clickTag("battery-explain-button")
        eventually("the system request was opened") { advisor.requestOpened == 1 }
        advisor.ignoring = true

        // Then the explanation is not shown again
        eventually("the server started") { fakeServer.status.value.running }
        stopServer()
        clickTag("server-start-button")
        eventually("the server started again") { fakeServer.status.value.running }
        compose.waitForIdle()
        Thread.sleep(1_500)
        assertNoTag("battery-explain-dialog")
        assertNoTag("battery-warning")
    }

    /** Scenario: Refused */
    @Test
    fun refused() {
        // Given I refused the exclusion
        clickTag("server-start-button")
        waitForTag("battery-explain-dialog")
        clickTag("battery-explain-button")
        eventually("the system request was opened") { advisor.requestOpened == 1 }
        check(!advisor.ignoring) { "the exclusion stays refused" }
        eventually("the server started") { fakeServer.status.value.running }

        // When I start the server again
        stopServer()
        clickTag("server-start-button")

        // Then I see the warning "Battery optimisation is on: the server may stop with the screen off"
        waitForTagText("battery-warning", "Battery optimisation is on: the server may stop with the screen off")
        // And a link to the system settings
        clickTag("battery-settings-link")
        eventually("the system settings were opened") { advisor.settingsOpened == 1 }
    }
}
