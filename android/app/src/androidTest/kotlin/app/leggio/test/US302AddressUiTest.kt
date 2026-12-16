package app.leggio.test

import app.leggio.core.testing.FakeServerController
import org.junit.Test

class US302AddressUiTest : T3UiTest() {
    /** Scenario: From home Wi-Fi to hotspot */
    @Test
    fun fromHomeWifiToHotspot() {
        // Given the server is running on the home Wi-Fi with the address "http://192.168.1.23:8080"
        fakeNetwork.set(listOf(wifiAddress))
        fakeServer.setStatus(runningStatus(wifiServerAddress()))
        launch()
        waitForTag("library-screen")
        openServerScreen()
        waitForTagText("server-address-wifi", wifiUrl)
        waitForQr("server-qr-wifi", wifiUrl)

        // When I turn off Wi-Fi and turn on the phone's hotspot
        fakeNetwork.set(listOf(hotspotAddress))
        fakeServer.setStatus(runningStatus(hotspotServerAddress()))

        // Then the address changes to the hotspot address of the phone
        waitForTagText("server-address-hotspot", hotspotUrl)
        waitForTagText("server-address-label-hotspot", "Hotspot")
        eventually("the Wi-Fi address disappears") { !tagExists("server-address-wifi") }
        // And the QR code changes with it
        waitForQr("server-qr-hotspot", hotspotUrl)
        eventually("the Wi-Fi QR code disappears") { !tagExists("server-qr-wifi") }
        // And the access code does not change
        waitForTagText("server-code", "481 902")
    }

    /** Scenario: Several networks at the same time */
    @Test
    fun severalNetworksAtTheSameTime() {
        // Given the phone is on Wi-Fi and is also sharing a hotspot
        fakeNetwork.set(listOf(wifiAddress, hotspotAddress))
        fakeServer.setStatus(runningStatus(wifiServerAddress(), hotspotServerAddress()))
        launch()
        waitForTag("library-screen")

        // When I look at the server screen
        openServerScreen()

        // Then I see one address for each network, each labelled "Wi-Fi" or "Hotspot"
        waitForTagText("server-address-wifi", wifiUrl)
        waitForTagText("server-address-label-wifi", "Wi-Fi")
        waitForTagText("server-address-hotspot", hotspotUrl)
        waitForTagText("server-address-label-hotspot", "Hotspot")
        waitForQr("server-qr-wifi", wifiUrl)
        waitForQr("server-qr-hotspot", hotspotUrl)
    }

    /** Scenario: No local network */
    @Test
    fun noLocalNetwork() {
        // Given the phone has neither Wi-Fi nor hotspot active
        fakeNetwork.set(emptyList())
        fakeServer.nextStartResult = FakeServerController.noNetwork()
        launch()
        waitForTag("library-screen")
        openServerScreen()

        // When I tap "Start server"
        clickTag("server-start-button")

        // Then I see the message "Connect to a Wi-Fi network or turn on the hotspot to share your books"
        waitForTagText("server-error", "Connect to a Wi-Fi network or turn on the hotspot to share your books")
        assertNoTag("server-address-wifi")
        assertNoTag("server-address-hotspot")
        assertNoTag("server-code")
    }
}
