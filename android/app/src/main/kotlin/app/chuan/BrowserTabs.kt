package app.chuan

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.net.toUri
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.FrameLayout
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.UUID

/** One visible website at a time. The two WebViews keep their own history, scroll and profile. */
internal class BrowserTabs(
    private val activity: BrowserActivity,
    private val pane: FrameLayout,
    private val notify: (PageState) -> Unit
) : WebSession {
    private val prefs = activity.getSharedPreferences("browser-profiles", Context.MODE_PRIVATE)
    private val media = WebMediaPicker(activity, activity::showMessage)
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

    private var selected = Network.entries.first()

    override fun show(network: Network, post: PostLink?) {
        require(post == null || post.network == network)
        media.cancel()
        selected = network
        try {
            if (!supportsProfiles) throw BrowserError("请更新 Android System WebView，以支持独立浏览会话")
            val next = pages.getOrPut(network) { Tab(network) }
            val old = current
            current = next
            if (old !== next) old?.sync()
            next.sync()
            if (post != null || !next.started) {
                next.started = true
                next.view.loadUrl(post?.url ?: network.home)
            }
            next.publish()
        } catch (failure: Exception) {
            hide()
            val reason = (failure as? BrowserError)?.message ?: "无法打开网站，请更新 Android System WebView 后重试"
            notify(PageState(network, progress = 100, error = reason))
        }
    }

    override fun cover(covered: Boolean) {
        if (this.covered == covered) return
        this.covered = covered
        if (covered) media.cancel()
        current?.sync()
    }

    private fun hide() {
        media.cancel()
        val old = current
        current = null
        old?.sync()
    }

    fun pause(value: Boolean) {
        paused = value
        current?.sync()
    }

    override fun back(): Boolean {
        val tab = current ?: return false
        if (covered || !tab.view.canGoBack()) return false
        media.cancel()
        tab.view.goBack()
        return true
    }

    override fun navigate(action: Navigation) {
        media.cancel()
        val tab = current ?: return show(selected)
        val view = tab.view
        when (action) {
            Navigation.BACK -> if (view.canGoBack()) view.goBack()
            Navigation.FORWARD -> if (view.canGoForward()) view.goForward()
            Navigation.HOME -> view.loadUrl(tab.network.home)
            Navigation.RELOAD -> {
                if (tab.network.site(view.url.orEmpty()) != null) view.reload()
                else view.loadUrl(tab.network.home)
            }
        }
    }

    // KTX edit() discards commit's Boolean. Do not report a successful session change on a disk error.
    @SuppressLint("UseKtx")
    private fun saveProfile(network: Network, name: String?) {
        if (!prefs.edit().putString(network.id, name).commit()) throw BrowserError("无法保存本机配置")
    }

    override fun reset(network: Network) {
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
        media.cancel()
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

                override fun onShowFileChooser(
                    webView: WebView,
                    filePathCallback: ValueCallback<Array<Uri>>,
                    fileChooserParams: FileChooserParams
                ): Boolean {
                    if (webView !== view || paused || !canChooseMedia()) {
                        filePathCallback.onReceiveValue(null)
                    } else {
                        media.open(fileChooserParams) { selected ->
                            // The system picker may return while the activity is still paused.
                            filePathCallback.onReceiveValue(selected?.takeIf { canChooseMedia() })
                        }
                    }
                    return true
                }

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

        private fun canChooseMedia() = current === this && !covered && error.isEmpty() &&
            !activity.isFinishing && !activity.isDestroyed && network.site(view.url.orEmpty()) != null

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
                val target = secure(url)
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
            if (current === this) media.cancel()
            progress = 100
            if (current === this && !paused) activity.showMessage(message)
            publish()
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (current === this) media.cancel()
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
                media.cancel()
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
