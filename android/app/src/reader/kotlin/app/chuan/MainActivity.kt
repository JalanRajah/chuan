package app.chuan

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import androidx.core.net.toUri
import androidx.core.content.edit
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.webkit.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val ORIGIN = "https://appassets.androidplatform.net"
private const val ENTRY = "$ORIGIN/assets/www/index.html"
private const val CSP = "default-src 'none'; style-src 'self' 'unsafe-inline'; script-src 'self'; img-src 'self' data: blob:; media-src 'self' blob:; connect-src 'self'; font-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"
private const val VIDEO = "/following-video/"
private val platforms = listOf("ig", "x")

class MainActivity : ComponentActivity() {
    private var web: WebView? = null
    private val records by lazy { Library.get(this).records() }
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private val tested = mutableMapOf<String, Source>()
    private val media = FollowingMedia()
    private lateinit var sessions: SessionBrowser
    private var pendingShare = ""
    private var exitPlayer: (() -> Unit)? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        acceptShare(intent)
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
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val view = WebView(this)
        web = view
        view.setBackgroundColor(if (dark) Color.rgb(17, 19, 24) else Color.WHITE)
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        val container = FrameLayout(this).apply {
            setBackgroundColor(if (dark) Color.rgb(17, 19, 24) else Color.WHITE)
            addView(view)
        }
        ViewCompat.setOnApplyWindowInsetsListener(container) { target, insets ->
            val padding = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            target.setPadding(padding.left, padding.top, padding.right, padding.bottom)
            WindowInsetsCompat.CONSUMED
        }
        view.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            // Only the trusted local shell may autoplay. Platform WebViews
            // still require a user gesture and never receive the app bridge.
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_NO_CACHE
        }
        view.webChromeClient = object : WebChromeClient() {
            private var player: View? = null
            override fun onShowCustomView(custom: View, callback: CustomViewCallback) {
                if (player != null) {
                    callback.onCustomViewHidden()
                    return
                }
                player = custom
                exitPlayer = { callback.onCustomViewHidden() }
                custom.setBackgroundColor(Color.BLACK)
                container.addView(custom, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ))
                WindowCompat.getInsetsController(window, view).hide(WindowInsetsCompat.Type.systemBars())
            }

            override fun onHideCustomView() {
                player?.let { container.removeView(it) }
                player = null
                exitPlayer = null
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
        sessions = SessionBrowser(this, container, prefs, media)
        sessions.collectRetired()
        val assets = WebViewAssetLoader.Builder()
            .addPathHandler("/following-media/", media::load)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        view.webViewClient = object : WebViewClientCompat() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val uri = request.url
                val response = when {
                    request.method != "GET" -> null
                    !request.isForMainFrame && uri.toString().startsWith(ORIGIN + VIDEO) ->
                        media.videos.load(uri.encodedPath.orEmpty().removePrefix(VIDEO),
                            request.requestHeaders.entries.firstOrNull { it.key.equals("Range", true) }?.value)
                    else -> assets.shouldInterceptRequest(uri)
                }
                if (response == null) return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), null)
                if (request.url.toString() == ENTRY) {
                    response.responseHeaders = mapOf("Content-Security-Policy" to CSP)
                }
                return response
            }
        }
        installBridge(view)
        onBackPressedDispatcher.addCallback(this) {
            exitPlayer?.let { it(); return@addCallback }
            if (sessions.onBack()) return@addCallback
            view.evaluateJavascript("window.chuanBack?.()") { handled ->
                if (handled != "true") finish()
            }
        }
        setContentView(container)
        view.loadUrl(ENTRY)
    }

    private fun installBridge(view: WebView) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(view, "ChuanNative", setOf(ORIGIN)) { _, msg, origin, main, reply ->
                if (!main || origin.toString().trimEnd('/') != ORIGIN || msg.type != WebMessageCompat.TYPE_STRING) return@addWebMessageListener
                val raw = msg.data?.takeIf { it.length <= 16384 } ?: return@addWebMessageListener
                val request = runCatching { JSONObject(raw) }.getOrNull() ?: return@addWebMessageListener
                if (request.optInt("version") != 1) return@addWebMessageListener
                val result = JSONObject().put("id", request.optLong("id"))
                lifecycleScope.launch {
                    try {
                        result.put("value", handle(request))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: FeedError) {
                        result.put("error", e.message)
                        e.prompt?.let { result.put("prompt", it) }
                    } catch (_: Exception) {
                        result.put("error", "操作失败，请检查输入和设备状态")
                    }
                    if (isActive && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                        reply.postMessage(result.toString())
                    }
                }
            }
        }
    }

    private fun savedSource(platform: String) = prefs.getString(platform, null)?.let { Source.from(JSONObject(it)) }

    private suspend fun snapshot(): JSONObject {
        val sources = JSONObject()
        val accounts = JSONObject()
        for (network in Network.entries) if (sessions.connected(network)) accounts.put(network.id, true)
        for (key in platforms) savedSource(key)?.let { sources.put(key, it.json()) }
        val result = JSONObject().put("saved", JSONArray(records.all().map { it.json() }))
            .put("sources", sources).put("sessions", accounts)
            .put("debugDevice", android.os.Build.TYPE != "user")
            .put("demo", BuildConfig.DEBUG && prefs.getBoolean("demo", true))
            .put("textOnly", prefs.getBoolean("textOnly", false))
            .put("xForYou", prefs.getBoolean("xForYou", true))
        if (BuildConfig.DEBUG) {
            val samples = withContext(Dispatchers.IO) {
                fun sample(file: String) = assets.open(file).bufferedReader().use { JSONObject(it.readText()) }
                JSONObject().put("ig", sample("instagram.json")).put("x", sample("x.json"))
            }
            result.put("samples", samples)
        }
        return result
    }

    private suspend fun handle(request: JSONObject): Any {
        val op = request.getString("op")
        val platform = request.optString("platform")
        if (op in listOf("test", "connect", "load", "forget")) require(platform in platforms)
        return when (op) {
            "init" -> snapshot()
            "notices" -> withContext(Dispatchers.IO) {
                val files = mutableListOf("www/liquid-glass-license.txt", "www/dependencies.md")
                if (BuildConfig.DEBUG) files.add("credits.txt")
                files.joinToString("\n\n") { file -> assets.open(file).bufferedReader().use { it.readText() } }
            }
            "takeShare" -> pendingShare.also { pendingShare = "" }
            "login", "review", "logout", "timeline" -> {
                val network = Network.entries.single { it.id == platform }
                when (op) {
                    "login", "review" -> sessions.openPage(network, review = op == "review",
                        prompt = request.optString("prompt"))
                    "logout" -> sessions.logout(network)
                    else -> {
                        if (BuildConfig.DEBUG && prefs.getBoolean("demo", true)) throw FeedError("示例模式已暂停读取")
                        sessions.timeline(network, request.getBoolean("forYou"),
                            request.optString("after"), request.optString("retain"))
                    }
                }
            }
            "test" -> {
                val source = Source.from(request.getJSONObject("source"))
                tested.remove(platform)
                val label = if (platform == "ig") "Instagram" else "X"
                confirm("读取 $label 数据源？", "仅连接你有权读取的地址。确认后发送一次 GET 请求，验证成功再保存设置。\n\n${source.url}")
                val data = withContext(Dispatchers.IO) { Sources.read(source) }
                tested[platform] = source
                data
            }
            "connect" -> {
                val source = Source.from(request.getJSONObject("source"))
                require(tested.remove(platform) == source)
                prefs.edit { putString(platform, source.json().toString()).putBoolean("demo", false) }
                true
            }
            "load" -> {
                val source = requireNotNull(savedSource(platform))
                withContext(Dispatchers.IO) { Sources.read(source) }
            }
            "forget" -> {
                tested.remove(platform)
                prefs.edit { remove(platform) }
                true
            }
            "put" -> {
                val record = Bookmark.from(request.getJSONObject("record"), BuildConfig.DEBUG)
                records.save(record)
                record.json()
            }
            "remove" -> { records.remove(request.getString("key")); true }
            "clearBookmarks" -> { records.clear(); true }
            "prefs" -> {
                val key = request.getString("key")
                require(key == "textOnly" || key == "xForYou" || (BuildConfig.DEBUG && key == "demo"))
                prefs.edit { putBoolean(key, request.getBoolean("enabled")) }
                if (key == "demo" && request.getBoolean("enabled")) sessions.stopReading(discardPages = true)
                true
            }
            "open" -> {
                val url = request.getString("key")
                require(isPostUrl(url))
                confirm("打开原文？", url)
                startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
                true
            }
            else -> throw FeedError("不支持的操作")
        }
    }

    private suspend fun confirm(title: String, message: String) = suspendCancellableCoroutine { continuation ->
        val dialog = AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setPositiveButton("继续") { _, _ -> continuation.resume(Unit) }
            .setNegativeButton("取消") { prompt, _ -> prompt.cancel() }
            .setOnCancelListener { continuation.resumeWithException(FeedError("已取消")) }.show()
        continuation.invokeOnCancellation { dialog.dismiss() }
    }

    private fun acceptShare(input: Intent) {
        if (input.action != Intent.ACTION_SEND || input.type != "text/plain") return
        pendingShare = input.getCharSequenceExtra(Intent.EXTRA_TEXT)?.take(4096)?.toString().orEmpty()
        setIntent(Intent(Intent.ACTION_MAIN))
        web?.evaluateJavascript("window.dispatchEvent(new Event('chuan-share'))", null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        exitPlayer?.invoke()
        acceptShare(intent)
    }

    override fun onPause() {
        web?.evaluateJavascript("window.dispatchEvent(new Event('chuan-pause'))", null)
        web?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
        web?.evaluateJavascript("window.dispatchEvent(new Event('chuan-resume'))", null)
    }

    override fun onStop() {
        if (::sessions.isInitialized) sessions.stopReading()
        super.onStop()
    }

    override fun onDestroy() {
        exitPlayer?.invoke()
        if (::sessions.isInitialized) sessions.stopReading(discardPages = true)
        web?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
        web = null
        super.onDestroy()
    }
}
