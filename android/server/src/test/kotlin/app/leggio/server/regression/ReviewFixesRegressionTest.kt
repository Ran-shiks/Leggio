package app.leggio.server.regression

import app.leggio.core.model.Outcome
import app.leggio.server.ServerJson
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.SyncResponseDto
import app.leggio.server.demo.DemoData
import app.leggio.server.testing.Fixtures
import app.leggio.server.testing.TestResponse
import app.leggio.server.testing.TestServer
import app.leggio.server.testing.TestServerFactory
import app.leggio.server.testing.TestServerOptions
import app.leggio.server.testing.adminClient
import app.leggio.server.testing.clientFor
import app.leggio.server.testing.seedGuest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.net.Socket
import javax.imageio.ImageIO

/**
 * Regression tests for docs/REVIEW-V1.md (fixes in docs/REVIEW-V1-fixes.md): request body limits, join label cap,
 * the duplicate-upload oracle, the clock offset carried by `POST /sync`, and demo PDF covers. All in memory.
 */
class ReviewFixesRegressionTest {
    private lateinit var t: TestServer

    @BeforeEach
    fun start() {
        t = TestServerFactory.create().start()
    }

    @AfterEach
    fun stop() {
        t.close()
    }

    /** A valid JSON object padded with trailing spaces to exactly [size] bytes. */
    private fun padded(
        json: String,
        size: Int,
    ): String = json + " ".repeat(size - json.length)

    private fun assertPayloadTooLarge(r: TestResponse) {
        assertEquals(413, r.status, r.text)
        assertEquals("payload_too_large", r.errorCode(), r.text)
    }

    // ---- (2) body limits ----

    @Test
    fun `join over 4 KB is refused with 413 before any authentication`() {
        val anonymous = t.client()
        assertPayloadTooLarge(anonymous.postJson(ApiPaths.AUTH_JOIN, padded("""{"code":"000000","name":"x"}""", 4 * 1024 + 1)))
    }

    @Test
    fun `join up to 4 KB still reaches the handler`() {
        val answer = t.client().postJson(ApiPaths.AUTH_JOIN, padded("""{"code":"000000","name":"x"}""", 4 * 1024))
        assertEquals("wrong_code", answer.errorCode(), answer.text)
    }

    @Test
    fun `a chunked body on a bounded route is refused with 413`() {
        Socket("127.0.0.1", t.port).use { socket ->
            val out = socket.getOutputStream()
            out.write(
                (
                    "POST ${ApiPaths.AUTH_JOIN} HTTP/1.1\r\nHost: 127.0.0.1\r\nX-Test-Remote-Addr: 192.168.1.77\r\n" +
                        "Content-Type: application/json\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n" +
                        "5\r\nhello\r\n0\r\n\r\n"
                ).toByteArray(),
            )
            out.flush()
            val answer = socket.getInputStream().readBytes().toString(Charsets.UTF_8)
            assertTrue(answer.startsWith("HTTP/1.1 413"), answer)
            assertTrue(answer.contains("payload_too_large"), answer)
        }
    }

    @Test
    fun `sync over 8 MB is refused and a body between 1 MB and 8 MB is not`() {
        val admin = t.adminClient()
        assertPayloadTooLarge(admin.sync(padded("""{"ops":[]}""", 8 * 1024 * 1024 + 1)))
        val big = admin.sync(padded("""{"ops":[]}""", 2 * 1024 * 1024))
        assertEquals(200, big.status, big.text)
    }

    @Test
    fun `other JSON over 1 MB is refused and a normal one is not`() {
        val admin = t.adminClient()
        assertPayloadTooLarge(admin.postJson(ApiPaths.SHELVES, padded("""{"name":"Big"}""", 1024 * 1024 + 1)))
        val normal = admin.postJson(ApiPaths.SHELVES, """{"name":"Fine"}""")
        assertTrue(normal.status in 200..201, normal.text)
        assertEquals(1, t.phone.shelfNames().count { it == "Fine" })
        assertFalse(t.phone.shelfNames().contains("Big"))
    }

    @Test
    fun `join label is capped at 60 characters`() {
        val answer = t.client().join(checkNotNull(t.accessCode), name = "N".repeat(300))
        assertEquals(202, answer.status, answer.text)
        assertEquals(
            60,
            t.approvals.shown
                .last()
                .label.length,
        )
    }

    // ---- (4) duplicate upload does not leak ----

    @Test
    fun `duplicate upload hides id and title of a book the guest cannot see`() {
        val hidden = t.phone.importFixture("dracula.epub")
        val guest = t.seedGuest("Mina", canUpload = true)
        val answer = t.clientFor(guest).upload("dracula.epub", Fixtures.bytes("dracula.epub"))
        assertEquals(409, answer.status, answer.text)
        assertEquals("duplicate", answer.errorCode())
        val body = answer.json().jsonObject
        assertEquals("", body["existingBookId"]!!.jsonPrimitive.content)
        assertEquals("", body["existingTitle"]!!.jsonPrimitive.content)
        assertFalse(answer.text.contains(hidden.id), answer.text)
        assertFalse(answer.text.contains(hidden.title), answer.text)
    }

    @Test
    fun `duplicate upload names a book the guest can see`() {
        val book = t.phone.importFixture("dracula.epub")
        val shelf = t.phone.createShelf("Shared")
        t.deps.shelves.setBookShelves(book.id, listOf(shelf.id))
        val guest = t.seedGuest("Mina", canUpload = true)
        check(t.phone.shareShelves(guest.profile.id, listOf(shelf.id)) is Outcome.Ok)
        val answer = t.clientFor(guest).upload("dracula.epub", Fixtures.bytes("dracula.epub"))
        assertEquals(409, answer.status, answer.text)
        val body = answer.json().jsonObject
        assertEquals(book.id, body["existingBookId"]!!.jsonPrimitive.content)
        assertEquals(book.title, body["existingTitle"]!!.jsonPrimitive.content)
    }

    // ---- (5) clock offset from the sync request itself ----

    @Test
    fun `sync with clientTime corrects a clock 10 minutes behind without any heartbeat`() {
        val admin = t.adminClient()
        val book = t.phone.importFixture("dracula.epub")
        val now = t.clock.now()
        val tenMinutes = 10 * 60_000L
        val clientNow = now - tenMinutes
        val changedAt = clientNow - 1_000
        val body =
            """{"clientTime":$clientNow,"ops":[{"opId":"op-late","type":"state.put","clientUpdatedAt":$changedAt,"payload":{
            "bookId":"${book.id}","progression":0.4,
            "locator":{"v":1,"kind":"position","epub":{"cfi":"epubcfi(/6/14!/4/2)"},"pdf":null,"progression":0.4}}}]}"""
        val r = admin.sync(body)
        assertEquals(200, r.status, r.text)
        val answer = ServerJson.decodeFromString(SyncResponseDto.serializer(), r.text)
        assertEquals(tenMinutes, answer.clockOffsetMs)
        val result = answer.results.single()
        assertEquals("applied", result.status)
        assertEquals(now - 1_000, result.effectiveAt, "the browser time is shifted by the measured offset")
    }

    @Test
    fun `sync without clientTime keeps offset zero`() {
        val admin = t.adminClient()
        val book = t.phone.importFixture("dracula.epub")
        val at = t.clock.now() - 5_000
        val r =
            admin.sync(
                """{"ops":[{"opId":"op-plain","type":"state.put","clientUpdatedAt":$at,"payload":{
                "bookId":"${book.id}","progression":0.4,"locator":{"v":1,"kind":"position","progression":0.4}}}]}""",
            )
        val answer = ServerJson.decodeFromString(SyncResponseDto.serializer(), r.text)
        assertEquals(0L, answer.clockOffsetMs)
        assertEquals(at, answer.results.single().effectiveAt)
    }

    // ---- (6) demo PDF covers are real JPEGs ----

    @Test
    fun `demo PDF covers are decodable JPEGs of non-trivial size`() {
        val demo = TestServerFactory.create(TestServerOptions(demo = true)).start()
        try {
            DemoData.seed(demo)
            val admin = demo.adminClient()
            val list = admin.get(ApiPaths.BOOKS)
            assertEquals(200, list.status, list.text)
            val element = list.json()
            val books = (element as? JsonArray ?: element.jsonObject.values.first { it is JsonArray } as JsonArray).map { it.jsonObject }
            val pdfs = books.filter { it["format"]!!.jsonPrimitive.content == "pdf" }
            assertTrue(pdfs.size >= 2, "demo seed has PDFs: $books")
            for (pdf in pdfs) {
                val url = pdf["coverUrl"]?.jsonPrimitive?.content
                assertNotNull(url, "PDF without coverUrl: $pdf")
                val cover = admin.get(url!!)
                assertEquals(200, cover.status)
                assertTrue(cover.body.size > 500, "cover of ${pdf["title"]} is ${cover.body.size} bytes")
                assertEquals(0xFF.toByte(), cover.body[0])
                assertEquals(0xD8.toByte(), cover.body[1])
                val image = ImageIO.read(ByteArrayInputStream(cover.body))
                assertNotNull(image, "the cover must decode as an image")
                assertTrue(image.width > 1 && image.height > 1)
            }
        } finally {
            demo.close()
        }
    }
}
