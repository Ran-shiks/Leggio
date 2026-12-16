package app.leggio.test

import android.Manifest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import app.leggio.core.model.ApprovalRequest
import app.leggio.core.model.ApprovalStatus
import app.leggio.core.model.NetworkAddress
import app.leggio.core.model.NetworkKind
import app.leggio.core.model.ServerAddress
import app.leggio.core.model.ServerStatus
import app.leggio.core.testing.FakeNetworkAddressProvider
import app.leggio.core.testing.FakeServerController
import kotlinx.coroutines.flow.StateFlow
import org.junit.Before
import java.util.regex.Pattern

/** Base class of the T3 UI tests: fakes for the server and the networks, the server screen, notifications, approvals. */
abstract class T3UiTest : LeggioUiTest() {
    protected val fakeServer: FakeServerController
        get() =
            container.serverController as? FakeServerController
                ?: throw AssertionError(
                    "container.serverController is not a FakeServerController: the test container must use the fakes (the design notes, T3)",
                )

    protected val fakeNetwork: FakeNetworkAddressProvider
        get() =
            container.networkAddresses as? FakeNetworkAddressProvider
                ?: throw AssertionError("container.networkAddresses is not a FakeNetworkAddressProvider (the design notes, T3)")

    @Before
    fun resetT3() {
        runCatching {
            instrumentation.uiAutomation.grantRuntimePermission(PACKAGE, Manifest.permission.POST_NOTIFICATIONS)
        }.getOrNull()
        fakeServer.setStatus(ServerStatus.STOPPED)
        fakeServer.nextStartResult = null
        fakeNetwork.set(emptyList())
        closePendingApprovals()
    }

    @Suppress("UNCHECKED_CAST")
    private fun closePendingApprovals() {
        val inbox = container.approvalInbox
        val pending = inbox.javaClass.getMethod("getPending").invoke(inbox) as StateFlow<List<ApprovalRequest>>
        pending.value.forEach { inbox.requestClosed(it.id) }
    }

    // ---- states and networks ------------------------------------------------------------------------------------

    protected val wifiAddress = NetworkAddress("192.168.1.23", NetworkKind.WIFI, "wlan0")
    protected val hotspotAddress = NetworkAddress("192.168.43.1", NetworkKind.HOTSPOT, "ap0")
    protected val wifiUrl = "http://192.168.1.23:8080"
    protected val hotspotUrl = "http://192.168.43.1:8080"

    protected fun runningStatus(
        vararg addresses: ServerAddress,
        code: String = "481902",
        startedAt: Long = container.clock.now(),
    ) = ServerStatus(true, 8080, addresses.toList(), code, startedAt)

    protected fun wifiServerAddress() = ServerAddress(wifiUrl, NetworkKind.WIFI)

    protected fun hotspotServerAddress() = ServerAddress(hotspotUrl, NetworkKind.HOTSPOT)

    protected fun openServerScreen() {
        clickTag("server-button")
        waitForTag("server-screen")
    }

    // ---- compose helpers ------------------------------------------------------------------------------------------

    /** True when a node with [text] is the node tagged [tag] or inside it. */
    protected fun tagShowsText(
        tag: String,
        text: String,
    ) = compose
        .onAllNodes(hasText(text) and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .isNotEmpty()

    protected fun waitForTagText(
        tag: String,
        text: String,
    ) = try {
        compose.waitUntil(15_000) { tagShowsText(tag, text) }
    } catch (e: Throwable) {
        throw AssertionError("Expected \"$tag\" to show \"$text\"", e)
    }

    protected fun waitForQr(
        tag: String,
        url: String,
    ) = try {
        compose.waitUntil(15_000) {
            compose
                .onAllNodes(hasTestTag(tag) and hasContentDescription("QR code for $url"), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    } catch (e: Throwable) {
        throw AssertionError("Expected \"$tag\" with the description \"QR code for $url\"", e)
    }

    protected fun assertNoTag(tag: String) = check(!tagExists(tag)) { "\"$tag\" must not be shown" }

    protected fun assertGuestEnabled() = compose.onNodeWithTag("approval-guest", useUnmergedTree = true).assertIsEnabled()

    // ---- notifications (UiAutomator) ------------------------------------------------------------------------------

    protected fun openNotifications() {
        device.openNotification()
    }

    protected fun closeNotifications() {
        device.pressBack()
    }

    protected fun notificationShows(text: String): Boolean = device.wait(Until.hasObject(By.text(text)), NOTIFICATION_WAIT_MS)

    /** Action buttons may be drawn in capitals on some Android versions. */
    protected fun notificationHasAction(label: String): Boolean =
        device.wait(Until.hasObject(By.text(Pattern.compile("(?i)${Pattern.quote(label)}"))), NOTIFICATION_WAIT_MS)

    // ---- approvals ------------------------------------------------------------------------------------------------

    protected fun laptopRequest(): ApprovalRequest {
        val now = container.clock.now()
        return ApprovalRequest(
            id = "request-laptop",
            deviceId = "device-laptop",
            label = "Laptop – Chrome on Windows",
            remoteAddress = "192.168.1.40",
            createdAt = now,
            expiresAt = now + ApprovalRequest.LIFETIME_MS,
            status = ApprovalStatus.PENDING,
        )
    }

    private companion object {
        const val NOTIFICATION_WAIT_MS = 8_000L
    }
}
