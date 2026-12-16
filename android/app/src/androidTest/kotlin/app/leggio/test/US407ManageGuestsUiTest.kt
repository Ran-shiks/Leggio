package app.leggio.test

import app.leggio.core.service.OWNER_PROFILE_ID
import org.junit.Test

class US407ManageGuestsUiTest : T4UiTest() {
    /** Scenario: The guest list */
    @Test
    fun theGuestList() {
        // Given "Marco" and "Giulia" are guests
        runningServer()
        val novels = seedShelf("Novels")
        val study = seedShelf("Study")
        seedGuest("guest-marco", "Marco", listOf(novels, study), canDownload = true, canUpload = true)
        seedGuestDevice("device-marco", "guest-marco", "Marco's laptop", container.clock.now() - HOUR)
        seedGuest("guest-giulia", "Giulia")

        // When I open "Guests" on the phone
        openGuestsScreen()

        // Then I see each guest with devices, shared shelves, permissions and last access
        waitForTag("guest-row-guest-marco")
        waitForTag("guest-row-guest-giulia")
        check(!tagExists("guests-empty")) { "\"guests-empty\" must not be shown when there are guests" }
        val marco = mergedText("guest-row-guest-marco")
        assertInOrder("Marco's row", marco, "Marco", "Marco's laptop", "Novels, Study", "Download, Upload", "Last access: ")
        check(!marco.contains("Last access: never")) { "Marco was seen an hour ago but his row shows: $marco" }
        val giulia = mergedText("guest-row-guest-giulia")
        assertInOrder("Giulia's row", giulia, "Giulia", "No shelves", "No download, no upload", "Last access: never")
    }

    /** Scenario: Promoting a guest to admin is possible only on the phone (the phone half; "no option in the browser" is @web) */
    @Test
    fun promotingAGuestToAdminOnThePhone() {
        // Given the device "Marco's laptop" belongs to the guest "Marco"
        runningServer()
        seedGuest("guest-marco", "Marco")
        seedGuestDevice("device-marco", "guest-marco", "Marco's laptop", container.clock.now() - HOUR)
        openGuestsScreen()
        waitForTag("guest-device-device-marco")

        // When I choose "Make admin" on the phone and confirm
        clickTag("guest-device-admin-device-marco")
        waitForTag("make-admin-confirm")
        waitForTag("make-admin-cancel")
        waitForText("Make admin?")
        clickTag("make-admin-confirm")

        // Then "Marco's laptop" belongs to the admin profile
        eventually("the device belongs to the admin profile") {
            container.data.deviceAccess
                .get("device-marco")
                ?.profileId == OWNER_PROFILE_ID
        }
        // And it appears on the devices screen with the role "Admin"
        device.pressBack()
        clickTag("devices-button")
        waitForTag("devices-screen")
        waitForTag("device-row-device-marco")
        waitForTagText("device-row-device-marco", "Marco's laptop")
        waitForTagText("device-row-device-marco", "Admin")
    }
}
