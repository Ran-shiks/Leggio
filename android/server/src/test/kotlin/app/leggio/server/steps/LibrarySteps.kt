package app.leggio.server.steps

import app.leggio.core.model.BookSource
import app.leggio.server.support.ServerWorld
import app.leggio.server.support.ServerWorld.str
import app.leggio.server.support.ServerWorld.t
import app.leggio.server.testing.Fixtures
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

/** US-3.06 covers, US-3.07 ranges and reader settings, US-3.10 uploads. */
class LibrarySteps {
    private val fixtureOf =
        mapOf(
            "Dracula" to "dracula.epub",
            "Emma" to "emma.epub",
            "Frankenstein" to "frankenstein.pdf",
            "Thinking in Systems" to "thinking-in-systems.pdf",
        )

    private fun bookId(title: String): String {
        t.phone
            .library()
            .firstOrNull { it.book.title == title }
            ?.let { return it.book.id }
        return t.phone.importFixture(fixtureOf.getValue(title)).id
    }

    private fun bookTitles(r: app.leggio.server.testing.TestResponse): List<String> {
        val array = r.json().let { it as? JsonArray ?: it.jsonObject["books"]?.jsonArray }
        return checkNotNull(array) { r.text }.map { it.jsonObject["title"]!!.jsonPrimitive.content }
    }

    // ---- US-3.06 ----

    @Given("the library contains {string}, {string} and {string}")
    fun libraryContains(
        a: String,
        b: String,
        c: String,
    ) {
        listOf(a, b, c).forEach { bookId(it) }
    }

    @When("the browser asks for the cover of {string}")
    fun asksForCover(title: String) {
        ServerWorld.last = ServerWorld.adminClient().get("/api/v1/books/${bookId(title)}/cover")
    }

    @Then("it receives a JPEG image")
    fun receivesJpeg() {
        val r = checkNotNull(ServerWorld.last)
        assertEquals(200, r.status, r.text)
        assertTrue(r.header("Content-Type")!!.startsWith("image/jpeg"), r.header("Content-Type"))
        assertTrue(r.body.size > 3 && r.body[0] == 0xFF.toByte() && r.body[1] == 0xD8.toByte() && r.body[2] == 0xFF.toByte(), "not a JPEG")
    }

    // ---- US-3.07 ----

    @When("the browser asks for bytes {int} to {int} of the file of {string}")
    fun asksForRange(
        from: Int,
        to: Int,
        title: String,
    ) {
        ServerWorld.last = ServerWorld.adminClient().getRange("/api/v1/books/${bookId(title)}/file", from.toLong(), to.toLong())
    }

    @Then("it receives exactly those {int} bytes with the status {string}")
    fun receivesBytes(
        count: Int,
        status: String,
    ) {
        assertEquals("partial content", status)
        val r = checkNotNull(ServerWorld.last)
        assertEquals(206, r.status)
        val whole = Fixtures.bytes("thinking-in-systems.pdf")
        assertEquals(count, r.body.size)
        assertArrayEquals(whole.copyOfRange(0, count), r.body)
        assertEquals("bytes 0-${count - 1}/${whole.size}", r.header("Content-Range"))
    }

    @Given("the phone uses the theme {string}")
    fun phoneUsesTheme(theme: String) {
        t.deps.readerSettings.save("local", """{"theme":"${theme.lowercase()}"}""")
    }

    @When("I choose the theme {string} in the browser")
    fun chooseTheme(theme: String) {
        val r = ServerWorld.adminClient().putJson("/api/v1/settings/reader", """{"settings":{"theme":"${theme.lowercase()}"}}""")
        assertTrue(r.status in 200..204, "${r.status} ${r.text}")
        val back = ServerWorld.adminClient().get("/api/v1/settings/reader")
        assertEquals(200, back.status)
        assertEquals(
            theme.lowercase(),
            ServerWorld
                .body(back)["settings"]!!
                .jsonObject["theme"]!!
                .jsonPrimitive.content,
        )
    }

    @Then("the phone still uses the theme {string}")
    fun phoneStillUses(theme: String) {
        val stored = checkNotNull(t.deps.readerSettings.get("local"))
        assertEquals(
            theme.lowercase(),
            kotlinx.serialization.json.Json
                .parseToJsonElement(stored)
                .jsonObject["theme"]!!
                .jsonPrimitive.content,
        )
    }

    // ---- US-3.10 ----

    private fun applyUploadLimit() {
        val limit = maxOf(1, ServerWorld.uploadLimitMb / ServerWorld.UPLOAD_SCALE)
        t.repos.serverSettings.settings =
            t.repos.serverSettings.settings
                .copy(maxUploadMb = limit)
    }

    /** A valid PDF made [mb]/UPLOAD_SCALE MiB long by padding after the end marker. */
    private fun bigPdf(mb: Int): ByteArray {
        val base = Fixtures.bytes("my_thesis_final.pdf")
        val size = (mb.toLong() * 1024 * 1024 / ServerWorld.UPLOAD_SCALE).toInt()
        return base + ByteArray(size - base.size) { '\n'.code.toByte() }
    }

    private fun upload(
        name: String,
        bytes: ByteArray,
        shelf: String? = null,
    ) {
        applyUploadLimit()
        ServerWorld.last = ServerWorld.adminClient().upload(name, bytes, shelf)
    }

    @Given("the shelf {string} exists")
    fun shelfExists(name: String) {
        t.phone.createShelf(name)
    }

    @When("I upload {string}")
    fun iUpload(name: String) {
        val bytes = if (name == "calculus.pdf") Fixtures.bytes("my_thesis_final.pdf") else Fixtures.bytes(name)
        upload(name, bytes)
    }

    @When("I upload a {int} MB PDF")
    fun iUploadBigPdf(mb: Int) = upload("big.pdf", bigPdf(mb))

    @Then("the book source is {string}")
    fun bookSourceIs(source: String) {
        val r = checkNotNull(ServerWorld.last)
        assertEquals(201, r.status, r.text)
        assertEquals(source, str(r, "source"))
        val stored = t.repos.books.get(str(r, "id")!!)!!
        assertEquals(BookSource.UPLOAD, stored.source)
    }

    @Then("the filter {string} shows {string}")
    fun filterShows(
        filter: String,
        title: String,
    ) {
        assertEquals("Uploaded from PC", filter)
        val r = ServerWorld.adminClient().get("/api/v1/books?source=upload")
        assertEquals(200, r.status, r.text)
        assertTrue(title in bookTitles(r), r.text)
    }

    @Given("the library contains a book imported from {string}")
    fun libraryContainsImported(file: String) {
        ServerWorld.existingBookId = t.phone.importFixture(file).id
    }

    @When("I upload a file with exactly the same content")
    fun uploadSameContent() {
        upload("dracula-copy.epub", Fixtures.bytes("dracula.epub"))
    }

    @Then("the answer is {string} with the id of the existing book")
    fun duplicateWithId(answer: String) {
        assertEquals("duplicate", answer)
        val r = checkNotNull(ServerWorld.last)
        assertEquals(409, r.status, r.text)
        assertEquals("duplicate", r.errorCode())
        assertEquals(ServerWorld.existingBookId, str(r, "existingBookId"))
    }

    @Then("the browser shows {string}")
    fun browserShows(message: String) {
        val r = checkNotNull(ServerWorld.last)
        val shown =
            ServerWorld
                .body(r)["error"]!!
                .jsonObject["message"]!!
                .jsonPrimitive.content
        assertEquals(message, shown)
    }

    @Then("the book is added to the library")
    fun bookAdded() {
        val r = checkNotNull(ServerWorld.last)
        assertEquals(201, r.status, r.text)
        val id = str(r, "id")!!
        assertTrue(t.phone.library().any { it.book.id == id }, "not in the phone's library")
        assertTrue(id in ServerWorld.adminClient().get("/api/v1/books").text)
    }
}
