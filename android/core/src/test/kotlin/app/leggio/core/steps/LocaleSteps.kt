package app.leggio.core.steps

import app.leggio.core.model.CatalogReport
import app.leggio.core.service.LocaleCatalogCheck
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import org.junit.jupiter.api.Assertions.assertTrue
import java.io.File

/** US-5.06 (domain): every text exists in English and Italian, with the same placeholders. */
class LocaleSteps {
    private var reports: List<CatalogReport> = emptyList()

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null && !File(dir, "DESIGN.md").exists()) dir = dir.parentFile
        return checkNotNull(dir) { "repository root (the folder with DESIGN.md) not found" }
    }

    @When("the translation check runs")
    fun translationCheckRuns() {
        reports = LocaleCatalogCheck.runAll(repoRoot())
    }

    @Then("every text of the app and of the web pages exists in Italian and in English")
    fun everyTextInBothLanguages() {
        val names = reports.map { it.catalog }
        assertTrue(names.size >= 4, "expected core, android and two web catalogues, got $names")
        val problems =
            reports.filterNot { it.ok }.map {
                "${it.catalog}: missing in Italian ${it.missingInItalian}, missing in English ${it.missingInEnglish}, " +
                    "placeholders ${it.placeholderMismatch}"
            }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }
}
