package app.chuan

/** One main-frame load per tab. Loading progress alone says nothing about the first visible frame. */
internal class DocumentLoad(private val network: Network) {
    var progress = 0
        private set
    var error = ""
        private set
    var destination = network.home
        private set
    private var pending: String? = null
    private var requestedHome = false
    var loginVisible = false
    val waitingForContent get() = pending != null && error.isEmpty()
    val openingHome get() = waitingForContent && requestedHome

    fun start(url: String, fromApp: Boolean = true) {
        loginVisible = false
        pending = url.substringBefore('#')
        requestedHome = fromApp && pending == network.home
        destination = network.publicDestination(url)
        progress = 1
        error = ""
    }

    fun pageStarted(url: String) {
        // Chromium can start its own error page for the very URL that just failed.
        // Only a fresh navigation (including an explicit retry) should clear that failure.
        if (pending != url.substringBefore('#')) start(url, fromApp = false)
    }

    fun updateProgress(value: Int) {
        if (error.isEmpty()) progress = value.coerceIn(0, 100)
    }

    // A redirect can commit a different URL. Ignore completions from a superseded navigation.
    fun matches(url: String, currentUrl: String?): Boolean {
        val target = url.substringBefore('#')
        return target == pending || target == currentUrl?.substringBefore('#') ||
            (pending == null && currentUrl.isNullOrEmpty())
    }

    fun visible(url: String, currentUrl: String?, finished: Boolean) {
        if (!matches(url, currentUrl) || network.site(url) == null) return
        pending = null
        if (finished) progress = 100
    }

    fun fail(message: String) {
        loginVisible = false
        error = message
        progress = 100
    }

    fun state(url: String, back: Boolean, forward: Boolean): PageState {
        // WebView.url may be blank or still point at the previous page until the first commit.
        val state = network.summary(pending ?: url, back, forward, progress, error)
        if (waitingForContent) return state.copy(waitingForContent = true, post = null)
        return if (loginVisible && network == Network.XIAOHONGSHU && error.isEmpty() &&
            (state.layout == PageLayout.FEED || state.layout == PageLayout.DETAIL)) {
            state.copy(loginVisible = true)
        } else state
    }
}
