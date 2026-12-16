package app.leggio.core.steps

import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Outcome
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.core.support.World
import app.leggio.core.support.WorldT2
import io.cucumber.datatable.DataTable
import io.cucumber.java.Before
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

/** Steps of stage T2 (domain): colour names, Markdown export, device settings, deletion impact. */
class AnnotationSteps {
    // Runs after CommonSteps.freshWorld (default order 10000), which rebuilds World.
    @Before(order = 20000)
    fun freshWorldT2() {
        WorldT2.reset()
    }

    // ---- US-2.02

    @Given("Leggio has just been installed")
    fun leggioHasJustBeenInstalled() {
        World.bootstrap.start()
    }

    @When("I rename colour {int} to {string}")
    fun iRenameColour(
        color: Int,
        name: String,
    ) {
        World.acted = true
        World.bootstrap.start() // the app always starts before the admin can rename anything
        World.messages =
            when (val outcome = WorldT2.colorService.rename(color, name)) {
                is Outcome.Ok -> emptyList()
                is Outcome.Failed -> listOf(outcome.message)
            }
    }

    @Then("the colour names are:")
    fun theColourNamesAre(table: DataTable) {
        val names = WorldT2.colorService.names()
        table.asMaps().forEach { row ->
            assertEquals(row.getValue("name"), names[row.getValue("colour").orEmpty().toInt()], "colour ${row["colour"]}")
        }
    }

    @Then("the name of colour {int} is {string}")
    fun theNameOfColourIs(
        color: Int,
        name: String,
    ) {
        assertEquals(name, WorldT2.colorService.names()[color])
    }

    // ---- US-2.06

    @Given("{string} by {string} has these annotations:")
    fun hasTheseAnnotations(
        title: String,
        author: String,
        table: DataTable,
    ) {
        val book = World.seedBook(title, author)
        table.asMaps().forEach { row ->
            val type = row.getValue("type").orEmpty()
            val position =
                row
                    .getValue("position")
                    .orEmpty()
                    .removeSuffix("%")
                    .toDouble() / 100.0
            val chapter = row["chapter"]?.ifBlank { null }
            val quote = row["quote"]?.ifBlank { null }
            val note = row["note"]?.ifBlank { null }
            val color = row["colour"]?.ifBlank { null }?.toInt()
            val colorName = row["colour name"]?.ifBlank { null }
            if (color != null && colorName != null) World.colorLabels.put(OWNER_PROFILE_ID, color, colorName)
            when (type) {
                "highlight" ->
                    WorldT2.annotation(
                        book,
                        AnnotationKind.HIGHLIGHT,
                        WorldT2.epubLocator("range", position, chapter, quote),
                        color = color,
                        quote = quote,
                        note = note,
                    )
                "bookmark" ->
                    WorldT2.annotation(book, AnnotationKind.BOOKMARK, WorldT2.epubLocator("position", position, chapter, null))
                else -> error("unknown annotation type $type")
            }
        }
    }

    @Given("{string} has a highlight on page {int} with the quote {string}")
    fun hasAHighlightOnPage(
        title: String,
        page: Int,
        quote: String,
    ) {
        val book = WorldT2.asPdf(World.seedBook(title))
        World.colorLabels.put(OWNER_PROFILE_ID, 1, "Yellow")
        WorldT2.annotation(book, AnnotationKind.HIGHLIGHT, WorldT2.pdfLocator(page, quote), color = 1, quote = quote)
    }

    @Given("{string} has a deleted highlight {string}")
    fun hasADeletedHighlight(
        title: String,
        quote: String,
    ) {
        val book = World.ensureBook(title)
        World.colorLabels.put(OWNER_PROFILE_ID, 1, "Yellow")
        WorldT2.annotation(
            book,
            AnnotationKind.HIGHLIGHT,
            WorldT2.epubLocator("range", 0.2, "Chapter 1", quote),
            color = 1,
            quote = quote,
            deleted = true,
        )
    }

    @When("I export the annotations of {string}")
    fun iExportTheAnnotationsOf(title: String) {
        World.acted = true
        WorldT2.export = WorldT2.exporter.export(World.book(title).id)
    }

    @Then("the export is:")
    fun theExportIs(expected: String) {
        assertEquals(expected.trimEnd('\n'), exported().content.trimEnd('\n'))
    }

    @Then("the export contains {string}")
    fun theExportContains(text: String) {
        assertTrue(text in exported().content, "export does not contain \"$text\":\n${exported().content}")
    }

    @Then("the export does not contain {string}")
    fun theExportDoesNotContain(text: String) {
        assertFalse(text in exported().content, "export contains \"$text\":\n${exported().content}")
    }

    private fun exported() = checkNotNull(WorldT2.export) { "nothing was exported" }

    // ---- US-2.09

    @Given("the device {string} has the theme {string}")
    fun theDeviceHasTheTheme(
        deviceId: String,
        theme: String,
    ) {
        World.bootstrap.start()
        WorldT2.settingsService.save(deviceId, themeJson(theme))
    }

    @When("another device of the admin sets the theme {string}")
    fun anotherDeviceSetsTheTheme(theme: String) {
        World.acted = true
        World.bootstrap.start()
        val now = World.clock.now()
        World.devices.insert(Device("phone-2", OWNER_PROFILE_ID, "Tablet", null, DeviceStatus.APPROVED, null, now, now, null))
        WorldT2.settingsService.save("phone-2", themeJson(theme))
    }

    @Then("the device {string} still has the theme {string}")
    fun theDeviceStillHasTheTheme(
        deviceId: String,
        theme: String,
    ) {
        val json = checkNotNull(WorldT2.settingsService.get(deviceId)) { "device $deviceId has no settings" }
        assertEquals(
            theme,
            Json
                .parseToJsonElement(json)
                .jsonObject
                .getValue("theme")
                .jsonPrimitive.content,
        )
    }

    private fun themeJson(theme: String) = """{"theme":"$theme"}"""

    // ---- US-2.10

    // Assumption: "34 highlights and 12 notes" = 34 highlights, 12 of which carry a note (a note is a field of a highlight).
    @Given("{string} has {int} highlights and {int} notes of the admin")
    fun hasHighlightsAndNotes(
        title: String,
        highlights: Int,
        notes: Int,
    ) {
        val book = World.ensureBook(title)
        repeat(highlights) { i ->
            WorldT2.annotation(
                book,
                AnnotationKind.HIGHLIGHT,
                WorldT2.epubLocator("range", 0.01 * (i % 100), "Chapter ${i + 1}", "quote $i"),
                color = 1 + i % 5,
                quote = "quote $i",
                note = if (i < notes) "note $i" else null,
            )
        }
        // Must not be counted: a bookmark and a deleted highlight.
        WorldT2.annotation(book, AnnotationKind.BOOKMARK, WorldT2.epubLocator("position", 0.5, "Chapter 1", null))
        WorldT2.annotation(
            book,
            AnnotationKind.HIGHLIGHT,
            WorldT2.epubLocator("range", 0.5, "Chapter 1", "gone"),
            color = 1,
            quote = "gone",
            note = "gone",
            deleted = true,
        )
    }

    @When("I ask what deleting {string} would remove")
    fun iAskWhatDeletingWouldRemove(title: String) {
        World.acted = true
        WorldT2.impact = WorldT2.annotationService.deletionImpact(World.book(title).id)
    }

    @Then("the answer is {int} highlights and {int} notes for the admin")
    fun theAnswerIs(
        highlights: Int,
        notes: Int,
    ) {
        val perProfile = checkNotNull(WorldT2.impact).perProfile
        assertEquals(listOf(OWNER_PROFILE_ID), perProfile.map { it.profileId })
        assertEquals(highlights, perProfile.single().highlights)
        assertEquals(notes, perProfile.single().notes)
    }
}
