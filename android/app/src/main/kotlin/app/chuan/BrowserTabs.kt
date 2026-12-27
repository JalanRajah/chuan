package app.chuan

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.FrameLayout
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One visible website at a time. Each tab keeps its history, scroll position and profile. */
internal class BrowserTabs(
    private val activity: BrowserActivity,
    private val pane: FrameLayout,
    private val views: SiteWebViews = AndroidSiteWebViews(activity),
    private val notify: (PageState) -> Unit
) : WebSession, AccountSessions {
    private val pages = mutableMapOf<Network, Tab>()
    // One previous account across the entire app. It keeps its original isolated
    // WebView, never shares a navigation stack and is always hidden and muted.
    private class Previous(val profile: String, val tab: Tab)
    private var previous: Previous? = null
    private var current: Tab? = null
    private var paused = false
    private var covered = false
    private var accountRequest = 0L
    private var imageJob: Job? = null
    private var insets = ReaderInsets()

    fun setInsets(value: ReaderInsets) {
        if (insets == value) return
        insets = value
        pages.values.forEach { it.updatePlayerInsets() }
        previous?.tab?.updatePlayerInsets()
    }

    private var selected = Network.entries.first()
    private var selectedPost: PostLink? = null

    override fun show(network: Network, post: PostLink?) {
        require(post == null || post.network == network)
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
        if (!covered) cancelAccountRead()
        this.covered = covered
        current?.sync()
    }

    private fun cancelAccountRead() {
        accountRequest++
        imageJob?.cancel()
        imageJob = null
    }

    override fun readAccounts(network: Network, update: (AccountList) -> Unit) {
        val profiles = requireNotNull(views.accounts)
        cancelAccountRead()
        val request = accountRequest
        val saved = profiles.list(network)
        update(saved)
        val tab = current?.takeIf { it.network == network } ?: return
        fun valid() = request == accountRequest && current === tab && covered
        fun loadPictures(rows: AccountList) {
            imageJob?.cancel()
            if (rows.saved.none { it.avatar == null }) return
            imageJob = activity.lifecycleScope.launch {
                val result = withContext(Dispatchers.Default) { profiles.withAvatars(rows) }
                if (valid() && result != rows) update(result)
            }
        }
        loadPictures(saved)
        val url = tab.view.url ?: return
        if (!network.isReadingPage(url) || tab.document.error.isNotEmpty() || tab.document.loginVisible) return
        // Let the local list open independently of the site's navigation badge.
        tab.view.postOnAnimation {
            if (!valid() || tab.view.url != url) return@postOnAnimation
            views.readerScripts?.readAccount(tab.view, network) { raw ->
                if (!valid()) return@readAccount
                activity.lifecycleScope.launch {
                    val badge = withContext(Dispatchers.Default) { profiles.parseBadge(raw) } ?: return@launch
                    if (!valid() || tab.view.url != url) return@launch
                    profiles.refresh(network, saved.active, badge)
                    val refreshed = profiles.list(network)
                    if (refreshed != saved) {
                        update(refreshed)
                        loadPictures(refreshed)
                    }
                }
            }
        }
    }

    override fun saveCurrent(network: Network, nickname: String): AccountList {
        require(network == current?.network)
        val profiles = requireNotNull(views.accounts)
        profiles.save(network, nickname)
        cancelAccountRead()
        return profiles.list(network)
    }

    override fun switchAccount(network: Network, id: String?) {
        require(network == selected && covered)
        val profiles = requireNotNull(views.accounts)
        val target = profiles.target(network, id)
        val outgoing = profiles.active(network)
        if (outgoing == target) return
        val cached = previous?.takeIf {
            it.profile == target && it.tab.network == network && it.tab.canRetain()
        }?.tab
        // Only retire the current page once binding and activation have succeeded.
        val replacement = cached ?: Tab(network, target)
        try {
            profiles.activate(network, target)
        } catch (failure: Exception) {
            if (cached == null) replacement.dispose()
            throw failure
        }
        if (cached != null) previous = null else releasePrevious()
        hide()
        pages.put(network, replacement)?.let { old ->
            if (old.canRetain()) previous = Previous(outgoing, old) else old.dispose()
        }
        show(network)
    }

    fun releasePrevious() {
        val old = previous ?: return
        previous = null
        old.tab.dispose()
    }

    fun trimMemory() {
        releasePrevious()
        views.accounts?.clearImages()
    }

    private fun hide() {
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
        tab.view.goBack()
        return true
    }

    override fun navigate(action: Navigation) {
        val tab = current
        if (action == Navigation.OPEN_EXTERNAL) return
        if (tab == null) {
            show(selected, if (action == Navigation.RELOAD) selectedPost else null)
            return
        }
        val view = tab.view
        when (action) {
            Navigation.BACK -> if (view.canGoBack()) view.goBack()
            Navigation.FORWARD -> if (view.canGoForward()) view.goForward()
            Navigation.HOME -> tab.load(tab.network.home)
            Navigation.RELOAD -> {
                val url = view.url.orEmpty()
                val site = tab.network.readerSite(url)
                // The form opens inside Instagram's site. Reloading its route as a document can fail.
                if (site == null) {
                    tab.load(tab.network.home)
                } else if (tab.network == Network.INSTAGRAM &&
                    (url == "${INSTAGRAM_LANDING}accounts/login/" || site.isReelsLogin())) {
                    tab.load(INSTAGRAM_LANDING)
                } else {
                    tab.document.start(url)
                    tab.sync()
                    tab.publish()
                    view.reload()
                }
            }
            Navigation.OPEN_EXTERNAL -> Unit
        }
    }

    override fun reset(network: Network) {
        if (previous?.tab?.network == network) releasePrevious()
        if (current?.network == network) hide()
        pages.remove(network)?.dispose()
        views.reset(network)
    }

    fun destroy() {
        cancelAccountRead()
        current = null
        releasePrevious()
        pages.values.forEach { it.dispose() }
        pages.clear()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private inner class Tab(val network: Network, profile: String? = null) : WebViewClient() {
        val view = views.create(network, profile)
        var started = false
            private set
        val document = DocumentLoad(network)
        private val initialInsets = insets
        private var appliedInsets = initialInsets
        private val commitScript: String?
        private var resumed: Boolean? = null

        fun canRetain(): Boolean {
            if (!views.canRetainAccount || document.waitingForContent || document.error.isNotEmpty() ||
                document.loginVisible) return false
            val site = network.site(view.url.orEmpty()) ?: return false
            return when (network.readerLayout(site.encodedPath)) {
                PageLayout.FEED, PageLayout.VIDEO, PageLayout.DETAIL -> true
                PageLayout.SAFE, null -> false
            }
        }

        init {
            view.isSaveEnabled = false
            view.visibility = View.INVISIBLE
            if (network == Network.DOUYIN) view.setBackgroundColor(Color.rgb(22, 24, 35))
            view.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                useWideViewPort = true
                // The mobile site links to the app download instead of the web Discover feed.
                // Request the desktop layout only for this tab, keeping the system WebView engine.
                if (network == Network.XIAOHONGSHU) {
                    userAgentString = userAgentString.forDesktopLayout()
                    loadWithOverviewMode = true
                }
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
            // The reader never launches the Android share or upload surfaces.
            view.setDownloadListener { _, _, _, _, _ -> }
            view.setOnLongClickListener {
                view.hitTestResult.type != WebView.HitTestResult.EDIT_TEXT_TYPE && network.isReadingPage(view.url.orEmpty())
            }
            commitScript = views.readerScripts?.install(view, network, initialInsets) { visible ->
                document.loginVisible = visible
                publish()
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
                    filePathCallback.onReceiveValue(null)
                    return true
                }

                override fun onShowCustomView(custom: View, callback: CustomViewCallback) {
                    if (current === this@Tab && !covered && !paused) activity.enterFullscreen(custom, callback)
                    else callback.onCustomViewHidden()
                }

                override fun onHideCustomView() {
                    if (current === this@Tab) activity.leaveFullscreen()
                }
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

        fun sync() {
            val shown = current === this && document.error.isEmpty()
            val active = shown && !paused && !covered
            view.visibility = if (shown) View.VISIBLE else View.INVISIBLE
            if (resumed == active) return
            resumed = active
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
            val site = network.readerSite(url) ?: return true
            if (!request.isRedirect) return false
            // Direct loads of the Reels login redirect can return an empty 429.
            if (network == Network.INSTAGRAM && document.openingHome &&
                request.method == "GET" && !request.hasGesture() && site.isReelsLogin()) {
                load(INSTAGRAM_LANDING)
                return true
            }
            // Redirect errors can arrive before onPageStarted or a change to view.url.
            document.start(url, fromApp = false)
            return false
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            if (!request.isForMainFrame || network.readerSite(request.url.toString()) != null) return null
            return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), null)
        }

        private fun reportFailure(message: String) {
            document.fail(message)
            sync()
            publish()
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (network.readerSite(url) == null) {
                view.stopLoading()
                return reportFailure("仅支持浏览帖子")
            }
            document.pageStarted(url)
            sync()
            publish()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, reload: Boolean) {
            // A site's history.pushState can change sections without another document request.
            if (url == view.url && network.site(url) != null && network.readerSite(url) == null) {
                return reportFailure("仅支持浏览帖子")
            }
            // Insets may have changed on a login form that now switches back to a player.
            updatePlayerInsets()
            publish()
        }

        fun updatePlayerInsets() {
            if (appliedInsets == insets) return
            val page = network.site(view.url.orEmpty()) ?: return
            if (network.readerLayout(page.encodedPath) != PageLayout.VIDEO) return
            appliedInsets = insets
            view.evaluateJavascript(
                "document.documentElement?.style.setProperty('--chuan-top', '${insets.top}px');" +
                    "document.documentElement?.style.setProperty('--chuan-bottom', '${insets.bottom}px')", null
            )
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            commitScript?.let { view.evaluateJavascript(it, null) }
            // The initial stylesheet already reserves the right space unless the system bars changed.
            appliedInsets = initialInsets
            updatePlayerInsets()
            document.visible(url, view.url, finished = false)
            publish()
        }

        override fun onPageFinished(view: WebView, url: String) {
            commitScript?.let { view.evaluateJavascript(it, null) }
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
                if (!paused) activity.showMessage("网页已关闭，请重新打开")
                notify(network.summary("", false, false, 100, "网页已关闭，请重新打开"))
                selectedPost = PostLink.parse(document.destination)
                current = null
                activity.leaveFullscreen()
            }
            if (pages[network] === this) pages.remove(network)
            if (previous?.tab === this) previous = null
            pane.removeView(view)
            view.destroy()
            return true
        }
    }
}
