package app.leggio.test

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import app.leggio.core.service.IdleState
import org.junit.Test
import java.util.regex.Pattern

class US503IdleUiTest : T3UiTest() {
    /** Scenario: Keep it running from the warning */
    @Test
    fun keepItRunningFromTheWarning() {
        // Given the server is running and the idle timeout is about to expire
        fakeNetwork.set(listOf(wifiAddress))
        fakeServer.setStatus(runningStatus(wifiServerAddress()))
        val serverSettings = container.data.serverSettings
        val original = serverSettings.get()
        serverSettings.put(original.copy(idleTimeoutMin = 1))
        launch()
        waitForTag("library-screen")
        container.idle.touch()
        val before = container.idle.lastActivityAt()
        check(container.idle.check() != IdleState.Active) { "with 1 minute left the warning must be active" }

        // And the notification shows "The server will stop in 2 minutes"
        openNotifications()
        check(notificationShows("The server will stop in 2 minutes")) { "the notification does not show the idle warning" }
        check(notificationHasAction("Keep running")) { "the notification has no \"Keep running\" action" }

        // When I tap "Keep running"
        Thread.sleep(50)
        device.findObject(By.text(Pattern.compile("(?i)Keep running"))).click()

        // Then the idle time starts again from zero
        eventually("the idle clock restarted") { container.idle.lastActivityAt() > before }
        serverSettings.put(original.copy(idleTimeoutMin = 30))
        check(container.idle.check() == IdleState.Active) { "after Keep running the server is active again" }
        openNotifications()
        check(!device.wait(Until.hasObject(By.text("The server will stop in 2 minutes")), 2_000)) {
            "the warning must disappear from the notification"
        }
        closeNotifications()
    }
}
