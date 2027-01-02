package app.chuan

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.RectF
import android.os.Build
import android.view.MotionEvent
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.graphics.Insets
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject

internal const val SHELL_ORIGIN = "https://appassets.androidplatform.net"
internal const val SHELL_DOCUMENT = "$SHELL_ORIGIN/assets/Chuan-Brand.html"

internal fun allowLiveImage(raw: String): Boolean {
    val url = secure(raw) ?: return false
    return url.host == "pbs.twimg.com" && url.fragment == null &&
        url.encodedPath.matches(Regex("/(?:profile_images|sticky|media|ext_tw_video_thumb|amplify_video_thumb|tweet_video_thumb|card_img)/[A-Za-z0-9_./-]+")) &&
        url.querySize <= 2 && url.queryParameterNames.all { it == "format" || it == "name" } &&
        (0 until url.querySize).all { url.queryParameterValue(it)?.matches(Regex("[A-Za-z0-9_-]{1,16}")) == true }
}

/** This view only hosts the bundled UI. Website documents use separate, unbridged profiles. */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
internal class LiveShell(context: Context, private val receive: (JSONObject) -> Unit) : WebView(context) {
    private val local = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context)).build()
    private val emulated = Build.HARDWARE in setOf("ranchu", "goldfish") &&
        Build.SUPPORTED_ABIS.firstOrNull() in setOf("x86", "x86_64")
    private val source = "$SHELL_DOCUMENT?live=1" + if (emulated) "&glass=css" else ""
    private var passThrough = false
    private val controls = mutableListOf<RectF>()
    private var ready = false

    init {
        setBackgroundColor(Color.TRANSPARENT)
        isSaveEnabled = false
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        setDownloadListener { _, _, _, _, _ -> }
        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage) = true
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val address = request.url.toString()
                if (request.method == "GET") {
                    if (request.isForMainFrame && address == source) local.shouldInterceptRequest(request.url)?.let { return it }
                    if (!request.isForMainFrame && allowLiveImage(address)) return null
                }
                return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), null)
            }
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(this, "chuanLive", setOf(SHELL_ORIGIN)) { sender, msg, origin, main, _ ->
                if (!main || sender !== this || origin.toString().trimEnd('/') != SHELL_ORIGIN ||
                    url != source || msg.type != WebMessageCompat.TYPE_STRING) return@addWebMessageListener
                val raw = msg.data?.takeIf { it.length <= 2048 } ?: return@addWebMessageListener
                val command = runCatching { JSONObject(raw) }.getOrNull() ?: return@addWebMessageListener
                if (command.optString("type") == "ready") ready = true
                if (ready) receive(command)
            }
        } else {
            destroy()
            throw BrowserError("请更新 Android System WebView 后重试")
        }
    }

    fun start() = loadUrl(source)

    fun send(event: JSONObject) {
        if (ready && url == source) {
            val payload = JSONObject.quote(event.toString())
            evaluateJavascript("window.dispatchEvent(new CustomEvent('chuan-live',{detail:JSON.parse($payload)}));void 0", null)
        }
    }

    fun insets(area: Insets, ime: Boolean) {
        if (!ready || url != source) return
        evaluateJavascript("""
            (function(){
              const root = document.documentElement;
              for (const [side,value] of Object.entries({top:${area.top},bottom:${area.bottom},left:${area.left},right:${area.right}}))
                root.style.setProperty('--android-'+side,(value/devicePixelRatio)+'px');
              root.toggleAttribute('data-native-ime', $ime);
              window.dispatchEvent(new Event('chuan-layout'));
            })()
        """.trimIndent(), null)
    }

    fun routeTouches(nativePage: Boolean, bounds: JSONArray?) {
        controls.clear()
        if (bounds != null) for (i in 0 until minOf(bounds.length(), 8)) {
            val rect = bounds.optJSONArray(i) ?: continue
            if (rect.length() == 4) controls += RectF(
                rect.optInt(0).toFloat(), rect.optInt(1).toFloat(),
                rect.optInt(2).toFloat(), rect.optInt(3).toFloat()
            )
        }
        passThrough = nativePage && controls.isNotEmpty()
    }

    // Let Android route the whole gesture to the official page below a transparent region.
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (passThrough && event.actionMasked == MotionEvent.ACTION_DOWN &&
            controls.none { it.contains(event.x, event.y) }) return false
        return super.dispatchTouchEvent(event)
    }

    fun escape(whenUnhandled: () -> Unit) {
        if (!ready || url != source) return whenUnhandled()
        evaluateJavascript("!window.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape', cancelable:true}))") {
            if (it != "true" && ready) whenUnhandled()
        }
    }

    fun close() {
        ready = false
        destroy()
    }
}
