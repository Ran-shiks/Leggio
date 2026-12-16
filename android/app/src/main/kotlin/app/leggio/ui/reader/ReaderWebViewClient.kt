package app.leggio.ui.reader

import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import app.leggio.AppContainer
import app.leggio.core.model.BookFormat
import java.io.File
import java.io.SequenceInputStream

/**
 * Serves the packaged web reader (`/assets/web/...`) and the book file (`/books/<id>`, with Range support);
 * every other request is refused (the app never touches the network).
 */
class ReaderWebViewClient(
    context: Context,
    private val container: AppContainer,
    private val onRenderGone: () -> Unit = {},
) : WebViewClient() {
    override fun onRenderProcessGone(
        view: WebView,
        detail: android.webkit.RenderProcessGoneDetail,
    ): Boolean {
        onRenderGone()
        return true
    }

    private val assets =
        WebViewAssetLoader
            .Builder()
            .setDomain("appassets.androidplatform.net")
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()

    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse? {
        val url = request.url
        if (url.scheme != "https" || url.host != "appassets.androidplatform.net") return refused()
        val path = url.path.orEmpty()
        if (path.startsWith("/books/")) return book(path.removePrefix("/books/"), request)
        val response = assets.shouldInterceptRequest(url) ?: return refused(404)
        return if (path.contains("worker") && path.endsWith(".mjs")) withShim(response) else response
    }

    private fun withShim(response: WebResourceResponse) =
        WebResourceResponse(
            response.mimeType,
            response.encoding,
            SequenceInputStream(COMPAT_SHIM.byteInputStream(), response.data),
        )

    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean {
        // Book sections are blob: iframes of our own origin; anything else (links, other origins) is cancelled.
        val uri = request.url
        val allowed =
            isOwn(uri) ||
                (uri.scheme == "blob" && isOwn(android.net.Uri.parse(uri.schemeSpecificPart))) ||
                uri.toString() == "about:blank"
        return !allowed
    }

    private fun isOwn(uri: android.net.Uri) = uri.scheme == "https" && uri.host == READER_HOST

    private fun book(
        bookId: String,
        request: WebResourceRequest,
    ): WebResourceResponse {
        val book = container.data.books.get(bookId) ?: return refused(404)
        if (!container.data.fileStore.exists(book.filePath)) return refused(404)
        val file = File(book.filePath)
        if (!file.isFile) return refused(404)
        val mime = if (book.format == BookFormat.PDF) "application/pdf" else "application/epub+zip"
        val range =
            request.requestHeaders.entries
                .firstOrNull { it.key.equals("Range", ignoreCase = true) }
                ?.value
        return fileResponse(file, mime, range)
    }

    private fun refused(status: Int = 403) = WebResourceResponse("text/plain", "utf-8", status, "Refused", emptyMap(), "".byteInputStream())
}
