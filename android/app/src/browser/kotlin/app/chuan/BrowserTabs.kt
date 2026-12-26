package app.chuan

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import androidx.core.net.toUri
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.FrameLayout
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.util.UUID

/** One visible website at a time. The two WebViews keep their own history, scroll and profile. */
internal class BrowserTabs(
    private val activity: BrowserActivity,
    private val pane: FrameLayout,
    private val notify: (JSONObject) -> Unit
) {
    private val prefs = activity.getSharedPreferences("browser-profiles", Context.MODE_PRIVATE)
    private val pages = mutableMapOf<Network, Tab>()
    private var current: Tab? = null
    private var paused = false
    private var covered = false
    private val supportsProfiles get() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    init {
        // AndroidX can delete a previously loaded profile only after the old process exits.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            val store = ProfileStore.getInstance()
            val active = Network.entries.mapNotNull { prefs.getString(it.id, null) }
            for (name in store.allProfileNames) {
                if (name.matches(Regex("chuan-browser-(ig|x)-[0-9a-f-]{36}")) && name !in active)
                    runCatching { store.deleteProfile(name) }
            }
        }
    }

    fun show(network: Network, target: String?, overlay: Boolean) {
        require(target == null || network.bookmark(target) == target)
        if (!supportsProfiles) throw BrowserError("请更新 Android System WebView，以支持独立浏览会话")
        val next = pages.getOrPut(network) { Tab(network) }
        val old = current
        covered = overlay
        current = next
        if (old !== next) old?.sync()
        next.sync()
        if (target != null || !next.started) {
            next.started = true
            next.view.loadUrl(target ?: network.startPage())
        }
        next.publish()
    }

    fun hide() {
        val old = current
        current = null
        old?.sync()
    }

    fun pause(value: Boolean) {
        paused = value
        current?.sync()
    }

    fun back(): Boolean {
        val tab = current ?: return false
        if (covered || !tab.view.canGoBack()) return false
        tab.view.goBack()
        return true
    }

    fun command(network: Network, action: String) {
        val tab = requireNotNull(current?.takeIf { it.network == network })
        with(tab.view) {
            when (action) {
                "back" -> if (canGoBack()) goBack()
                "forward" -> if (canGoForward()) goForward()
                "home" -> loadUrl(network.startPage())
                "reload" -> if (network.site(url.orEmpty()) != null) reload() else loadUrl(network.startPage())
                else -> throw BrowserError("不支持的浏览操作")
            }
        }
    }

    // KTX edit() discards commit's Boolean. Do not report a successful session change on a disk error.
    @SuppressLint("UseKtx")
    private fun saveProfile(network: Network, name: String?) {
        if (!prefs.edit().putString(network.id, name).commit()) throw BrowserError("无法保存本机配置")
    }

    fun reset(network: Network) {
        if (current?.network == network) hide()
        pages.remove(network)?.dispose()
        val name = prefs.getString(network.id, null) ?: return
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            val profile = ProfileStore.getInstance().getProfile(name)
            saveProfile(network, null)
            if (profile != null) {
                val jar = profile.cookieManager
                jar.removeAllCookies { jar.flush() }
                profile.webStorage.deleteAllData()
            }
        } else throw BrowserError("当前 WebView 不支持管理独立会话")
    }

    fun destroy() {
        current = null
        pages.values.forEach { it.dispose() }
        pages.clear()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private inner class Tab(val network: Network) : WebViewClient() {
        val view = WebView(activity)
        var started = false
        private var progress = 0
        private var error = ""

        init {
            // Set the profile before touching settings, cookies or the page. No native bridge here.
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                val name = prefs.getString(network.id, null) ?: ("chuan-browser-" + network.id + "-" +
                    UUID.randomUUID()).also { saveProfile(network, it) }
                WebViewCompat.setProfile(view, name)
            } else throw BrowserError("请更新 Android System WebView")
            view.isSaveEnabled = false
            view.visibility = View.INVISIBLE
            view.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                // Respect the site's mobile viewport and the system WebView's default mobile UA.
                useWideViewPort = true
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            view.webViewClient = this
            view.webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, value: Int) {
                    progress = value
                    publish()
                }

                override fun onConsoleMessage(message: ConsoleMessage) = true

                override fun onShowCustomView(custom: View, callback: CustomViewCallback) {
                    if (current === this@Tab && !covered && !paused) activity.enterFullscreen(custom, callback)
                    else callback.onCustomViewHidden()
                }

                override fun onHideCustomView() = activity.leaveFullscreen()
            }
            pane.addView(view, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }

        fun sync() {
            val active = current === this && !paused && !covered
            view.visibility = if (current === this) View.VISIBLE else View.INVISIBLE
            view.importantForAccessibility = if (active) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO))
                WebViewCompat.setAudioMuted(view, !active)
            if (active) view.onResume()
            else {
                view.clearFocus()
                view.onPause()
            }
        }

        fun publish() {
            if (current === this) notify(network.summary(view.url.orEmpty(), view.canGoBack(),
                view.canGoForward(), progress, error))
        }

        fun dispose() {
            pane.removeView(view)
            view.stopLoading()
            view.destroy()
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return request.url.scheme != "https"
            val url = request.url.toString()
            if (network.site(url) != null) return false
            if (request.hasGesture() && current === this && !paused && !covered) {
                val target = network.secure(url)
                if (target != null) activity.offerExternal(target.toString().toUri())
                else activity.showMessage("只允许打开 HTTPS 网页")
            }
            return true
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            if (!request.isForMainFrame || network.site(request.url.toString()) != null) return null
            return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), null)
        }

        private fun reportFailure(message: String) {
            error = message
            progress = 100
            if (current === this && !paused) activity.showMessage(message)
            publish()
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            error = ""
            if (network.site(url) == null) {
                view.stopLoading()
                return reportFailure("已阻止跨站跳转")
            }
            publish()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, reload: Boolean) = publish()
        override fun onPageFinished(view: WebView, url: String) {
            progress = 100
            publish()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, failure: WebResourceError) {
            if (!request.isForMainFrame) return
            reportFailure("网页载入失败，请检查网络后重试")
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (request.isForMainFrame && response.statusCode == 429) {
                reportFailure("平台限制了访问频率，请稍后重试")
            }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (current === this) {
                if (!paused) activity.showMessage("网页已关闭，请重新打开")
                notify(network.summary("", false, false, 100, "网页已关闭，请重新打开"))
                current = null
                activity.leaveFullscreen()
            }
            if (pages[network] === this) pages.remove(network)
            pane.removeView(view)
            view.destroy()
            return true
        }
    }
}
