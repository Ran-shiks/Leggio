package app.leggio.server.steps

import app.leggio.core.model.Annotation
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.server.support.ServerWorld
import app.leggio.server.support.ServerWorld.t
import app.leggio.server.testing.TestEventSocket
import app.leggio.server.testing.TestResponse
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals

/** US-5.01 (server scenario): each queued change is applied once, however often the browser resends it. */
class SyncOnceSteps {
    private var bookId = ""
    private var watcher: TestEventSocket? = null
    private var body = ""
    private var firstAnswer: TestResponse? = null
    private var secondAnswer: TestResponse? = null
    private var changedAt = 0L

    @Given("{string} is open in a browser connected as the admin")
    fun openInBrowser(title: String) {
        assertEquals("Dracula", title)
        ServerWorld.start()
        bookId = t.phone.importFixture("dracula.epub").id
        ServerWorld.admin = ServerWorld.enterAsAdmin("Admin browser")
        // a second browser of the same profile tells us how many times the phone side was told about a change
        watcher = ServerWorld.enterAsAdmin("Second browser").events()
    }

    private fun syncBody(opId: String): String {
        changedAt = t.clock.now()
        return """{"ops":[{"opId":"$opId","type":"annotation.upsert","clientUpdatedAt":$changedAt,"payload":{
            "id":"ann-$opId","bookId":"$bookId","kind":"highlight","color":2,
            "locator":{"v":1,"kind":"range","epub":{"cfi":"epubcfi(/6/6!/4/2)"},"pdf":null,"progression":0.45},
            "quote":"The castle is a veritable prison","note":"first note",
            "createdAt":$changedAt,"updatedAt":$changedAt,"deletedAt":null}}]}"""
    }

    private fun status(r: TestResponse): String =
        r
            .json()
            .jsonObject["results"]!!
            .jsonArray
            .single()
            .jsonObject["status"]!!
            .jsonPrimitive.content

    @Given("the browser sends a sync request with the change {string}")
    fun browserSendsChange(opId: String) {
        body = syncBody(opId)
        val r = ServerWorld.adminClient().sync(body)
        assertEquals(200, r.status, r.text)
        assertEquals("applied", status(r), r.text)
        firstAnswer = r
        // the phone edits the note afterwards: a second application of the old change must not bring the old text back
        val stored = checkNotNull(t.repos.annotations.get("ann-$opId")) { "the change was not stored" }
        assertEquals("first note", stored.note)
        assertEquals(OWNER_PROFILE_ID, stored.profileId)
    }

    @When("it sends the same change {string} again")
    fun sendsAgain(opId: String) {
        watcher!!.awaitEvent("annotation.changed", 3_000)
        val r = ServerWorld.adminClient().sync(body)
        assertEquals(200, r.status, r.text)
        secondAnswer = r
    }

    @Then("the change is applied only once")
    fun appliedOnlyOnce() {
        assertEquals("duplicate", status(checkNotNull(secondAnswer)), secondAnswer!!.text)
        val stored: List<Annotation> = t.repos.annotations.list(bookId, OWNER_PROFILE_ID, includeDeleted = true)
        assertEquals(1, stored.size, "the annotation exists once: $stored")
        assertEquals("first note", stored.single().note)
        assertEquals(changedAt, stored.single().updatedAt)
        Thread.sleep(300)
        val events = watcher!!.frames.count { it.name == "annotation.changed" }
        assertEquals(1, events, "only the first sending publishes a change: ${watcher!!.frames.map { it.name }}")
    }
}
