package app.chuan

import android.annotation.SuppressLint
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.FrameLayout
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Only the selected, uncovered tab can hold media and input privileges. UI thread only. */
internal class BrowserTabs(
    private val activity: BrowserWindow,
    private val pane: FrameLayout,
    private val views: SiteWebViews = AndroidSiteWebViews(pane.context),
    private val experiments: WebExperiments = WebExperiments(),
    private val preloadNetwork: PreloadNetwork? = null,
    private val notify: (PageState) -> Unit
) : WebSession, AccountSessions {
    private val pages = mutableMapOf<Network, Tab>()
    // A spare never changes its binding or shares a history stack with the new account.
    private var previous: Tab? = null
    private var current: Tab? = null
    private var selected = Network.entries.first()
    private var paused = false
    private var stopped = false
    private var covered = false
    private var destroyed = false
    private var selection = 0L
    private var accountRequest = 0L
    private var imageJob: Job? = null
    private var badgeJob: Job? = null
    private var insets = ReaderInsets()
    private val handler = Handler(Looper.getMainLooper())

    // A speculative homepage is never a selection, a saved navigation or an account spare.
    private var warmTab: Tab? = null
    private var triedPreload = false
    private var wifiReady = false
    private val expirePreload = Runnable { discardPreload() }
    private val startPreload = Runnable {
        if (!canSchedulePreload() || preloadNetwork?.allowed() != true) return@Runnable
        triedPreload = true // At most one speculative request per Activity, including failures.
        try {
            if (!views.canPreload || Network.DOUYIN.id in experiments.disableScriptPause) {
                return@Runnable discardPreload()
            }
            val profile = views.activeProfile(Network.DOUYIN)
            val tab = webTrace("prepareDouyin") { createTab(Network.DOUYIN, profile) }
            warmTab = tab
            if (!preloadNetwork.allowed() || paused || stopped || covered || destroyed || selected == Network.DOUYIN) {
                return@Runnable discardPreload()
            }
            handler.postDelayed(expirePreload, 120_000L)
            tab.load(Network.DOUYIN.home)
        } catch (_: Exception) {
            discardPreload() // Never surface a speculative error on the foreground tab.
        }
    }

    private fun canSchedulePreload() = wifiReady && !triedPreload && !destroyed && !paused && !stopped &&
        !covered && selected != Network.DOUYIN && current?.let {
            it.displayed && it.document.error.isEmpty() && !it.document.waitingForContent && !it.document.loginVisible
        } == true

    private fun schedulePreload() {
        if (canSchedulePreload()) {
            handler.removeCallbacks(startPreload)
            handler.postDelayed(startPreload, 1_200L)
        }
    }

    private fun watchPreloadNetwork() {
        if (triedPreload || destroyed) return
        preloadNetwork?.watch { allowed ->
            if (wifiReady == allowed || destroyed) return@watch
            wifiReady = allowed
            if (allowed) schedulePreload()
            else {
                handler.removeCallbacks(startPreload)
                if (warmTab != null) discardPreload()
            }
        }
        schedulePreload()
    }

    private fun takePreload(): Tab? {
        handler.removeCallbacks(startPreload)
        handler.removeCallbacks(expirePreload)
        preloadNetwork?.close()
        wifiReady = false
        return warmTab.also { warmTab = null }
    }

    private fun discardPreload() {
        takePreload()?.dispose()
    }

    private fun claimPreload(profile: String?, post: PostLink?): Tab? {
        triedPreload = true
        val tab = takePreload() ?: return null
        if (post == null && tab.live && tab.started && tab.profile == profile &&
            tab.document.error.isEmpty() && tab.document.inspectContent) return tab
        tab.dispose()
        return null
    }

    // Never retain a URL with tracking, a form, or a login redirect across instances.
    private data class Restore(val profile: String?, val post: PostLink?)
    private val retired = mutableMapOf<Network, Restore>()
    private val lastRecovery = mutableMapOf<Pair<Network, String>, Long>()
    private var recovery: Runnable? = null

    fun setInsets(value: ReaderInsets) {
        if (insets == value) return
        insets = value
        current?.updatePlayerInsets()
    }

    override fun show(network: Network, post: PostLink?) = showTab(network, post, null)

    /** A committed first-party reading document, never a sign-in or an inactive profile. */
    internal fun selectedReader(site: Network): WebView? {
        val tab = current ?: return null
        if (destroyed || paused || stopped || tab.network != site || !tab.live ||
            !tab.document.inspectContent || tab.document.waitingForContent || tab.document.error.isNotEmpty()) return null
        val url = tab.view.url?.substringBefore('#') ?: return null
        if (tab.document.address != url || !site.isReadingPage(url)) return null
        return tab.view
    }

    // Keep the source document running for pagination while its UI is drawn by the local reader.
    internal fun showInReader(enabled: Boolean) {
        current?.setInReader(enabled)
    }

    internal fun showSignIn(site: Network) {
        val destination = when (site) {
            Network.INSTAGRAM -> "https://www.instagram.com/accounts/login/"
            Network.X -> "https://x.com/i/flow/login"
            Network.XIAOHONGSHU -> "https://www.xiaohongshu.com/website-login/login"
            Network.DOUYIN -> "https://www.douyin.com/user/self"
        }
        require(site.readerSite(destination) != null)
        showTab(site, null, destination)
    }

    private fun showTab(network: Network, post: PostLink?, destination: String?) {
        require(post == null || post.network == network)
        if (destroyed) return
        cancelRecovery()
        cancelAccountRead()
        retiredForPressure = false
        selected = network
        val request = traceSelection(current?.network, network) { ++selection }
        // Revoke the old page before even resolving or constructing a cold destination.
        if (current?.network != network) hide()
        var target = post
        var profile: String? = null
        try {
            profile = webTrace("activeProfile") { views.activeProfile(network) }
            val saved = retired.remove(network)
            if (target == null && destination == null && saved?.profile == profile) target = saved?.post
            val prepared = if (network == Network.DOUYIN) claimPreload(profile, target) else null
            val existing = prepared ?: pages[network]?.takeIf { it.profile == profile }
            if (existing == null) {
                pages[network]?.dispose()
                if (experiments.limitLowRam && views.lowRam) trimHidden(keep = 1)
            }
            val tab = existing ?: createTab(network, profile)
            if (request != selection || destroyed) {
                if (existing == null) tab.dispose()
                return
            }
            pages[network] = tab
            current = tab
            tab.lastSelection = request
            if (destination != null || post != null || !tab.started) tab.load(destination ?: target?.url ?: network.home)
            else webTrace(when {
                tab.document.waitingForContent -> "reuseLoading"
                tab.document.error.isNotEmpty() -> "reuseError"
                else -> "reuseReady"
            }) {
                tab.sync(entering = true)
                tab.publish()
            }
        } catch (failure: Exception) {
            if (request != selection || destroyed) return
            if (network == Network.DOUYIN) discardPreload()
            current?.dispose()
            retired[network] = Restore(profile, target)
            unavailable(network, failure)
        }
    }

    private fun unavailable(network: Network, failure: Exception) {
        val reason = (failure as? BrowserError)?.message ?: "无法打开网站，请更新 Android System WebView 后重试"
        notify(PageState(network, progress = 100, error = reason))
    }

    private fun createTab(network: Network, profile: String?): Tab {
        val scripts = views.readerScripts
        val view = webTrace("create") { views.create(network, profile) }
        // Own the bound WebView before running any setting, script or attachment that can fail.
        val tab = Tab(network, profile, view, scripts)
        try {
            webTrace("configure") { tab.configure() }
            return tab
        } catch (failure: Exception) {
            tab.dispose()
            throw failure
        }
    }

    override fun cover(covered: Boolean) {
        if (destroyed || this.covered == covered) return
        cancelRecovery()
        cancelAccountRead()
        this.covered = covered
        if (!covered && !paused && retiredForPressure) show(network = selected) else current?.sync()
        if (!covered) schedulePreload()
    }

    private fun cancelAccountRead() {
        accountRequest++
        imageJob?.cancel()
        imageJob = null
        badgeJob?.cancel()
        badgeJob = null
    }

    override fun observePlatformAccounts(
        networks: List<Network>, update: (Network, AccountList) -> Unit
    ): () -> Unit {
        val profiles = views.accounts ?: return {}
        if (!covered || destroyed) return {}
        val request = accountRequest
        val cache = profiles.avatars
        var observing = true
        fun valid() = observing && request == accountRequest && covered && !destroyed
        val saved = networks.mapNotNull { site ->
            runCatching { profiles.snapshot(site) }.getOrNull()?.let { site to it }
        }.toMap()
        saved.forEach { (site, list) -> update(site, list) }
        val pictures = activity.lifecycleScope.launch {
            val rows = withContext(Dispatchers.Default) {
                saved.mapValues { (_, group) -> profiles.withAvatars(group, cache) }
            }
            if (!valid()) return@launch
            rows.forEach { (site, group) -> if (group != saved[site]) update(site, group) }

            // Only the already visible page may supply a fresh identity. Never visit hidden sites.
            val tab = current ?: return@launch
            val group = rows[tab.network] ?: return@launch
            if (tab.profile != group.active) return@launch
            readNavigation(tab, identityOnly = true, observing = { observing }, parse = { raw ->
                profiles.parseBadge(raw, cache)?.let { profiles.withVisibleAccount(group, it, cache) }
            }) { result -> if (valid()) update(tab.network, result) }
        }
        return { observing = false; pictures.cancel() }
    }

    override fun readAccounts(network: Network, update: (AccountList) -> Unit) {
        val profiles = requireNotNull(views.accounts)
        cancelAccountRead()
        val request = accountRequest
        val saved = profiles.list(network)
        update(saved)
        val cache = profiles.avatars
        val tab = current?.takeIf { it.network == network } ?: return
        val attempt = tab.document.attempt
        fun valid() = request == accountRequest && current === tab && covered && !paused && !stopped &&
            saved.active == tab.profile && attempt == tab.document.attempt && tab.live
        if (!valid()) return
        fun loadPictures(rows: AccountList) {
            imageJob?.cancel()
            if (rows.saved.none { it.avatar == null }) return
            imageJob = activity.lifecycleScope.launch {
                val result = withContext(Dispatchers.Default) { profiles.withAvatars(rows, cache) }
                if (valid() && result != rows) update(result)
            }
        }
        loadPictures(saved)
        readNavigation(tab, parse = { profiles.parseBadge(it, cache) }) { badge ->
            profiles.refresh(network, saved.active, badge)
            val refreshed = profiles.list(network)
            if (refreshed != saved) {
                update(refreshed)
                loadPictures(refreshed)
            }
        }
    }

    /** Snapshot only the selected page. Ignore results after navigation, dismissal or a new request. */
    private fun <T : Any> readNavigation(
        tab: Tab, identityOnly: Boolean = false, observing: () -> Boolean = { true },
        parse: (String?) -> T?, update: (T) -> Unit
    ) {
        if (tab.document.waitingForContent || tab.document.error.isNotEmpty() || tab.document.loginVisible) return
        val url = tab.view.url ?: return
        if (!tab.network.isReadingPage(url)) return
        val request = accountRequest
        val attempt = tab.document.attempt
        fun valid() = observing() && request == accountRequest && current === tab && covered && !paused && !stopped &&
            tab.live && attempt == tab.document.attempt && tab.view.url == url
        tab.view.postOnAnimation {
            if (!valid()) return@postOnAnimation
            views.readerScripts?.readAccount(tab.view, tab.network, identityOnly) { raw ->
                if (!valid()) return@readAccount
                badgeJob = activity.lifecycleScope.launch {
                    val result = withContext(Dispatchers.Default) { parse(raw) } ?: return@launch
                    if (valid() && tab.document.reading) update(result)
                }
            }
        }
    }

    override fun saveCurrent(network: Network, nickname: String): AccountList {
        val profiles = requireNotNull(views.accounts)
        require(network == current?.network && current?.profile == profiles.active(network))
        profiles.save(network, nickname)
        cancelAccountRead()
        return profiles.list(network)
    }

    override fun selectSavedAccount(network: Network, id: String) {
        if (network == selected) return switchAccount(network, id)
        require(!destroyed && covered && !paused && !stopped)
        val profiles = requireNotNull(views.accounts)
        // Validate against the saved ids for this site before changing or disposing anything.
        val target = profiles.target(network, id)
        if (profiles.snapshot(network).active == target) return
        profiles.activate(network, target)
        // Never visit a hidden website on a settings change. Recreate its page on its next visit.
        if (network == Network.DOUYIN) discardPreload()
        if (previous?.network == network) releasePrevious()
        retired.remove(network)
        pages[network]?.dispose()
    }

    override fun switchAccount(network: Network, id: String?) = switchProfile(network, id, signIn = false)

    internal fun addAccount(network: Network) = switchProfile(network, null, signIn = true)

    private fun switchProfile(network: Network, id: String?, signIn: Boolean) {
        require(!destroyed && network == selected && covered && !paused && !stopped)
        val profiles = requireNotNull(views.accounts)
        val target = profiles.target(network, id)
        val outgoing = profiles.active(network)
        require(current == null || current?.profile == outgoing)
        if (outgoing == target) return
        cancelAccountRead()
        val cached = previous?.takeIf {
            it.profile == target && it.network == network && it.canRetain()
        }
        // A non-matching spare cannot survive this transaction. Free its slot before allocation.
        if (cached == null) releasePrevious()
        val replacement = cached ?: createTab(network, target)
        try {
            profiles.activate(network, target)
        } catch (failure: Exception) {
            if (cached == null) replacement.dispose()
            throw failure
        }
        previous = null
        hide()
        retired.remove(network)
        pages.put(network, replacement)?.let { old ->
            if (old.profile == outgoing && old.canRetain()) previous = old else old.dispose()
        }
        if (signIn) showSignIn(network) else show(network)
    }

    private fun releasePrevious() {
        previous?.dispose()
    }

    private fun trimHidden(keep: Int = 0, force: Boolean = false) {
        val hidden = pages.values.filter { it !== current }.sortedBy { it.lastSelection }
        // Preserve a sign-in, verification or focused editor across routine backgrounding.
        hidden.filter { force || !it.isProtected }.take((hidden.size - keep).coerceAtLeast(0))
            .forEach { it.retire() }
    }

    private val backgroundTrim = Runnable {
        if (!destroyed && stopped) trimHidden()
    }

    fun stopped(value: Boolean) {
        if (destroyed || stopped == value) return
        stopped = value
        handler.removeCallbacks(backgroundTrim)
        if (value) {
            pause(true)
            trimMemory()
            handler.postDelayed(backgroundTrim, 30_000L)
        }
    }

    @Suppress("DEPRECATION")
    fun trimMemory(level: Int = ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
        if (destroyed) return
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            if (level != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) triedPreload = true
            discardPreload()
        }
        cancelAccountRead()
        releasePrevious()
        views.accounts?.clearImages()
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                trimHidden(force = true)
                if (stopped && level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE) {
                    current?.retire()
                }
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> Unit
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> trimHidden(force = true)
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> pages.values
                .filter { it !== current && !it.isProtected }.minByOrNull { it.lastSelection }?.retire()
        }
    }

    private fun hide() {
        val old = current
        current = null
        old?.sync()
    }

    fun pause(value: Boolean) {
        if (destroyed) return
        if (!value) stopped(false)
        if (paused == value) return
        paused = value
        if (paused) {
            cancelAccountRead()
            cancelRecovery()
            discardPreload()
        }
        val tab = current
        if (tab == null && !paused && !covered && retiredForPressure) show(selected) else tab?.sync(entering = !paused)
        if (!paused && current?.displayed == true) watchPreloadNetwork()
    }

    private var retiredForPressure = false

    override fun back(): Boolean {
        val tab = current ?: return false
        if (covered || !tab.view.canGoBack()) return false
        tab.history(-1)
        return true
    }

    override fun navigate(action: Navigation) {
        if (destroyed) return
        // Only open first-party reading pages in the selected profile. Never toggle
        // a like, follow or bookmark, or send account data to another platform.
        val destination = when (action) {
            Navigation.HOME -> selected.home
            Navigation.DOUYIN_FOLLOWING -> "https://www.douyin.com/follow"
            Navigation.DOUYIN_LIKED -> "https://www.douyin.com/user/self?showTab=like"
            Navigation.DOUYIN_FAVORITES -> "https://www.douyin.com/user/self?showTab=favorite_collection"
            Navigation.OPEN_EXTERNAL -> return
            Navigation.BACK, Navigation.FORWARD, Navigation.RELOAD -> null
        }
        if (destination != null && selected.readerSite(destination) == null) return
        cancelRecovery()
        val tab = current
        when {
            tab == null -> showTab(selected, null, destination)
            destination != null -> tab.load(destination)
            action == Navigation.BACK -> if (tab.view.canGoBack()) tab.history(-1)
            action == Navigation.FORWARD -> if (tab.view.canGoForward()) tab.history(1)
            action == Navigation.RELOAD -> tab.retry()
        }
    }

    override fun reset(network: Network) {
        if (destroyed) return
        if (network == Network.DOUYIN) {
            triedPreload = true
            discardPreload()
        }
        if (selected == network) {
            cancelRecovery()
            cancelAccountRead()
            retiredForPressure = false
        }
        retired.remove(network)
        if (previous?.network == network) releasePrevious()
        pages[network]?.dispose()
        views.reset(network)
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        discardPreload()
        cancelRecovery()
        cancelAccountRead()
        handler.removeCallbacks(backgroundTrim)
        releasePrevious()
        pages.values.toList().forEach { it.dispose() }
        retired.clear()
        views.accounts?.clearImages()
        views.close()
    }

    private fun cancelRecovery() {
        recovery?.let(handler::removeCallbacks)
        recovery = null
    }

    private fun scheduleRecovery(network: Network, profile: String) {
        val key = network to profile
        val next = Runnable {
            recovery = null
            if (destroyed || paused || stopped || covered || selected != network || current != null ||
                retired[network]?.profile != profile) return@Runnable
            if (runCatching { views.activeProfile(network) }.getOrNull() != profile) return@Runnable
            val now = SystemClock.elapsedRealtime()
            lastRecovery.entries.removeAll { now - it.value >= 60_000L }
            if (key in lastRecovery) return@Runnable
            lastRecovery[key] = now
            releasePrevious()
            trimHidden()
            show(network)
        }
        recovery = next
        handler.post(next)
    }

    private inner class Tab(
        val network: Network,
        val profile: String?,
        val view: WebView,
        private val scripts: ReaderScripts?
    ) : WebViewClient() {
        var live = true
            private set
        var started = false
            private set
        var lastSelection = 0L
        var displayed = false
            private set
        val document = DocumentLoad(network)
        private val observation = PageObservation(
            pane, view, document, handler,
            scripts?.let { reader -> { result -> reader.probe(view, network, result) } },
            { kind ->
                activity.markDisplayed(kind)
                views.onFirstDisplay()
                displayed = true
                watchPreloadNetwork()
            }, ::publish
        )
        private val initialInsets = insets
        private var appliedInsets = initialInsets
        private var commitScript: String? = null
        private var removeObserver: (() -> Unit)? = null
        private var pauseInPage = true
        private var resumed: Boolean? = null
        private var inReader = false
        private var hadEditor = false
        private val active get() = live && current === this && document.error.isEmpty() && !paused && !stopped && !covered
        val isProtected get() = hadEditor || (document.error.isEmpty() && !document.inspectContent)

        fun canRetain(): Boolean {
            if (!live || !started || document.waitingForContent || document.error.isNotEmpty() ||
                isProtected || link != null) return false
            // A provider error after activation must not strand the outgoing view outside the map.
            return try {
                views.canRetainAccount && view.url?.substringBefore('#') == document.address
            } catch (_: RuntimeException) {
                false
            }
        }

        @SuppressLint("SetJavaScriptEnabled")
        fun configure() {
            val canMute = views.canMute
            if (canMute) views.mute(view, true)
            // A site-specific rollback must never remove the last playback safeguard.
            pauseInPage = !canMute || network.id !in experiments.disableScriptPause
            if (BuildConfig.TRACE_NAVIGATION) removeObserver = WebKitHooks.observe(view)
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
                mediaPlaybackRequiresUserGesture = !canMute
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
                live && view.hitTestResult.type != WebView.HitTestResult.EDIT_TEXT_TYPE &&
                    network.isReadingPage(view.url.orEmpty())
            }
            commitScript = webTrace("installReader") {
                scripts?.install(view, network, initialInsets, pauseInPage, ::owns) { visible ->
                    if (!live || document.error.isNotEmpty()) return@install
                    if (view.url?.substringBefore('#') != document.address) return@install
                    document.loginVisible = visible
                    publish()
                }
            }
            view.webViewClient = this
            view.webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, value: Int) {
                    if (!owns(view) || document.error.isNotEmpty() || document.progress == value) return
                    document.updateProgress(value)
                    if (active && !progressPosted) {
                        progressPosted = true
                        Choreographer.getInstance().postFrameCallback(progressFrame)
                    }
                }

                override fun onConsoleMessage(message: ConsoleMessage) = true

                override fun onShowFileChooser(
                    webView: WebView,
                    filePathCallback: ValueCallback<Array<Uri>>,
                    fileChooserParams: FileChooserParams
                ): Boolean {
                    if (owns(webView)) filePathCallback.onReceiveValue(null)
                    return true
                }

                override fun onShowCustomView(custom: View, callback: CustomViewCallback) {
                    if (!live) return
                    if (active) activity.enterFullscreen(this@Tab, custom, callback)
                    else callback.onCustomViewHidden()
                }

                override fun onHideCustomView() {
                    if (live) activity.leaveFullscreen(this@Tab)
                }
            }
            pane.addView(view, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }

        private fun owns(sender: WebView) = live && sender === view

        private var progressPosted = false
        private val progressFrame = Choreographer.FrameCallback {
            progressPosted = false
            if (active) publish()
        }

        private fun cancelProgress() {
            if (progressPosted) Choreographer.getInstance().removeFrameCallback(progressFrame)
            progressPosted = false
        }

        fun load(url: String, reload: Boolean = false, redirect: Boolean = false) {
            if (!live) return
            link = null
            if (redirect) document.redirect(url, get = true) else document.start(url)
            try {
                sync()
                if (!live) return
                publish()
                if (!live) return
                webTrace(if (reload) "reload" else "loadUrl") {
                    if (reload) view.reload() else view.loadUrl(url)
                }
                if (live) started = true
            } catch (failure: Exception) {
                broken(failure)
            }
        }

        private fun broken(failure: Exception) {
            if (!live) return
            val visible = current === this
            if (pages[network] === this) retired[network] = restore()
            dispose()
            if (visible) unavailable(network, failure)
        }

        fun retry() {
            // A failed, pending or ambiguous request must never reload a stale page or submit a form.
            val target = document.retryUrl
            val same = document.canReopen && view.url == target
            load(target, reload = same)
        }

        fun history(offset: Int) {
            // Same-document history changes may never get an onPageStarted callback.
            if (document.error.isNotEmpty()) {
                val entries = view.copyBackForwardList()
                val url = entries.getItemAtIndex(entries.currentIndex + offset)?.url ?: return
                if (network.readerSite(url) == null) return
                document.start(url, fromApp = false)
                sync()
                if (!live) return
                publish()
            }
            view.goBackOrForward(offset)
        }

        fun sync(entering: Boolean = false) {
            if (!live) return
            try {
                applyPermissions(entering)
            } catch (failure: RuntimeException) {
                // If this provider cannot revoke audio, do not keep the old player alive.
                broken(failure)
            }
        }

        fun setInReader(value: Boolean) {
            if (!live || inReader == value) return
            inReader = value
            if (!active) return
            try {
                if (views.canMute) views.mute(view, inReader)
                view.importantForAccessibility = if (inReader) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                if (started) syncMedia()
            } catch (failure: RuntimeException) {
                broken(failure)
            }
        }

        private fun applyPermissions(entering: Boolean) {
            val shown = current === this && document.error.isEmpty()
            val allow = active
            if (resumed != allow) {
                resumed = allow
                if (allow) {
                    updatePlayerInsets()
                    view.visibility = View.VISIBLE
                    view.importantForAccessibility = if (inReader) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                    view.onResume()
                    if (started) syncMedia(entering)
                    if (views.canMute) views.mute(view, inReader)
                } else {
                    if (views.canMute) views.mute(view, true)
                    activity.leaveFullscreen(this)
                    cancelProgress()
                    view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    if (view.hasFocus()) hadEditor = view.hitTestResult?.type == WebView.HitTestResult.EDIT_TEXT_TYPE
                    view.clearFocus()
                    if (started) syncMedia()
                    view.onPause()
                }
            }
            view.visibility = if (shown) View.VISIBLE else View.INVISIBLE
            observation.update(allow)
        }

        private fun syncMedia(entering: Boolean = false) {
            if (!live || !pauseInPage) return
            val play = entering && active && network == Network.DOUYIN && views.canMute
            scripts?.media(view, network, active && !inReader, play && !inReader)
        }

        fun publish() {
            if (!live) return
            if (previous === this && !canRetain()) {
                // Avoid destroying a view synchronously inside its own provider callback.
                handler.post { if (previous === this && !canRetain()) dispose() }
            }
            if (current !== this || pages[network] !== this) return
            cancelProgress()
            observation.update(active)
            val address = document.address ?: view.url.orEmpty()
            val state = document.state(address, view.canGoBack(), view.canGoForward())
            notify(if (observation.slow) state.copy(slowLoading = true) else state)
        }

        fun retire() {
            if (!live) return
            val selectedPage = current === this
            if (selectedPage) retiredForPressure = !hadEditor && document.canReopen
            if (pages[network] === this) retired[network] = restore()
            dispose()
            if (selectedPage && !retiredForPressure) {
                notify(PageState(network, progress = 100, error = "后台页面已释放，请重新进入网站"))
            }
        }

        private fun restore() = Restore(profile, PostLink.parse(document.retryUrl))

        fun dispose(rendererGone: Boolean = false) {
            if (!live) return
            live = false
            if (warmTab === this) takePreload()
            link = null
            commitScript = null
            document.discardAddresses()
            observation.deactivate()
            cancelProgress()
            if (current === this) {
                current = null
                cancelAccountRead()
            }
            if (previous === this) previous = null
            if (pages[network] === this) pages.remove(network)
            webTrace(if (rendererGone) "rendererGone" else "destroy") {
                // After renderer death, remove and destroy without querying the WebView or its client.
                if (!rendererGone) runCatching { if (views.canMute) views.mute(view, true) }
                if (!rendererGone) runCatching { removeObserver?.invoke() }
                removeObserver = null
                runCatching { activity.leaveFullscreen(this, notifyOwner = !rendererGone) }
                if (!rendererGone && resumed != false) runCatching { view.onPause() }
                runCatching { pane.removeView(view) }
                if (!rendererGone) runCatching { view.stopLoading() }
                runCatching { view.destroy() }
            }
        }

        private var link: String? = null
        private var linkIsGet = false

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!owns(view)) return true
            if (!request.isForMainFrame) return request.url.scheme != "https"
            if (document.error.isNotEmpty()) return true
            val url = request.url.toString()
            val site = network.readerSite(url) ?: return true
            if (!request.isRedirect) {
                // This may be a same-document jump or be cancelled. Wait for a real start.
                link = url.substringBefore('#')
                linkIsGet = request.method == "GET"
                return false
            }
            link = null
            // Direct loads of the Reels login redirect can return an empty 429.
            if (network == Network.INSTAGRAM && document.openingHome &&
                request.method == "GET" && !request.hasGesture() && site.isReelsLogin()) {
                load(INSTAGRAM_LANDING, redirect = true)
                return true
            }
            document.redirect(url, get = request.method == "GET")
            publish()
            return false
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            // Provider worker thread. Never access tab or activity state here.
            if (!request.isForMainFrame || network.readerSite(request.url.toString()) != null) return null
            return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), null)
        }

        private fun reportFailure(message: String, restricted: Boolean = false) {
            link = null
            document.fail(message, restricted)
            if (warmTab === this) handler.post { if (warmTab === this) discardPreload() }
            sync()
            publish()
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (!owns(view)) return
            if (network.readerSite(url) == null) {
                view.stopLoading()
                return reportFailure("仅支持浏览帖子", restricted = true)
            }
            val observed = link == url.substringBefore('#')
            link = null
            if (observed) document.start(url, fromApp = false, get = linkIsGet)
            if (!document.pageStarted(url)) return
            hadEditor = false
            sync()
            publish()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, reload: Boolean) {
            if (!owns(view) || url != view.url) return
            if (network.site(url) != null && network.readerSite(url) == null) {
                return reportFailure("仅支持浏览帖子", restricted = true)
            }
            if (!document.history(url)) return
            link = null
            syncMedia()
            updatePlayerInsets()
            publish()
            if (observation.slow) observation.checkLateContent()
        }

        fun updatePlayerInsets() {
            if (!active || appliedInsets == insets) return
            val page = network.site(view.url.orEmpty()) ?: return
            if (network.readerLayout(page.encodedPath) != PageLayout.VIDEO) return
            appliedInsets = insets
            view.evaluateJavascript(
                "document.documentElement?.style.setProperty('--chuan-top', '" + insets.top + "px');" +
                    "document.documentElement?.style.setProperty('--chuan-bottom', '" + insets.bottom + "px')", null
            )
        }

        override fun onPageCommitVisible(view: WebView, url: String) = visible(view, url, finished = false)

        override fun onPageFinished(view: WebView, url: String) = visible(view, url, finished = true)

        private fun visible(view: WebView, url: String, finished: Boolean) {
            val first = document.waitingForContent
            if (!owns(view) || !document.visible(url, view.url, finished)) return
            webTrace(if (finished) "pageFinished" else "commitVisible") {
                link = null
                if (first) {
                    commitScript?.let { view.evaluateJavascript(it, null) }
                    syncMedia()
                }
                if (first || !finished) appliedInsets = initialInsets
                updatePlayerInsets()
                publish()
                if (finished) observation.checkLateContent()
            }
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, failure: WebResourceError) {
            if (!owns(view) || !request.isForMainFrame || !document.matches(request.url.toString(), view.url)) return
            reportFailure(when (failure.errorCode) {
                ERROR_TIMEOUT -> "连接超时，请稍后重试"
                ERROR_FAILED_SSL_HANDSHAKE -> "无法建立安全连接"
                else -> "网页载入失败，请检查网络后重试"
            })
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (!owns(view) || !request.isForMainFrame || !document.matches(request.url.toString(), view.url)) return
            document.receivedHttpError()
            network.emptyResponseError(response.statusCode, response.responseHeaders)?.let { reportFailure(it) }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (!owns(view)) return true
            val visible = current === this
            val recover = experiments.recoverRenderer && active && document.canReopen && !detail.didCrash()
            if (pages[network] === this) retired[network] = restore()
            dispose(rendererGone = true)
            if (visible) {
                notify(PageState(network, progress = 100, error = "网页已关闭，请重新打开"))
                if (recover && profile != null) scheduleRecovery(network, profile)
            }
            return true
        }
    }
}
