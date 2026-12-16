package app.leggio.server.steps

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.server.support.ServerWorld
import app.leggio.server.support.ServerWorld.t
import io.cucumber.java.en.Given
import io.cucumber.java.en.Then
import io.cucumber.java.en.When
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals

/** US-3.08: events over the WebSocket. */
class EventSteps {
    private var bookId = ""

    @Given("{string} is open on the phone and in a browser connected as the admin")
    fun openEverywhere(title: String) {
        assertEquals("Dracula", title)
        bookId = t.phone.importFixture("dracula.epub").id
        val admin = ServerWorld.enterAsAdmin("Admin browser")
        ServerWorld.admin = admin
        ServerWorld.sockets += admin.events()
    }

    @Given("another browser is connected as the admin without {string} open")
    fun anotherBrowser(title: String) {
        assertEquals("Dracula", title)
        ServerWorld.sockets += ServerWorld.enterAsAdmin("Second browser").events()
    }

    @When("I highlight text in {string} on the phone")
    fun highlightOnPhone(title: String) {
        assertEquals("Dracula", title)
        val now = t.clock.now()
        val saved =
            t.phone.saveAnnotation(
                Annotation(
                    id = "ann-phone-1",
                    bookId = bookId,
                    profileId = OWNER_PROFILE_ID,
                    kind = AnnotationKind.HIGHLIGHT,
                    color = 2,
                    locatorJson = """{"cfi":"epubcfi(/6/6!/4/2)"}""",
                    quote = "The castle is a veritable prison",
                    note = null,
                    createdAt = now,
                    updatedAt = now,
                    deletedAt = null,
                    updatedByDeviceId = "local",
                ),
            )
        ServerWorld.annotationId = saved.id
    }

    @Then("both of the admin's browsers receive {string}")
    fun bothReceive(name: String) {
        assertEquals(2, ServerWorld.sockets.size)
        ServerWorld.sockets.forEach { socket ->
            val frame = socket.awaitEvent(name, 3_000)
            assertEquals("event", frame.type)
            assertEquals(
                ServerWorld.annotationId,
                frame.payload.jsonObject["id"]!!
                    .jsonPrimitive.content,
            )
            assertEquals(
                "The castle is a veritable prison",
                frame.payload.jsonObject["quote"]!!
                    .jsonPrimitive.content,
            )
        }
    }
}
