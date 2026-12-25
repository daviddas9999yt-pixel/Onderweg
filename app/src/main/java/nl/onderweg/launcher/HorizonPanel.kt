package nl.onderweg.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Het thema "Levende horizon": precies de ontwerppagina (assets/horizon/index.html),
 * maar gevoed met echte tijd, zon, snelheid en weer. De pagina kiest zelf heel of half scherm
 * aan de vorm van het venster, en tekent zuinig zodat Waze ernaast soepel blijft.
 */
object HorizonWeb {
    @SuppressLint("StaticFieldLeak")
    private var view: WebView? = null
    private var lastJson: String? = null
    private var tapHandler: (String) -> Unit = {}
    private var longHandler: (String) -> Unit = {}

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    fun get(ctx: Context): WebView = view ?: WebView(ctx).also { w ->
        w.setBackgroundColor(Color.rgb(10, 18, 32))
        w.isVerticalScrollBarEnabled = false
        w.isHorizontalScrollBarEnabled = false
        w.overScrollMode = View.OVER_SCROLL_NEVER
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true // onthoudt waar je in het landschap was
        w.settings.allowContentAccess = false
        w.settings.setSupportZoom(false)
        w.settings.mediaPlaybackRequiresUserGesture = true
        w.addJavascriptInterface(object {
            @JavascriptInterface fun tap(id: String) { w.post { tapHandler(id) } }
            @JavascriptInterface fun longTap(id: String) { w.post { longHandler(id) } }
        }, "Android")
        w.webViewClient = object : WebViewClient() {
            // De pagina is helemaal lokaal; nergens anders heen navigeren.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun onPageFinished(view: WebView, url: String) { lastJson?.let { push(it) } }
        }
        w.loadUrl("file:///android_asset/horizon/index.html")
        view = w
    }

    fun handlers(onTap: (String) -> Unit, onLongTap: (String) -> Unit) { tapHandler = onTap; longHandler = onLongTap }

    fun push(json: String) {
        lastJson = json
        view?.evaluateJavascript("window.ow&&ow.set($json)", null)
    }

    /** Niet zichtbaar: helemaal stilzetten (geen tekenwerk, geen rekenwerk). */
    fun pause() { view?.onPause() }
    fun resume() { view?.onResume() }
}

@Composable
fun HorizonPanel(json: String, visible: Boolean, onTap: (String) -> Unit, onLongTap: (String) -> Unit) {
    val ctx = LocalContext.current
    val tap by rememberUpdatedState(onTap)
    val long by rememberUpdatedState(onLongTap)
    HorizonWeb.handlers({ tap(it) }, { long(it) })
    LaunchedEffect(json) { HorizonWeb.push(json) }
    LaunchedEffect(visible) { if (visible) HorizonWeb.resume() else HorizonWeb.pause() }
    DisposableEffect(Unit) { onDispose { HorizonWeb.pause() } }
    AndroidView(
        factory = { HorizonWeb.get(ctx.applicationContext).also { (it.parent as? android.view.ViewGroup)?.removeView(it) } },
        modifier = Modifier.fillMaxSize(),
        update = { it.visibility = if (visible) View.VISIBLE else View.GONE },
    )
}
