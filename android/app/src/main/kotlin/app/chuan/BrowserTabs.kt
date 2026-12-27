package app.chuan

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.net.toUri
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.FrameLayout

/** One visible website at a time. The two WebViews keep their own history, scroll and profile. */
internal class BrowserTabs(
    private val activity: BrowserActivity,
    private val pane: FrameLayout,
    private val views: SiteWebViews = AndroidSiteWebViews(activity),
    private val notify: (PageState) -> Unit
) : WebSession {
    private val media = WebMediaPicker(activity, activity::showMessage)
    private val pages = mutableMapOf<Network, Tab>()
    private var current: Tab? = null
    private var paused = false
    private var covered = false

    private var selected = Network.entries.first()
    private var selectedPost: PostLink? = null

    override fun show(network: Network, post: PostLink?) {
        require(post == null || post.network == network)
        media.cancel()
        selected = network
        selectedPost = post
        try {
            val next = pages.getOrPut(network) { Tab(network) }
            val old = current
            current = next
            if (old !== next) old?.sync()
            if (post != null || !next.started) next.load(post?.url ?: network.home)
            else {
                next.sync()
                next.publish()
            }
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
        val tab = current
        if (tab == null) {
            if (action == Navigation.OPEN_EXTERNAL) activity.offerExternal((selectedPost?.url ?: selected.home).toUri())
            else show(selected, if (action == Navigation.RELOAD) selectedPost else null)
            return
        }
        val view = tab.view
        when (action) {
            Navigation.BACK -> if (view.canGoBack()) view.goBack()
            Navigation.FORWARD -> if (view.canGoForward()) view.goForward()
            Navigation.HOME -> tab.load(tab.network.home)
            Navigation.RELOAD -> {
                val url = view.url.orEmpty()
                if (tab.network.site(url) != null) {
                    tab.document.start(url)
                    tab.sync()
                    tab.publish()
                    view.reload()
                } else tab.load(tab.document.destination)
            }
            Navigation.OPEN_EXTERNAL -> {
                // Never hand off a login or challenge URL.
                val target = if (tab.document.waitingForContent || tab.document.error.isNotEmpty())
                    tab.document.destination else selected.publicDestination(view.url.orEmpty())
                activity.offerExternal(target.toUri())
            }
        }
    }

    override fun reset(network: Network) {
        if (current?.network == network) hide()
        pages.remove(network)?.dispose()
        views.reset(network)
    }

    fun destroy() {
        media.cancel()
        current = null
        pages.values.forEach { it.dispose() }
        pages.clear()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private inner class Tab(val network: Network) : WebViewClient() {
        val view = views.create(network)
        var started = false
            private set
        val document = DocumentLoad(network)

        init {
            view.isSaveEnabled = false
            view.visibility = View.INVISIBLE
            view.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                // Respect the site's mobile viewport and the system WebView's default mobile UA.
                useWideViewPort = true
                loadsImagesAutomatically = true
                // Let Reels and the X player start inline. Only relax the gesture requirement
                // where hidden tabs can be muted independently.
                mediaPlaybackRequiresUserGesture = !views.canMute
                builtInZoomControls = true
                displayZoomControls = false
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            view.webViewClient = this
            view.webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, value: Int) {
                    document.updateProgress(value)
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

        fun load(url: String) {
            started = true
            document.start(url)
            sync()
            view.loadUrl(url)
            publish()
        }

        private fun canChooseMedia() = current === this && !covered && document.error.isEmpty() &&
            !activity.isFinishing && !activity.isDestroyed && network.site(view.url.orEmpty()) != null

        fun sync() {
            val shown = current === this && document.error.isEmpty()
            val active = shown && !paused && !covered
            view.visibility = if (shown) View.VISIBLE else View.INVISIBLE
            view.importantForAccessibility = if (active) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if (views.canMute) views.mute(view, !active)
            if (active) view.onResume()
            else {
                view.clearFocus()
                view.onPause()
            }
        }

        fun publish() {
            if (current === this) notify(document.state(view.url.orEmpty(), view.canGoBack(), view.canGoForward()))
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
            document.fail(message)
            if (current === this) media.cancel()
            sync()
            publish()
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (current === this) media.cancel()
            if (network.site(url) == null) {
                view.stopLoading()
                return reportFailure("已阻止跨站跳转")
            }
            document.start(url)
            sync()
            publish()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, reload: Boolean) = publish()

        override fun onPageCommitVisible(view: WebView, url: String) {
            document.visible(url, view.url, finished = false)
            publish()
        }

        override fun onPageFinished(view: WebView, url: String) {
            document.visible(url, view.url, finished = true)
            publish()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, failure: WebResourceError) {
            // Chromium may also report a generic network failure after an empty HTTP response.
            if (!request.isForMainFrame || document.error.isNotEmpty() ||
                !document.matches(request.url.toString(), view.url)) return
            reportFailure(when (failure.errorCode) {
                ERROR_TIMEOUT -> "连接超时，请稍后重试"
                ERROR_FAILED_SSL_HANDSHAKE -> "无法建立安全连接"
                else -> "网页载入失败，请检查网络后重试"
            })
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (!request.isForMainFrame || !document.matches(request.url.toString(), view.url)) return
            network.emptyResponseError(response.statusCode, response.responseHeaders)?.let(::reportFailure)
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (current === this) {
                media.cancel()
                if (!paused) activity.showMessage("网页已关闭，请重新打开")
                notify(network.summary("", false, false, 100, "网页已关闭，请重新打开"))
                selectedPost = PostLink.parse(document.destination)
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
