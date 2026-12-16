package app.leggio.test

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import org.hamcrest.Matchers.anyOf
import org.junit.After
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class US504BackupUiTest : T3UiTest() {
    private var intentsReady = false

    @After
    fun releaseIntents() {
        if (intentsReady) Intents.release()
        intentsReady = false
    }

    /** A small zip shaped like a Leggio backup, served to the app as the file the user picked. */
    private fun stubBackupPicker() {
        val file = File(targetContext.cacheDir, "leggio-backup-2026-12-14.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write("""{"formatVersion":1,"appVersion":"1.0.0","createdAt":1797328800000}""".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("database.json"))
            zip.write("""{"schema":1,"tables":{}}""".toByteArray())
            zip.closeEntry()
        }
        Intents.init()
        intentsReady = true
        val result = Intent().setData(Uri.fromFile(file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intending(anyOf(hasAction(Intent.ACTION_OPEN_DOCUMENT), hasAction(Intent.ACTION_GET_CONTENT)))
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, result))
    }

    /** Scenario: Restoring replaces the current data after a warning */
    @Test
    fun restoringReplacesTheCurrentDataAfterAWarning() {
        // Given the library is not empty
        val book = seedBook("Dracula", "Bram Stoker")
        stubBackupPicker()
        launch()
        waitForTag("library-screen")
        waitForTag("book-card-${book.id}")
        openServerScreen()
        clickTag("backup-button")
        waitForTag("backup-screen")

        // When I choose a backup to restore
        clickTag("backup-restore")

        // Then I see "Everything currently in Leggio will be replaced. Continue?"
        waitForTag("restore-confirm-dialog")
        waitForTagText("restore-confirm-dialog", "Everything currently in Leggio will be replaced. Continue?")

        // And nothing changes if I tap "Cancel"
        clickTag("restore-cancel")
        eventually("the dialog closed") { !tagExists("restore-confirm-dialog") }
        compose.waitForIdle()
        assertNoTag("restore-result")
        check(
            container.data.books
                .list()
                .map { it.title } == listOf("Dracula"),
        ) { "the library must be unchanged after Cancel" }
    }
}
