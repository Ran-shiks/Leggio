package app.leggio.test

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.service.LOCAL_DEVICE_ID
import app.leggio.core.service.OWNER_PROFILE_ID
import org.hamcrest.Matchers.anyOf
import org.junit.After

/** Base class of the T2 UI tests: annotation seeding and the share sheet check (see the design notes, "T2 additions"). */
abstract class T2UiTest : LeggioUiTest() {
    private var shareStubbed = false

    // JUnit runs a subclass's @After before the superclass's, so Intents is released before the activity closes.
    @After
    fun releaseShareStub() {
        if (shareStubbed) Intents.release()
        shareStubbed = false
    }

    /** Seeds [highlights] highlights of the owner on [bookId]; the first [notes] of them carry a note. */
    protected fun seedHighlights(
        bookId: String,
        highlights: Int,
        notes: Int,
    ) {
        val repo = container.data.annotations
        repeat(highlights) { i ->
            val locator = """{"type":"range","cfi":"epubcfi(/6/4!/4/2/${i * 2 + 2})","progression":${i.toDouble() / highlights}}"""
            repo.upsert(
                Annotation(
                    id = container.data.ids.newId(),
                    bookId = bookId,
                    profileId = OWNER_PROFILE_ID,
                    kind = AnnotationKind.HIGHLIGHT,
                    color = i % 5 + 1,
                    locatorJson = locator,
                    quote = "Quote number $i",
                    note = if (i < notes) "Note number $i" else null,
                    createdAt = 1_000L + i,
                    updatedAt = 1_000L + i,
                    deletedAt = null,
                    updatedByDeviceId = LOCAL_DEVICE_ID,
                ),
            )
        }
    }

    /** Records intents and answers the share sheet (ACTION_CHOOSER / ACTION_SEND) with RESULT_OK at once. Call after launch(). */
    protected fun stubShareSheet() {
        Intents.init()
        shareStubbed = true
        intending(anyOf(hasAction(Intent.ACTION_CHOOSER), hasAction(Intent.ACTION_SEND)))
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, Intent()))
    }

    /**
     * Asserts the app asked Android to share one file: ACTION_CHOOSER wrapping ACTION_SEND (or a bare ACTION_SEND) with
     * EXTRA_STREAM a content Uri whose display name is [fileName] and MIME type text/markdown.
     */
    protected fun assertShareSheetOpenedWith(fileName: String) {
        var send: Intent? = null
        eventually("the share sheet opens (ACTION_CHOOSER or ACTION_SEND intent)") {
            send =
                Intents.getIntents().firstNotNullOfOrNull { intent ->
                    when (intent.action) {
                        Intent.ACTION_CHOOSER -> intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                        Intent.ACTION_SEND -> intent
                        else -> null
                    }?.takeIf { it.action == Intent.ACTION_SEND }
                }
            send != null
        }
        val sent = checkNotNull(send)
        check(sent.type == "text/markdown") { "share MIME type is ${sent.type}, expected text/markdown" }
        val uri = checkNotNull(sent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)) { "no EXTRA_STREAM" }
        check(uri.scheme == "content") { "EXTRA_STREAM must be a content Uri, was $uri" }
        val name =
            targetContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        check(name == fileName) { "shared file is named \"$name\", expected \"$fileName\"" }
    }

    /** True when a node with [text] is the node tagged [tag] or inside it. */
    protected fun tagShowsText(
        tag: String,
        text: String,
    ) = compose
        .onAllNodes(hasText(text) and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .isNotEmpty()
}
