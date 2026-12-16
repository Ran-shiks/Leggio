package app.leggio.test

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Test

class US304ApproveUiTest : T3UiTest() {
    /** Scenario: The request appears on the phone */
    @Test
    fun theRequestAppearsOnThePhone() {
        // Given the server is running
        fakeNetwork.set(listOf(wifiAddress))
        fakeServer.setStatus(runningStatus(wifiServerAddress()))
        launch()
        waitForTag("library-screen")

        // And a new browser "Laptop – Chrome on Windows" at 192.168.1.40 is waiting for approval
        container.approvalInbox.requestArrived(laptopRequest())

        // Then the phone shows a notification "New device wants to enter"
        openNotifications()
        check(notificationShows("New device wants to enter")) { "no notification \"New device wants to enter\"" }
        check(notificationShows("Laptop – Chrome on Windows (192.168.1.40)")) { "the notification does not name the device and address" }
        check(notificationHasAction("Admin")) { "the notification has no \"Admin\" action" }
        check(notificationHasAction("Reject")) { "the notification has no \"Reject\" action" }
        closeNotifications()

        // And the request shows "Laptop – Chrome on Windows" and "192.168.1.40"
        waitForTag("approval-dialog")
        waitForTagText("approval-dialog", "New device wants to enter")
        waitForTagText("approval-label", "Laptop – Chrome on Windows")
        waitForTagText("approval-address", "192.168.1.40")
        // And the request offers "Admin" and "Reject" ("Guest" is visible but disabled until T4)
        compose.onNodeWithTag("approval-admin", useUnmergedTree = true).assertIsEnabled()
        compose.onNodeWithTag("approval-reject", useUnmergedTree = true).assertIsEnabled()
        waitForTagText("approval-admin", "Admin")
        waitForTagText("approval-reject", "Reject")
        waitForTagText("approval-guest", "Guest")
        assertGuestEnabled()
    }
}
