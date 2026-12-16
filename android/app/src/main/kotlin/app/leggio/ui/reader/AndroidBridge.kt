package app.leggio.ui.reader

import android.webkit.JavascriptInterface
import android.webkit.WebView
import app.leggio.AppContainer
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

const val READER_HOST = "appassets.androidplatform.net"
const val READER_ORIGIN = "https://$READER_HOST"

/** Kotlin side of AndroidHost (web/reader/PROTOCOL.md): runs [BridgeDispatcher] on a worker thread. */
class AndroidBridge(
    private val container: AppContainer,
    webView: WebView,
    openBookId: String,
    private val onChrome: (theme: String, title: String) -> Unit = { _, _ -> },
) {
    private val webViewRef = WeakReference(webView)
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
    private val dispatcher =
        BridgeDispatcher(
            OrgJson,
            openBookId,
            container.data.books,
            container.reading,
            container.annotations,
            container.colorLabels,
            container.readerSettings,
        )

    /** Marks the book as opened (to read becomes reading), off the main thread. */
    fun markOpened(bookId: String) {
        worker.execute { runCatching { container.reading.open(bookId) } }
    }

    fun close() {
        worker.shutdown()
    }

    @JavascriptInterface
    fun postMessage(json: String) {
        runCatching { worker.execute { handle(json) } }
    }

    /** Internal app-shell callback (not a host message): the reading theme or the title changed. */
    @JavascriptInterface
    fun leggioChrome(
        theme: String,
        title: String,
    ) {
        webViewRef.get()?.post { onChrome(theme, title) }
    }

    private fun handle(json: String) {
        val reply = dispatcher.handle(json) ?: return
        val webView = webViewRef.get() ?: return
        val script = "window.__leggioAndroidReceive(" + JSONObject.quote(reply) + ")"
        webView.post { webView.evaluateJavascript(script, null) }
    }
}
