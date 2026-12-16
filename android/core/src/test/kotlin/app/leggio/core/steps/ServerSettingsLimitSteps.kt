package app.leggio.core.steps

import app.leggio.core.MessageCatalog
import app.leggio.core.model.Outcome
import app.leggio.core.model.ServerSettings
import app.leggio.core.service.ServerSettingsService
import app.leggio.core.support.FakeServerSettings
import app.leggio.core.support.World
import io.cucumber.java.Before
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals

/** US-3.14 (domain): the error texts come from the message catalog, in English and in Italian. */
class ServerSettingsLimitSteps {
    private lateinit var repository: FakeServerSettings
    private lateinit var service: ServerSettingsService
    private lateinit var before: ServerSettings
    private var outcome: Outcome<ServerSettings>? = null
    private var settingKey = ""

    @Before
    fun freshSettings() {
        repository = FakeServerSettings()
        service = ServerSettingsService(repository)
        before = repository.get()
        outcome = null
    }

    @When("I set {string} to {int}")
    fun iSetTo(
        key: String,
        value: Int,
    ) {
        settingKey = key
        outcome = service.set(key, value)
    }

    @Then("I see the error {string}")
    fun iSeeTheError(expected: String) {
        val failed = outcome as? Outcome.Failed ?: error("the value was accepted: $outcome")
        assertEquals(KEYS.getValue(settingKey), failed.message.key)
        assertEquals(expected, World.text(failed.message))
        val italian = MessageCatalog.load("it").format(failed.message)
        assertNotEquals(failed.message.key, italian, "no Italian text for ${failed.message.key}")
        assertNotEquals(expected, italian, "the Italian text is the English one")
    }

    @Then("the setting keeps its previous value")
    fun theSettingKeepsItsPreviousValue() = assertEquals(before, repository.get())

    private companion object {
        val KEYS =
            mapOf(
                "server.port" to "server.settings.error.port",
                "server.idle_timeout_min" to "server.settings.error.idle_timeout",
                "server.max_clients" to "server.settings.error.max_clients",
                "server.max_upload_mb" to "server.settings.error.max_upload",
                "backup.reminder_days" to "server.settings.error.reminder_days",
            )
    }
}
