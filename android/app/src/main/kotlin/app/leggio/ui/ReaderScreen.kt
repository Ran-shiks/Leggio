package app.leggio.ui

import android.annotation.SuppressLint
import android.view.GestureDetector
import android.view.MotionEvent
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import app.leggio.AppContainer
import app.leggio.R
import app.leggio.ui.reader.AndroidBridge
import app.leggio.ui.reader.COMPAT_SHIM
import app.leggio.ui.reader.READER_ORIGIN
import app.leggio.ui.reader.ReaderWebViewClient
import app.leggio.ui.theme.ReaderDarkBackground
import app.leggio.ui.theme.ReaderDarkText
import app.leggio.ui.theme.ReaderLightBackground
import app.leggio.ui.theme.ReaderLightText
import app.leggio.ui.theme.ReaderSepiaBackground
import app.leggio.ui.theme.ReaderSepiaText

private const val EDGE_FRACTION = 0.25f

private fun WebView.turnPage(forward: Boolean) {
    val id = if (forward) "next-page" else "prev-page"
    evaluateJavascript("(function(){var b=document.querySelector('[data-testid=\"$id\"]');if(b)b.click()})()", null)
}

/** Colours of the reading theme (Light, Sepia, Dark): the app bars of the reader use these, not the app theme. */
private class ReadingColors(
    val background: Color,
    val text: Color,
)

private fun readingColors(theme: String) =
    when (theme) {
        "dark" -> ReadingColors(ReaderDarkBackground, ReaderDarkText)
        "sepia" -> ReadingColors(ReaderSepiaBackground, ReaderSepiaText)
        else -> ReadingColors(ReaderLightBackground, ReaderLightText)
    }

private fun WebView.click(testId: String) {
    evaluateJavascript("(function(){var b=document.querySelector('[data-testid=\"$testId\"]');if(b)b.click()})()", null)
}

/** The reader screen: a WebView running the shared web reader (see the design notes "Reader hosting"). */
@Composable
fun ReaderScreen(
    bookId: String,
    container: AppContainer,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val holder = remember { arrayOfNulls<Pair<WebView, AndroidBridge>>(1) }
    DisposableEffect(Unit) {
        onDispose {
            holder[0]?.let { (view, bridge) ->
                bridge.close()
                view.destroy()
            }
            holder[0] = null
        }
    }
    var theme by remember { mutableStateOf("light") }
    var title by remember { mutableStateOf("") }
    var barsShown by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val toggleBars by rememberUpdatedState({ barsShown = !barsShown })
    val colors = readingColors(theme)

    val view = LocalView.current
    LaunchedEffect(barsShown) {
        val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        if (barsShown) controller.show(WindowInsetsCompat.Type.systemBars()) else controller.hide(WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(Unit) {
        onDispose {
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding()
            .testTag("reader-screen"),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize().testTag("reader-webview"),
            factory = {
                createReaderWebView(
                    context,
                    container,
                    bookId,
                    onBack,
                    onChrome = { newTheme, newTitle ->
                        if (newTheme.isNotEmpty()) theme = newTheme
                        title = newTitle
                    },
                ) { toggleBars() }
                    .also {
                        holder[0] = it
                        webView = it.first
                    }.first
            },
        )
        AnimatedVisibility(barsShown, Modifier.align(Alignment.TopCenter)) {
            ReaderTopBar(title, colors, onBack, webView)
        }
        if (!barsShown) {
            // A 36 dp scrim inside a 48 dp touch area, only in the top-start corner: page-turn edge taps elsewhere are untouched.
            val backDescription = stringResource(R.string.reader_back_library)
            IconButton(
                onClick = onBack,
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .testTag("reader-back-library")
                        .semantics { contentDescription = backDescription },
            ) {
                Box(
                    Modifier.size(36.dp).background(colors.background.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        null,
                        Modifier.size(20.dp),
                        tint = colors.text,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderTopBar(
    title: String,
    colors: ReadingColors,
    onBack: () -> Unit,
    webView: WebView?,
) {
    Row(
        Modifier.fillMaxWidth().background(colors.background).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("reader-back")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.reader_back), tint = colors.text)
        }
        Text(
            title,
            Modifier.weight(1f).padding(start = 4.dp),
            color = colors.text,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = { webView?.click("toc-button") }, modifier = Modifier.testTag("reader-contents")) {
            Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, stringResource(R.string.reader_contents), tint = colors.text)
        }
        IconButton(onClick = { webView?.click("search-button") }, modifier = Modifier.testTag("reader-search")) {
            Icon(Icons.Rounded.Search, stringResource(R.string.search_action), tint = colors.text)
        }
        IconButton(onClick = { webView?.click("settings-button") }, modifier = Modifier.testTag("reader-display")) {
            val description = stringResource(R.string.reader_display_settings)
            Text(
                stringResource(R.string.reader_display_symbol),
                Modifier.semantics { contentDescription = description },
                color = colors.text,
                style = MaterialTheme.typography.titleLarge,
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
private fun createReaderWebView(
    context: android.content.Context,
    container: AppContainer,
    bookId: String,
    onRenderGone: () -> Unit,
    onChrome: (theme: String, title: String) -> Unit,
    onCentreTap: () -> Unit,
): Pair<WebView, AndroidBridge> {
    val webView = WebView(context)
    webView.layoutParams =
        android.view.ViewGroup.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
        )
    webView.settings.apply {
        javaScriptEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        domStorageEnabled = false
        setSupportZoom(false)
        setGeolocationEnabled(false)
    }
    webView.webViewClient = ReaderWebViewClient(context.applicationContext, container, onRenderGone)
    val bridge = AndroidBridge(container, webView, bookId, onChrome)
    webView.addJavascriptInterface(bridge, "AndroidBridge")
    bridge.markOpened(bookId)

    // Touches always reach the web page (swipes turn pages there, text selection and its buttons work). A tap that
    // is not on a control, a highlight or a selection also tells us the zone: edges turn the page, the centre shows the bars.
    val gestures =
        GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    val density = webView.resources.displayMetrics.density
                    val x = e.x
                    val width = webView.width
                    val script = "(function(){var f=window.__leggioTapIsPage;return !!f&&f(${x / density},${e.y / density})})()"
                    webView.evaluateJavascript(script) { onPage ->
                        if (onPage == "true") {
                            when {
                                x >= width * (1 - EDGE_FRACTION) -> webView.turnPage(true)
                                x <= width * EDGE_FRACTION -> webView.turnPage(false)
                                else -> onCentreTap()
                            }
                        }
                    }
                    return false
                }
            },
        )
    webView.setOnTouchListener { _, event ->
        gestures.onTouchEvent(event)
        false
    }
    installCompatShims(webView)
    webView.loadUrl("$READER_ORIGIN/assets/web/index.html?book=$bookId")
    return webView to bridge
}

/**
 * Older system WebViews lack APIs pdf.js 6 calls (see COMPAT_SHIM).
 * The shim runs at document start, only for our origin.
 */
private fun installCompatShims(webView: WebView) {
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
    WebViewCompat.addDocumentStartJavaScript(webView, COMPAT_SHIM, setOf(READER_ORIGIN))
}
