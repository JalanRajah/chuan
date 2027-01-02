package app.chuan

import okhttp3.HttpUrl

/** Facts for one main document. Raw addresses are only used here, in memory, to match callbacks. */
internal class DocumentLoad(private val network: Network, private val xWebsite: Boolean = false) {
    var attempt = 0L
        private set
    var progress = 0
        private set
    var error = ""
        private set
    var loginVisible = false
    var destination = network.home
        private set
    var confirmedPost: PostLink? = null
        private set
    private var pending: String? = null
    private var committed: String? = null
    private var requestedHome = false
    private var knownGet = false
    private var sawStart = false
    private var committedBeforeStart = false
    private var host = network.domain
    private var layout: PageLayout? = null
    private var siteSignIn = false
    private var httpFailure = false
    // A provider can still report the old URL while the next request is in flight.
    private val superseded = linkedSetOf<String>()

    val address get() = pending ?: committed
    val waitingForContent get() = pending != null && error.isEmpty()
    val openingHome get() = waitingForContent && requestedHome
    val reading get() = !loginVisible && layout != null
    val inspectContent get() = reading && layout != PageLayout.SAFE && !httpFailure
    val canReopen get() = knownGet && inspectContent && !waitingForContent && error.isEmpty() &&
        (confirmedPost != null || committed == network.home)
    val retryUrl: String get() {
        val target = address.orEmpty()
        if (knownGet && network == Network.INSTAGRAM &&
            (target == INSTAGRAM_LANDING || target == INSTAGRAM_LANDING + "accounts/login/" ||
                network.readerSite(target)?.isReelsLogin() == true)) {
            return INSTAGRAM_LANDING
        }
        return if (knownGet && reading) destination else network.home
    }

    fun start(url: String, fromApp: Boolean = true, get: Boolean = fromApp) {
        attempt++
        error = ""
        httpFailure = false
        progress = 1
        target(url, get)
        requestedHome = fromApp && pending == network.home
    }

    private fun target(url: String, get: Boolean) {
        pending?.let { superseded.add(it) }
        if (superseded.size > 12) superseded.remove(superseded.first())
        pending = url.substringBefore('#')
        describe(network.site(url))
        committedBeforeStart = false
        sawStart = false
        requestedHome = false
        loginVisible = false
        knownGet = get
        destination = network.publicDestination(url)
    }

    /** An explicit main-frame redirect can legitimately go back to an earlier address. */
    fun redirect(url: String, get: Boolean) {
        if (error.isNotEmpty()) return
        if (pending == null) start(url, fromApp = false, get = get) else target(url, get)
    }

    fun pageStarted(url: String): Boolean {
        // Chromium can start its own error page for the very URL that just failed.
        if (error.isNotEmpty()) return false
        val next = url.substringBefore('#')
        if (committedBeforeStart && next == committed) {
            committedBeforeStart = false
            return false
        }
        when {
            next == pending -> Unit
            pending == null -> start(url, fromApp = false)
            next == committed || next in superseded -> return false
            else -> target(url, get = false)
        }
        sawStart = true
        return true
    }

    fun updateProgress(value: Int) {
        if (error.isEmpty()) progress = value.coerceIn(0, 100)
    }

    fun matches(url: String, currentUrl: String?): Boolean {
        if (error.isNotEmpty()) return false
        val target = url.substringBefore('#')
        return target == (address ?: currentUrl?.substringBefore('#'))
    }

    /** Some login/region redirects commit before WebViewClient receives a start. */
    fun visible(url: String, currentUrl: String?, finished: Boolean): Boolean {
        if (error.isNotEmpty()) return false
        val site = network.readerSite(url, xWebsite) ?: return false
        val next = url.substringBefore('#')
        if (next != address) {
            if (finished || pending == null || next == committed || next in superseded ||
                next != currentUrl?.substringBefore('#')) return false
            knownGet = false
        }
        committedBeforeStart = !finished && pending != null && (!sawStart || pending != next)
        pending = null
        superseded.clear()
        confirm(next, site)
        if (finished) progress = 100
        return true
    }

    /** A pushState must never promote the old page while a different document is pending. */
    fun history(url: String): Boolean {
        if (pending != null || committed == null || error.isNotEmpty()) return false
        val site = network.readerSite(url, xWebsite) ?: return false
        val next = url.substringBefore('#')
        if (next != committed) confirm(next, site)
        return true
    }

    private fun describe(site: HttpUrl?) {
        host = site?.host ?: network.domain
        layout = site?.let { network.readerLayout(it.encodedPath) }
        siteSignIn = xWebsite && network == Network.X && site != null && network.readerSignIn(site.encodedPath)
    }

    private fun confirm(next: String, site: HttpUrl) {
        committed = next
        describe(site)
        if (layout == null) {
            loginVisible = false
            knownGet = false
        }
        confirmedPost = PostLink.parse(next)?.takeIf { it.network == network }
        destination = confirmedPost?.url ?: network.home
    }

    /** Keep an official challenge/error body usable, but never proactively reopen it. */
    fun receivedHttpError() {
        httpFailure = true
    }

    fun fail(message: String, restricted: Boolean = false) {
        if (error.isNotEmpty()) return
        loginVisible = false
        if (restricted) {
            knownGet = false
            confirmedPost = null
            destination = network.home
        }
        error = message
        progress = 100
    }

    fun state(url: String, back: Boolean, forward: Boolean): PageState {
        // Progress and warm switches reuse the accepted location. Do not parse the same
        // URL and post, or re-run all route expressions, on every UI update.
        val state = if (pending != null || url == committed) PageState(
            network, host, back, forward, progress, error.ifEmpty { null },
            post = confirmedPost.takeIf { pending == null && error.isEmpty() },
            waitingForContent = waitingForContent, layout = layout ?: PageLayout.SAFE,
            loginVisible = siteSignIn && error.isEmpty()
        ) else network.summary(url, back, forward, progress, error)
        if (state.waitingForContent) return state
        return if (loginVisible && network == Network.XIAOHONGSHU && error.isEmpty() &&
            (state.layout == PageLayout.FEED || state.layout == PageLayout.DETAIL)) {
            state.copy(loginVisible = true)
        } else state
    }

    fun discardAddresses() {
        pending = null
        committed = null
        superseded.clear()
    }
}
