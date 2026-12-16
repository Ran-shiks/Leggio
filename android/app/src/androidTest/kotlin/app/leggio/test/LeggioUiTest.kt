package app.leggio.test

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.leggio.AppContainer
import app.leggio.LeggioApplication
import app.leggio.core.model.Book
import app.leggio.core.model.BookFormat
import app.leggio.core.model.BookSource
import app.leggio.core.model.ReadingState
import app.leggio.core.model.ReadingStatus
import app.leggio.core.service.LOCAL_DEVICE_ID
import app.leggio.core.service.OWNER_PROFILE_ID
import org.hamcrest.Matchers.anyOf
import org.json.JSONArray
import org.junit.After
import org.junit.Before
import org.junit.Rule
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Base class: fresh in-memory data for every test, launching MainActivity, seeding, picker stubs, reader DOM access. */
abstract class LeggioUiTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    protected val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    protected val testContext: Context = instrumentation.context
    protected val targetContext: Context = instrumentation.targetContext
    protected val device: UiDevice = UiDevice.getInstance(instrumentation)
    protected val container: AppContainer get() = (targetContext.applicationContext as LeggioApplication).container

    private var scenario: ActivityScenario<Activity>? = null
    private var intentsInitialised = false

    @Before
    fun resetEverything() {
        container.data.database.clearAllTables()
        File(targetContext.filesDir, "books").deleteRecursively()
        File(targetContext.filesDir, "covers").deleteRecursively()
        targetContext
            .getSharedPreferences("ui", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        container.bootstrap.start()
    }

    @After
    fun closeEverything() {
        scenario?.close()
        scenario = null
        if (intentsInitialised) Intents.release()
        intentsInitialised = false
    }

    // ---- launching ---------------------------------------------------------------------------------------------

    protected fun mainIntent(): Intent =
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(PACKAGE, MAIN_ACTIVITY)

    /** Launches MainActivity (by class name, so the tests compile before the activity exists). */
    protected fun launch(intent: Intent = mainIntent()) {
        val component = checkNotNull(intent.component)
        val declared =
            runCatching { targetContext.packageManager.getActivityInfo(component, 0) }.isSuccess
        check(declared) { "MainActivity is not declared in the app manifest: the app UI is not implemented" }
        scenario?.close()
        scenario = ActivityScenario.launch(intent)
    }

    protected fun closeActivity() {
        scenario?.close()
        scenario = null
    }

    protected fun shareIntent(fixture: String): Intent =
        Intent(Intent.ACTION_SEND)
            .setClassName(PACKAGE, MAIN_ACTIVITY)
            .setType(mimeOf(fixture))
            .putExtra(Intent.EXTRA_STREAM, fixtureUri(fixture))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    // ---- fixtures and picker stubs -----------------------------------------------------------------------------

    protected fun fixtureUri(name: String): Uri = Uri.parse("content://app.leggio.test.fixtures/$name")

    protected fun fixtureBytes(name: String): ByteArray = testContext.assets.open("fixtures/$name").use { it.readBytes() }

    private fun mimeOf(name: String) =
        if (name.endsWith(".pdf")) {
            "application/pdf"
        } else if (name.endsWith(".epub")) {
            "application/epub+zip"
        } else {
            "image/jpeg"
        }

    private fun initIntents() {
        if (!intentsInitialised) {
            Intents.init()
            intentsInitialised = true
        }
    }

    /** The system picker (ACTION_OPEN_DOCUMENT) answers with these fixtures. Call before tapping "Import". */
    protected fun stubDocumentPicker(vararg fixtures: String) {
        initIntents()
        val result = Intent()
        val uris = fixtures.map { fixtureUri(it) }
        result.data = uris.first()
        result.clipData =
            ClipData.newRawUri("fixtures", uris.first()).also { clip -> uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) } }
        result.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intending(hasAction(Intent.ACTION_OPEN_DOCUMENT))
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, result))
    }

    /** Any image picker the app may use answers with this image. */
    protected fun stubImagePicker(fixture: String) {
        initIntents()
        val result = Intent().setData(fixtureUri(fixture)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intending(
            anyOf(
                hasAction(Intent.ACTION_OPEN_DOCUMENT),
                hasAction(Intent.ACTION_GET_CONTENT),
                hasAction(Intent.ACTION_PICK),
                hasAction(MediaStore.ACTION_PICK_IMAGES),
            ),
        ).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, result))
    }

    // ---- seeding through the container services ----------------------------------------------------------------

    protected fun date(iso: String): Long =
        LocalDate
            .parse(iso)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()

    /**
     * Adds a book whose file is a real, readable copy of dracula.epub (unique hash, any title), without going through
     * ImportService. `lastRead` and `status` create a reading
     * state; a book without them has none ("to read", never opened).
     */
    protected fun seedBook(
        title: String,
        author: String = "",
        added: String = "2026-11-01",
        lastRead: String? = null,
        status: ReadingStatus = ReadingStatus.TO_READ,
        progression: Double = 0.0,
        withCover: Boolean = true,
    ): Book {
        val data = container.data
        val id = data.ids.newId()
        val path = data.fileStore.saveBook(id, "epub", fixtureBytes("dracula.epub").inputStream())
        val coverPath = if (withCover) data.fileStore.saveCover(id, fixtureBytes("rosa-cover.jpg")) else null
        val sha = (UUID.randomUUID().toString() + UUID.randomUUID().toString()).replace("-", "").take(64)
        val book =
            Book(id, sha, BookFormat.EPUB, title, author, coverPath, path, 1L, null, BookSource.IMPORT, OWNER_PROFILE_ID, date(added))
        data.books.insert(book)
        if (lastRead != null || status != ReadingStatus.TO_READ) {
            val opened = lastRead?.let { date(it) }
            data.readingStates.upsert(
                ReadingState(OWNER_PROFILE_ID, id, null, progression, status, opened, opened ?: book.addedAt, LOCAL_DEVICE_ID),
            )
        }
        return book
    }

    protected fun bookByTitle(title: String): Book =
        container.data.books
            .list()
            .first { it.title == title }

    // ---- compose helpers ---------------------------------------------------------------------------------------

    protected fun waitForText(
        text: String,
        timeoutMs: Long = 15_000,
    ) = compose.waitUntil(timeoutMs) { compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    protected fun waitForTag(
        tag: String,
        timeoutMs: Long = 15_000,
    ) = compose.waitUntil(timeoutMs) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    protected fun tagExists(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    protected fun clickTag(tag: String) {
        waitForTag(tag)
        compose.onNodeWithTag(tag, useUnmergedTree = true).performClick()
    }

    /** True when the card of [bookId] contains [text] (title or author). */
    protected fun cardHasText(
        bookId: String,
        text: String,
    ) = compose
        .onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag("book-card-$bookId")), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .isNotEmpty()

    /** Titles of the book cards in on-screen order (top to bottom, then left to right). */
    protected fun cardTitlesInOrder(): List<String> {
        val cards =
            compose
                .onAllNodes(
                    SemanticsMatcher("book card") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("book-card-") == true },
                    useUnmergedTree = true,
                ).fetchSemanticsNodes()
        val titles =
            container.data.books
                .list()
                .associate { "book-card-${it.id}" to it.title }
        return cards
            .sortedWith(compareBy<SemanticsNode>({ it.boundsInRoot.top }, { it.boundsInRoot.left }))
            .map { titles.getValue(it.config[SemanticsProperties.TestTag]) }
    }

    protected fun eventually(
        message: String,
        timeoutMs: Long = 15_000,
        condition: () -> Boolean,
    ) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (runCatching(condition).getOrDefault(false)) return
            Thread.sleep(150)
        }
        throw AssertionError("Timed out: $message")
    }

    // ---- reader DOM (the reader runs inside the WebView; its progress text is the user-visible fact) ------------

    private fun findWebView(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) findWebView(view.getChildAt(i))?.let { return it }
        return null
    }

    /** Runs [js] in the reader page and returns its string result (null if none). */
    protected fun readerJs(js: String): String? {
        var webView: WebView? = null
        scenario?.onActivity { webView = findWebView(it.window.decorView) }
        val view = webView ?: return null
        var result: String? = null
        val latch = CountDownLatch(1)
        instrumentation.runOnMainSync {
            view.evaluateJavascript(js) {
                result = it
                latch.countDown()
            }
        }
        if (!latch.await(5, TimeUnit.SECONDS)) return null
        return runCatching { JSONArray("[$result]").opt(0) }.getOrNull()?.takeIf { it is String } as String?
    }

    /** The reader's progress text, for example "35% · Chapter 6" or "Page 11 of 240". */
    protected fun readerProgressText(): String? =
        readerJs(
            "(function(){var e=document.querySelector('[data-testid=\"progress-text\"],.progress-text');return e?e.textContent:null})()",
        )

    protected fun readerPercent(): Int? =
        readerProgressText()?.let {
            Regex("(\\d+)%")
                .find(it)
                ?.groupValues
                ?.get(1)
                ?.toInt()
        }

    protected fun readerNextPageButton() {
        readerJs(
            "(function(){var b=document.querySelector('[data-testid=\"next-page\"],.next-page');if(b){b.click();return 'ok'}return null})()",
        )
    }

    /** Opens [title] from the library and waits for the reader. */
    protected fun openFromLibrary(title: String) {
        val book = bookByTitle(title)
        clickTag("book-card-${book.id}")
        waitForTag("reader-screen")
        eventually("the reader shows its progress") { readerProgressText()?.isNotBlank() == true }
    }

    protected companion object {
        const val PACKAGE = "app.leggio"
        const val MAIN_ACTIVITY = "app.leggio.MainActivity"
    }
}
