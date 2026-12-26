package app.chuan

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.*
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val SHELL = "https://appassets.androidplatform.net"
private const val ENTRY = "$SHELL/assets/www/index.html"
private const val POLICY = "default-src 'none'; style-src 'self' 'unsafe-inline'; script-src 'self'; img-src 'self' data: blob:; font-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"

/** Trusted, local React chrome and a separate native webpage surface. No iframe or remote JS bridge. */
class BrowserActivity : ComponentActivity() {
    private lateinit var stack: FrameLayout
    private lateinit var shell: WebView
    private lateinit var pane: FrameLayout
    private lateinit var tabs: BrowserTabs
    private val records by lazy { Library.get(this).records() }
    private var viewport: PageBounds? = null
    private var fullscreen: Pair<View, WebChromeClient.CustomViewCallback>? = null
    private var shared = ""

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readShare(intent)
        val version = WebViewCompat.getCurrentWebViewPackage(this)?.versionName
            ?.substringBefore('.')?.toIntOrNull() ?: 0
        if (version < 111 || !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            setContentView(TextView(this).apply {
                setText(R.string.upgrade_webview)
                setPadding(56, 180, 56, 56)
                textSize = 18f
            })
            return
        }
        WebView.setWebContentsDebuggingEnabled(false)
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        WindowCompat.setDecorFitsSystemWindows(window, false)
        stack = FrameLayout(this)
        pane = FrameLayout(this).apply { visibility = View.GONE }
        shell = WebView(this).apply {
            isSaveEnabled = false
            setBackgroundColor(Color.TRANSPARENT)
            settings.apply {
                javaScriptEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_NO_CACHE
            }
        }
        stack.addView(shell)
        stack.addView(pane)
        stack.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> positionPane() }
        val root = FrameLayout(this).apply {
            setBackgroundColor(if (dark) Color.rgb(17, 19, 24) else Color.WHITE)
            addView(stack)
        }
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { target, insets ->
            val pad = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            target.setPadding(pad.left, pad.top, pad.right, pad.bottom)
            WindowInsetsCompat.CONSUMED
        }
        val assets = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        shell.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val result = if (request.method == "GET") assets.shouldInterceptRequest(request.url) else null
                if (result == null) return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), null)
                if (request.url.toString() == ENTRY) result.responseHeaders = mapOf("Content-Security-Policy" to POLICY)
                return result
            }
        }
        tabs = BrowserTabs(this, pane) { state ->
            // Only normalized state from BrowserPolicy, sent exclusively to the bundled UI.
            shell.evaluateJavascript("window.dispatchEvent(new CustomEvent('chuan-page',{detail:$state}))", null)
        }
        installBridge()
        onBackPressedDispatcher.addCallback(this) {
            if (fullscreen != null) leaveFullscreen()
            else if (!tabs.back()) shell.evaluateJavascript("window.chuanBack?.()") {
                if (it != "true") finish()
            }
        }
        setContentView(root)
        shell.loadUrl(ENTRY)
    }

    private fun positionPane() {
        val bounds = viewport ?: return
        if (stack.height <= 0) return
        val minimum = (44 * resources.displayMetrics.density).toInt()
        val (top, bottom) = bounds.margins(stack.height, minimum)
        val params = pane.layoutParams as FrameLayout.LayoutParams
        if (params.topMargin != top || params.bottomMargin != bottom) {
            params.topMargin = top
            params.bottomMargin = bottom
            pane.layoutParams = params
        }
        pane.visibility = if (top + bottom < stack.height) View.VISIBLE else View.GONE
    }

    private fun closePane() {
        viewport = null
        tabs.hide()
        pane.visibility = View.GONE
        shell.bringToFront()
    }

    private fun installBridge() {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(shell, "ChuanNative", setOf(SHELL)) { _, msg, origin, main, reply ->
                if (!main || origin.toString().trimEnd('/') != SHELL || msg.type != WebMessageCompat.TYPE_STRING)
                    return@addWebMessageListener
                val raw = msg.data?.takeIf { it.length <= 16384 } ?: return@addWebMessageListener
                val request = runCatching { JSONObject(raw) }.getOrNull() ?: return@addWebMessageListener
                if (request.optInt("version") != 1) return@addWebMessageListener
                val output = JSONObject().put("id", request.optLong("id"))
                lifecycleScope.launch {
                    try {
                        output.put("value", handle(request))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (request.optString("action") == "show") closePane()
                        output.put("error", (e as? BrowserError)?.message ?: "操作失败，请检查本机 WebView 或输入内容")
                    }
                    if (!isDestroyed && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER))
                        reply.postMessage(output.toString())
                }
            }
        }
    }

    private suspend fun handle(request: JSONObject): Any {
        return when (request.getString("op")) {
            "init" -> JSONObject().put("saved", JSONArray(records.all().map { it.json() }))
                .put("sources", JSONObject()).put("demo", false).put("textOnly", false)
            "notices" -> withContext(Dispatchers.IO) {
                listOf("www/liquid-glass-license.txt", "www/dependencies.md").joinToString("\n\n") {
                    assets.open(it).bufferedReader().use { file -> file.readText() }
                }
            }
            "takeShare" -> shared.also { shared = "" }
            "put" -> {
                val record = Bookmark.from(request.getJSONObject("record"), false)
                records.save(record)
                record.json()
            }
            "remove" -> { records.remove(request.getString("key")); true }
            "browser" -> {
                val action = request.getString("action")
                val network = Network.entries.single { it.id == request.getString("platform") }
                when (action) {
                    "show" -> {
                        val bounds = PageBounds(request.getDouble("top"), request.getDouble("bottom"))
                        val overlay = request.getBoolean("overlay")
                        val url = request.optString("post").takeIf { it.isNotEmpty() }
                        tabs.show(network, url, overlay)
                        viewport = bounds
                        positionPane()
                        if (overlay) shell.bringToFront() else pane.bringToFront()
                        fullscreen?.first?.bringToFront()
                    }
                    "reset" -> tabs.reset(network)
                    else -> tabs.command(network, action)
                }
                true
            }
            else -> throw BrowserError("浏览器不支持此操作")
        }
    }

    internal fun enterFullscreen(custom: View, callback: WebChromeClient.CustomViewCallback) {
        if (fullscreen != null) return callback.onCustomViewHidden()
        fullscreen = custom to callback
        custom.setBackgroundColor(Color.BLACK)
        stack.addView(custom, FrameLayout.LayoutParams(-1, -1))
        WindowCompat.getInsetsController(window, stack).hide(WindowInsetsCompat.Type.systemBars())
    }

    internal fun leaveFullscreen() {
        val (view, callback) = fullscreen ?: return
        fullscreen = null
        stack.removeView(view)
        WindowCompat.getInsetsController(window, stack).show(WindowInsetsCompat.Type.systemBars())
        callback.onCustomViewHidden()
    }

    internal fun showMessage(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    internal fun offerExternal(uri: Uri) {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this).setTitle("使用外部应用打开？").setMessage(uri.host)
            .setNegativeButton("取消", null)
            .setPositiveButton("继续") { _, _ ->
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)) }
                    .onFailure { showMessage("找不到可用的外部应用") }
            }.show()
    }

    private fun readShare(input: Intent) {
        if (input.action != Intent.ACTION_SEND || input.type != "text/plain") return
        shared = input.getCharSequenceExtra(Intent.EXTRA_TEXT)?.take(4096)?.toString().orEmpty()
        setIntent(Intent(Intent.ACTION_MAIN))
        if (::shell.isInitialized) shell.evaluateJavascript("window.dispatchEvent(new Event('chuan-share'))", null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        leaveFullscreen()
        readShare(intent)
    }

    override fun onPause() {
        if (::tabs.isInitialized) tabs.pause(true)
        if (::shell.isInitialized) shell.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::shell.isInitialized) shell.onResume()
        if (::tabs.isInitialized) tabs.pause(false)
    }

    override fun onDestroy() {
        leaveFullscreen()
        if (::tabs.isInitialized) tabs.destroy()
        if (::shell.isInitialized) {
            stack.removeView(shell)
            shell.destroy()
        }
        super.onDestroy()
    }
}
