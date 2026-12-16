package app.leggio.test

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Test

class US401GuestChoiceUiTest : T4UiTest() {
    /** Scenario: The approval request offers "Guest" */
    @Test
    fun theApprovalRequestOffersGuest() {
        // Given the server is running
        runningServer()
        launch()
        waitForTag("library-screen")

        // And a new browser sent the current code with the name "Marco"
        container.approvalInbox.requestArrived(laptopRequest().copy(label = "Marco"))

        // Then the request on the phone offers "Guest", "Admin" and "Reject"
        waitForTag("approval-dialog")
        waitForTagText("approval-label", "Marco")
        listOf("approval-guest" to "Guest", "approval-admin" to "Admin", "approval-reject" to "Reject").forEach { (tag, text) ->
            waitForTagText(tag, text)
            compose.onNodeWithTag(tag, useUnmergedTree = true).assertIsEnabled()
        }

        // And the notification offers the same three actions
        openNotifications()
        check(notificationShows("New device wants to enter")) { "no notification \"New device wants to enter\"" }
        check(notificationHasAction("Guest")) { "the notification has no \"Guest\" action" }
        check(notificationHasAction("Admin")) { "the notification has no \"Admin\" action" }
        check(notificationHasAction("Reject")) { "the notification has no \"Reject\" action" }
        closeNotifications()
    }
}
