package app.leggio.server.testing

import app.leggio.server.ServerJson
import app.leggio.server.api.ApiPaths
import app.leggio.server.api.EventFrame
import kotlinx.serialization.json.JsonElement
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletionStage
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

class TestResponse(
    val status: Int,
    val headers: Map<String, List<String>>,
    val body: ByteArray,
) {
    val text: String get() = body.toString(Charsets.UTF_8)

    fun header(name: String): String? =
        headers.entries
            .firstOrNull { it.key.equals(name, ignoreCase = true) }
            ?.value
            ?.firstOrNull()

    fun json(): JsonElement = ServerJson.parseToJsonElement(text)

    /** `error.code` of an error body, or null. */
    fun errorCode(): String? =
        runCatching {
            (json() as kotlinx.serialization.json.JsonObject)["error"]
                ?.let { (it as kotlinx.serialization.json.JsonObject)["code"] }
                ?.let { (it as kotlinx.serialization.json.JsonPrimitive).content }
        }.getOrNull()
}

/**
 * A browser stand-in: plain JDK HTTP client, one cookie jar per instance (the `leggio_session` cookie is kept and
 * sent by itself), and a fixed client address sent as `X-Test-Remote-Addr` (honoured only by servers from
 * [TestServerFactory]). Paths are absolute ("/api/v1/books").
 */
class TestClient(
    private val baseUrl: String,
    val remoteAddress: String,
) {
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()

    /** Value of the `leggio_session` cookie, null if none. Set it to copy a session between clients. */
    var sessionCookie: String? = null

    /** Cookie attributes of the last `Set-Cookie` for the session, e.g. to check HttpOnly and SameSite=Strict. */
    var lastSetCookie: String? = null
        private set

    fun get(
        path: String,
        headers: Map<String, String> = emptyMap(),
    ) = send("GET", path, null, null, headers)

    fun delete(path: String) = send("DELETE", path, null, null)

    fun postJson(
        path: String,
        json: String = "{}",
    ) = send("POST", path, json.toByteArray(), "application/json")

    fun putJson(
        path: String,
        json: String,
    ) = send("PUT", path, json.toByteArray(), "application/json")

    fun patchJson(
        path: String,
        json: String,
    ) = send("PATCH", path, json.toByteArray(), "application/json")

    fun putBytes(
        path: String,
        bytes: ByteArray,
        contentType: String,
    ) = send("PUT", path, bytes, contentType)

    /** `GET` with `Range: bytes=from-to`. */
    fun getRange(
        path: String,
        from: Long,
        to: Long,
    ) = get(path, mapOf("Range" to "bytes=$from-$to"))

    /** `POST /books` as multipart: part `file` (and `shelfId` when given). */
    fun upload(
        fileName: String,
        bytes: ByteArray,
        shelfId: String? = null,
        path: String = ApiPaths.BOOKS,
    ): TestResponse {
        val boundary = "----leggio" + UUID.randomUUID().toString().replace("-", "")
        val out = java.io.ByteArrayOutputStream()

        fun write(text: String) = out.write(text.toByteArray())
        if (shelfId != null) {
            write("--$boundary\r\nContent-Disposition: form-data; name=\"shelfId\"\r\n\r\n$shelfId\r\n")
        }
        write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$fileName\"\r\n")
        write("Content-Type: application/octet-stream\r\n\r\n")
        out.write(bytes)
        write("\r\n--$boundary--\r\n")
        return send("POST", path, out.toByteArray(), "multipart/form-data; boundary=$boundary")
    }

    /** T5 `POST /sync` with a raw JSON body (`SyncRequestDto`). */
    fun sync(json: String) = postJson(ApiPaths.SYNC, json)

    /** T5 `GET /backup`: the .zip bytes are in `body`. */
    fun backup() = get(ApiPaths.BACKUP)

    /** T5 `POST /backup/restore`: the body is the .zip itself, `Content-Type: application/zip`. */
    fun restore(zip: ByteArray) = send("POST", ApiPaths.BACKUP_RESTORE, zip, "application/zip")

    /** `POST /auth/join`. Returns the raw response; on 200 the session cookie is now in [sessionCookie]. */
    fun join(
        code: String,
        name: String? = null,
        label: String? = name,
        deviceId: String? = null,
        deviceSecret: String? = null,
    ): TestResponse {
        val fields =
            listOfNotNull(
                "\"code\":\"$code\"",
                name?.let { "\"name\":\"$it\"" },
                label?.let { "\"label\":\"$it\"" },
                deviceId?.let { "\"deviceId\":\"$it\"" },
                deviceSecret?.let { "\"deviceSecret\":\"$it\"" },
            )
        return postJson(ApiPaths.AUTH_JOIN, "{${fields.joinToString(",")}}")
    }

    /** Opens `/api/v1/events` with this client's cookie and address. Close it in an `After` hook. */
    fun events(): TestEventSocket = TestEventSocket(http, baseUrl.replace("http://", "ws://") + ApiPaths.EVENTS, headers())

    private fun headers(): Map<String, String> =
        buildMap {
            put("X-Test-Remote-Addr", remoteAddress)
            sessionCookie?.let { put("Cookie", "${ApiPaths.SESSION_COOKIE}=$it") }
        }

    private fun send(
        method: String,
        path: String,
        body: ByteArray?,
        contentType: String?,
        extra: Map<String, String> = emptyMap(),
    ): TestResponse {
        val builder =
            HttpRequest
                .newBuilder(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(30))
                .method(method, if (body == null) HttpRequest.BodyPublishers.noBody() else HttpRequest.BodyPublishers.ofByteArray(body))
        headers().forEach { (k, v) -> builder.header(k, v) }
        contentType?.let { builder.header("Content-Type", it) }
        extra.forEach { (k, v) -> builder.header(k, v) }
        val response = http.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray())
        response.headers().allValues("set-cookie").firstOrNull { it.startsWith("${ApiPaths.SESSION_COOKIE}=") }?.let {
            lastSetCookie = it
            val value = it.substringAfter('=').substringBefore(';')
            sessionCookie = value.ifEmpty { null }
        }
        return TestResponse(response.statusCode(), response.headers().map(), response.body())
    }
}

/** A WebSocket to `/api/v1/events` that collects every frame. */
class TestEventSocket internal constructor(
    http: HttpClient,
    url: String,
    headers: Map<String, String>,
) {
    private val received = CopyOnWriteArrayList<String>()

    @Volatile
    var closeCode: Int? = null
        private set

    @Volatile
    var failure: Throwable? = null
        private set

    private val socket: WebSocket

    init {
        val listener =
            object : WebSocket.Listener {
                private val buffer = StringBuilder()

                override fun onText(
                    webSocket: WebSocket,
                    data: CharSequence,
                    last: Boolean,
                ): CompletionStage<*>? {
                    buffer.append(data)
                    if (last) {
                        received += buffer.toString()
                        buffer.setLength(0)
                    }
                    webSocket.request(1)
                    return null
                }

                override fun onClose(
                    webSocket: WebSocket,
                    statusCode: Int,
                    reason: String,
                ): CompletionStage<*>? {
                    closeCode = statusCode
                    return null
                }

                override fun onError(
                    webSocket: WebSocket,
                    error: Throwable,
                ) {
                    failure = error
                }
            }
        val builder = http.newWebSocketBuilder()
        headers.forEach { (k, v) -> builder.header(k, v) }
        socket = builder.buildAsync(URI.create(url), listener).get(5, TimeUnit.SECONDS)
    }

    /** Frames received so far, parsed. */
    val frames: List<EventFrame> get() = received.map { ServerJson.decodeFromString<EventFrame>(it) }

    /** Waits until a frame named [name] has arrived (including earlier ones) and returns it; fails after [timeoutMs]. */
    fun awaitEvent(
        name: String,
        timeoutMs: Long = 2_000,
    ): EventFrame {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            frames.firstOrNull { it.name == name }?.let { return it }
            Thread.sleep(20)
        }
        error("no event $name within $timeoutMs ms; got ${frames.map { it.name }}")
    }

    fun send(text: String) {
        socket.sendText(text, true).get(5, TimeUnit.SECONDS)
    }

    /** [clientTime] = the browser's clock for the offset measurement (T5); null sends none, like T3/T4 clients. */
    fun heartbeat(
        bookId: String? = null,
        clientTime: Long? = null,
    ) = send(
        ServerJson.encodeToString(
            app.leggio.server.api.HeartbeatFrame
                .serializer(),
            app.leggio.server.api
                .HeartbeatFrame(bookId = bookId, clientTime = clientTime),
        ),
    )

    fun close() {
        runCatching { socket.sendClose(WebSocket.NORMAL_CLOSURE, "bye").get(2, TimeUnit.SECONDS) }
    }
}
