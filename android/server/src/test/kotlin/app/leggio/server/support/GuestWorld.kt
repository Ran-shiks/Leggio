package app.leggio.server.support

import app.leggio.core.model.Outcome
import app.leggio.server.support.ServerWorld.t
import app.leggio.server.testing.Fixtures
import app.leggio.server.testing.SeededGuest
import app.leggio.server.testing.TestClient
import app.leggio.server.testing.TestEventSocket
import app.leggio.server.testing.TestResponse
import app.leggio.server.testing.adminClient
import app.leggio.server.testing.clientFor
import app.leggio.server.testing.seedGuest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.UUID

/** What the T4 scenarios share on top of [ServerWorld]: guests, their browsers, books and shelves by name. */
object GuestWorld {
    /** Title to (fixture file, title to give the imported book when the fixture's own title differs). */
    private val fixtureOf =
        mapOf(
            "Emma" to ("emma.epub" to null),
            "Dracula" to ("dracula.epub" to null),
            "Diary 2025" to ("middlemarch.epub" to "Diary 2025"),
            "Persuasion" to ("multi-author.epub" to "Persuasion"),
        )

    val guests = linkedMapOf<String, SeededGuest>()
    val clients = linkedMapOf<String, TestClient>()
    val sockets = mutableListOf<TestEventSocket>()
    private val bookIds = linkedMapOf<String, String>()
    private val shelfIds = linkedMapOf<String, String>()

    /** The guest most recently named ("him"). */
    var lastGuest: String = ""

    /** Annotation ids written during the scenario, by author name ("admin" or a guest). */
    val annotationIds = linkedMapOf<String, MutableList<String>>()
    var adminAnnotationId: String? = null
    var adminColorBefore: String? = null

    fun reset() {
        close()
        guests.clear()
        clients.clear()
        sockets.clear()
        bookIds.clear()
        shelfIds.clear()
        lastGuest = ""
        annotationIds.clear()
        adminAnnotationId = null
        adminColorBefore = null
    }

    fun close() {
        sockets.forEach { runCatching { it.close() } }
    }

    fun guest(name: String): SeededGuest {
        lastGuest = name
        return guests.getOrPut(name) { t.seedGuest(name, deviceLabel = "$name's browser") }
    }

    /** The guest's browser, entered with the current code on first use. */
    fun client(name: String): TestClient = clients.getOrPut(name) { t.clientFor(guest(name), ServerWorld.nextIp()) }

    /** Id of the guest's profile: a seeded one, or one created by an approval on the phone. */
    fun profileId(name: String): String =
        guests[name]?.profile?.id
            ?: t.repos.profiles
                .list()
                .firstOrNull { it.name == name && it.role == app.leggio.core.model.Role.GUEST }
                ?.id
            ?: guest(name).profile.id

    fun admin(): TestClient = ServerWorld.admin ?: t.adminClient(ServerWorld.nextIp()).also { ServerWorld.admin = it }

    fun bookId(title: String): String =
        bookIds.getOrPut(title) {
            val (file, rename) = fixtureOf.getValue(title)
            val book = t.phone.importFixture(file)
            if (rename != null) t.repos.books.update(book.copy(title = rename))
            book.id
        }

    fun shelfId(name: String): String = shelfIds.getOrPut(name) { t.phone.createShelf(name).id }

    /** Creates the shelf and the book (if needed) and puts the book on the shelf. */
    fun putOnShelf(
        bookTitle: String,
        shelfName: String,
    ) {
        val book = bookId(bookTitle)
        val shelf = shelfId(shelfName)
        t.deps.shelves.setBookShelves(book, (t.repos.shelves.shelfIds(book) + shelf).distinct())
    }

    /** Phone side: adds [shelfName] to the shelves shared with the guest. */
    fun share(
        guestName: String,
        shelfName: String,
    ) {
        val id = profileId(guestName)
        val outcome = t.phone.shareShelves(id, (t.repos.guestStore.shelfIds(id) + shelfId(shelfName)).distinct())
        check(outcome is Outcome.Ok) { "could not share $shelfName with $guestName: $outcome" }
    }

    // ---- JSON helpers ----

    fun array(r: TestResponse): JsonArray {
        val json: JsonElement = r.json()
        return checkNotNull(
            json as? JsonArray ?: json.jsonObject.values
                .firstOrNull { it is JsonArray }
                ?.jsonArray,
        ) { r.text }
    }

    fun titles(r: TestResponse): List<String> = array(r).map { it.jsonObject["title"]!!.jsonPrimitive.content }

    fun names(r: TestResponse): List<String> = array(r).map { it.jsonObject["name"]!!.jsonPrimitive.content }

    fun field(
        r: TestResponse,
        name: String,
    ): String? = (r.json() as? JsonObject)?.get(name)?.jsonPrimitive?.content

    fun locator(progression: Double): JsonObject =
        buildJsonObject {
            put("v", 1)
            put("kind", "position")
            put("progression", progression)
            put("epub", buildJsonObject { put("cfi", "epubcfi(/6/14!/4/2,/1:0,/1:25)") })
        }

    /** `POST /annotations` (a highlight) as [client]. Remembers the id under [author]. */
    fun highlight(
        author: String,
        client: TestClient,
        bookTitle: String,
        quote: String,
        color: Int,
        note: String? = null,
    ): TestResponse {
        val id = "ann-" + UUID.randomUUID()
        val body =
            buildJsonObject {
                put("id", id)
                put("bookId", bookId(bookTitle))
                put("kind", "highlight")
                put("color", color)
                put("locator", locator(0.3))
                put("quote", quote)
                if (note != null) put("note", note)
            }
        val r = client.postJson("/api/v1/annotations", body.toString())
        annotationIds.getOrPut(author) { mutableListOf() }.add(id)
        return r
    }

    fun fixtureBytes(title: String): ByteArray = Fixtures.bytes(fixtureOf.getValue(title).first)
}
