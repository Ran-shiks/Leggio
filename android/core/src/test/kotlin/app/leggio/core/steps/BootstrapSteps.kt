package app.leggio.core.steps

import app.leggio.core.support.World
import io.cucumber.datatable.DataTable
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse

class BootstrapSteps {
    @Given("Leggio has never been opened")
    fun leggioHasNeverBeenOpened() {
        assertEquals(emptyList<Any>(), World.profiles.list())
        assertEquals(emptyList<Any>(), World.devices.list())
    }

    @When("Leggio starts")
    fun leggioStarts() {
        World.acted = true
        World.bootstrap.start()
    }

    @Then("there is a profile {string} with role {string}")
    fun thereIsAProfile(
        id: String,
        role: String,
    ) {
        val profile = checkNotNull(World.profiles.get(id)) { "no profile $id" }
        assertEquals(role, profile.role.name.lowercase())
    }

    @Then("there is a device {string} that belongs to the profile {string}")
    fun thereIsADevice(
        id: String,
        profileId: String,
    ) {
        val device = checkNotNull(World.devices.get(id)) { "no device $id" }
        assertEquals(profileId, device.profileId)
    }

    @Then("there are no other profiles or devices")
    fun thereAreNoOthers() {
        assertEquals(listOf("owner"), World.profiles.list().map { it.id })
        assertEquals(listOf("local"), World.devices.list().map { it.id })
    }

    @Then("these settings have these values:")
    fun theseSettingsHaveTheseValues(table: DataTable) {
        table.asMaps().forEach { row ->
            assertEquals(row.getValue("value"), World.settings.get(row.getValue("key").orEmpty()), "setting ${row["key"]}")
        }
    }

    @Then("the profile {string} has a name for each of the colours {int} to {int}")
    fun theProfileHasColourNames(
        profileId: String,
        from: Int,
        to: Int,
    ) {
        (from..to).forEach {
            val name = World.colorLabels.get(profileId, it)
            assertFalse(name.isNullOrBlank(), "colour $it has no name")
        }
    }
}
