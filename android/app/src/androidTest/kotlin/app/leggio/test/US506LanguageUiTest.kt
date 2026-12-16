package app.leggio.test

import android.app.LocaleManager
import android.os.LocaleList
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import org.junit.After
import org.junit.Test

class US506LanguageUiTest : LeggioUiTest() {
    private fun setPhoneLanguage(tag: String) {
        val manager = targetContext.getSystemService(LocaleManager::class.java)
        instrumentation.runOnMainSync { manager.applicationLocales = LocaleList.forLanguageTags(tag) }
    }

    @After
    fun restoreLanguage() = setPhoneLanguage("")

    private fun tagShowsText(
        tag: String,
        text: String,
    ) = compose
        .onAllNodes(hasText(text) and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .isNotEmpty()

    private fun importButtonReads(
        language: String,
        label: String,
    ) {
        // Given the phone language is <language>
        setPhoneLanguage(language)
        // When I open Leggio
        launch()
        waitForTag("library-screen")
        // Then the library button reads "<import>"
        waitForTag("import-button")
        try {
            compose.waitUntil(15_000) { tagShowsText("import-button", label) }
        } catch (e: Throwable) {
            throw AssertionError("Expected \"import-button\" to read \"$label\" with the phone language $language", e)
        }
    }

    /** Scenario Outline: The app follows the phone's language (Italian) */
    @Test
    fun italian() = importButtonReads("it", "Importa")

    /** Scenario Outline: The app follows the phone's language (English) */
    @Test
    fun english() = importButtonReads("en", "Import")

    /** Scenario Outline: The app follows the phone's language (German falls back to English) */
    @Test
    fun german() = importButtonReads("de", "Import")
}
