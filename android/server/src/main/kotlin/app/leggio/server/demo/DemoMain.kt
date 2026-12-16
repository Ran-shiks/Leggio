package app.leggio.server.demo

import app.leggio.server.testing.TestServer
import app.leggio.server.testing.TestServerFactory
import app.leggio.server.testing.TestServerOptions
import java.io.File
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** The code of the demo server, fixed so `@web` tests can type it. */
const val DEMO_CODE = "482913"
const val DEMO_PORT = 18080

/** Fills a demo server with the books of features/fixtures/generated and the library of the web stories. */
object DemoData {
    /** "Dracula", "Emma", "Frankenstein", "Thinking in Systems", shelf "Novels" (Dracula, Emma), shelf "Study". */
    fun seed(server: TestServer) {
        val phone = server.phone
        val dracula = phone.importFixture("dracula.epub")
        val emma = phone.importFixture("emma.epub")
        phone.importFixture("frankenstein.pdf")
        phone.importFixture("thinking-in-systems.pdf")
        val novels = phone.createShelf("Novels")
        phone.createShelf("Study")
        server.deps.shelves.setBookShelves(dracula.id, listOf(novels.id))
        server.deps.shelves.setBookShelves(emma.id, listOf(novels.id))
    }
}

/**
 * `:server:run --args="--demo [--port N] [--web-root DIR] [--code NNNNNN]"`. Runs the real server over in-memory
 * storage with demo data and the `/__demo` control routes (see the design notes). Stops with Ctrl+C.
 */
fun main(args: Array<String>) {
    require("--demo" in args) { "only demo mode exists on the PC: pass --demo" }

    fun option(
        name: String,
        default: String,
    ) = args.indexOf(name).takeIf { it >= 0 }?.let { args[it + 1] } ?: default
    val webRoot = File(option("--web-root", File("web").absolutePath))
    val server =
        TestServerFactory
            .create(
                TestServerOptions(
                    code = option("--code", DEMO_CODE),
                    port = option("--port", DEMO_PORT.toString()).toInt(),
                    webRoot = webRoot,
                    demo = true,
                    // "Stop server" in the browser ends the demo process.
                    onStopRequested = { thread(isDaemon = false) { exitProcess(0) } },
                ),
            ).start()
    DemoData.seed(server)
    println("Leggio demo server on ${server.baseUrl} (code ${server.accessCode})")
    Thread.currentThread().join()
}
