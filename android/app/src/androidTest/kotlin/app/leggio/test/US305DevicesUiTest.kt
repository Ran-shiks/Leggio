package app.leggio.test

import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.service.OWNER_PROFILE_ID
import org.junit.Test

class US305DevicesUiTest : T3UiTest() {
    /** Scenario: The device list on the phone */
    @Test
    fun theDeviceListOnThePhone() {
        // Given the server is running
        fakeNetwork.set(listOf(wifiAddress))
        fakeServer.setStatus(runningStatus(wifiServerAddress()))
        // And the devices "Laptop" and "Office PC" are approved as admin
        val now = container.clock.now()
        val devices = listOf("Laptop" to "device-laptop", "Office PC" to "device-office")
        devices.forEach { (label, id) ->
            container.data.devices.insert(
                Device(id, OWNER_PROFILE_ID, label, "0".repeat(64), DeviceStatus.APPROVED, null, now - DAY, now - DAY, now - HOUR),
            )
        }
        launch()
        waitForTag("library-screen")

        // When I open "Devices" on the phone
        openServerScreen()
        clickTag("devices-button")
        waitForTag("devices-screen")

        // Then I see "Laptop" and "Office PC" with role, last access and whether they are connected now
        devices.forEach { (label, id) ->
            waitForTag("device-row-$id")
            waitForTagText("device-row-$id", label)
            waitForTagText("device-row-$id", "Admin")
            waitForTagText("device-row-$id", "Not connected")
        }
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
    }
}
