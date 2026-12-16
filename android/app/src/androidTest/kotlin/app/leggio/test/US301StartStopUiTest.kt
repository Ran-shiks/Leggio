package app.leggio.test

import app.leggio.core.model.Outcome
import app.leggio.core.testing.FakeServerController
import org.junit.Test

class US301StartStopUiTest : T3UiTest() {
    /** Scenario: Start the server */
    @Test
    fun startTheServer() {
        // Given the phone is connected to a Wi-Fi network
        fakeNetwork.set(listOf(wifiAddress))
        fakeServer.nextStartResult = Outcome.Ok(FakeServerController.wifiRunning(startedAt = container.clock.now()))
        launch()
        waitForTag("library-screen")
        openServerScreen()

        // When I tap "Start server"
        clickTag("server-start-button")

        // Then I see the address, for example "http://192.168.1.23:8080"
        waitForTagText("server-address-wifi", wifiUrl)
        // And I see a QR code for the address
        waitForQr("server-qr-wifi", wifiUrl)
        // And I see a 6-digit access code
        waitForTagText("server-code", "481 902")
        check(fakeServer.startCalls == 1) { "tapping Start must call serverController.start() once, was ${fakeServer.startCalls}" }
        // And a persistent notification "Server running" with a "Stop" button is shown
        openNotifications()
        check(notificationShows("Server running")) { "no notification \"Server running\"" }
        check(notificationHasAction("Stop")) { "the notification has no \"Stop\" action" }
        closeNotifications()
    }

    /** Scenario: The notification shows how long the server has been running */
    @Test
    fun theNotificationShowsHowLongTheServerHasBeenRunning() {
        // Given the server has been running for 25 minutes
        val startedAt = container.clock.now() - 25 * 60_000L
        fakeServer.setStatus(runningStatus(wifiServerAddress(), startedAt = startedAt))
        launch()
        waitForTag("library-screen")

        // Then the notification shows "Running for 25 min"
        openNotifications()
        check(notificationShows("Running for 25 min")) { "the notification does not show \"Running for 25 min\"" }
        closeNotifications()
    }

    /** Scenario: The port is busy */
    @Test
    fun thePortIsBusy() {
        // Given another app is using port 8080
        fakeNetwork.set(listOf(wifiAddress))
        fakeServer.nextStartResult = FakeServerController.portBusy(8080)
        launch()
        waitForTag("library-screen")
        openServerScreen()

        // When I tap "Start server"
        clickTag("server-start-button")

        // Then I see the message "Port 8080 is busy. Choose another port in the server settings."
        waitForTagText("server-error", "Port 8080 is busy. Choose another port in the server settings.")
        // And the server is not running
        check(!fakeServer.status.value.running) { "the server must not be running" }
        assertNoTag("server-address-wifi")
        assertNoTag("server-code")
        check(tagExists("server-start-button")) { "Start must stay available" }
    }
}
