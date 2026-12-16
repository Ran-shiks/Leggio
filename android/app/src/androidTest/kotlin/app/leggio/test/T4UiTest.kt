package app.leggio.test

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onNodeWithTag
import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Outcome
import app.leggio.core.model.Profile
import app.leggio.core.model.Role
import app.leggio.core.model.Shelf

/** Base class of the T4 UI tests: seeds guests through the container (the design notes, "T4 additions") and opens the Guests screen. */
abstract class T4UiTest : T3UiTest() {
    protected fun runningServer() {
        fakeNetwork.set(listOf(wifiAddress))
        fakeServer.setStatus(runningStatus(wifiServerAddress()))
    }

    protected fun seedShelf(name: String): Shelf = (container.shelves.create(name) as Outcome.Ok).value

    protected fun seedGuest(
        id: String,
        name: String,
        shelves: List<Shelf> = emptyList(),
        canDownload: Boolean = false,
        canUpload: Boolean = false,
    ): Profile {
        val profile = Profile(id, name, Role.GUEST, canDownload, canUpload, container.clock.now())
        container.data.profiles.insert(profile)
        container.data.guestStore.setShelves(id, shelves.map { it.id })
        return profile
    }

    protected fun seedGuestDevice(
        id: String,
        profileId: String,
        label: String,
        lastSeenAt: Long?,
    ) {
        val now = container.clock.now()
        container.data.deviceAccess.insert(
            Device(id, profileId, label, "0".repeat(64), DeviceStatus.APPROVED, null, now - DAY, now - DAY, lastSeenAt),
        )
    }

    protected fun openGuestsScreen() {
        launch()
        waitForTag("library-screen")
        openServerScreen()
        clickTag("guests-button")
        waitForTag("guests-screen")
    }

    /** The merged text of the node tagged [tag], in on-screen order, joined with a separator. */
    protected fun mergedText(tag: String): String =
        compose
            .onNodeWithTag(tag, useUnmergedTree = false)
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.Text)
            .orEmpty()
            .joinToString(" | ") { it.text }

    /** Asserts that every part appears in [text], in the order given. */
    protected fun assertInOrder(
        what: String,
        text: String,
        vararg parts: String,
    ) {
        var from = 0
        parts.forEach { part ->
            val at = text.indexOf(part, from)
            check(at >= 0) { "$what must show \"$part\" (after the previous parts) but shows: $text" }
            from = at + part.length
        }
    }

    protected companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
    }
}
