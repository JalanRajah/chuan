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
    val waitingForContent get() = pending != null && error.isEmpty()

    fun start(url: String) {
        pending = url.substringBefore('#')
        destination = network.publicDestination(url)
        progress = 1
        error = ""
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
        if (error.isNotEmpty() || !matches(url, currentUrl) || network.site(url) == null) return
        pending = null
        if (finished) progress = 100
    }

    fun fail(message: String) {
        error = message
        pending = null
        progress = 100
    }

    fun state(url: String, back: Boolean, forward: Boolean): PageState {
        val state = network.summary(url, back, forward, progress, error)
        return if (waitingForContent) state.copy(waitingForContent = true, post = null) else state
    }
}
