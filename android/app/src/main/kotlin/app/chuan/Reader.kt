package app.chuan

import android.content.res.AssetManager
import android.webkit.WebView
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import okhttp3.HttpUrl
import org.json.JSONArray
import org.json.JSONObject

// The same anchored expressions drive native insets, page styles and allowed links.
// An allowed landing page can still need the safe layout. Auth pages never get reader CSS.
private class ReaderPaths(signIn: String, vararg pages: Pair<PageLayout, String>) {
    val routes = pages.associate { (layout, path) -> layout to Regex("^/(?:$path)$") }
    val auth = Regex("^/(?:$signIn)(?:/.*)?$")
    fun layout(path: String) = routes.entries.firstOrNull { it.value.matches(path) }?.key
    fun allows(path: String) = layout(path) != null || auth.matches(path)
}

private val paths = mapOf(
    Network.INSTAGRAM to ReaderPaths(
        "accounts/(?:login|onetap|two_factor|confirm_email|password/reset)|challenge|checkpoint|auth_platform",
        PageLayout.SAFE to "",
        PageLayout.DETAIL to "p/[A-Za-z0-9_-]+/?",
        PageLayout.VIDEO to "(?:reels|(?:reels?|tv)/[A-Za-z0-9_-]+)/?"
    ),
    Network.X to ReaderPaths(
        "login|i/flow/(?:login|verify_account|challenge|two_factor_authentication|password_reset)|i/jf/onboarding/web|account/access|sessions",
        PageLayout.SAFE to "",
        PageLayout.FEED to "home/?",
        // A photo or video viewer on X has its own close button and header.
        PageLayout.DETAIL to "(?:(?:[A-Za-z0-9_]+|i/web)/status/[0-9]+(?:/(?:photo|video)/[0-9]+)?|i/article/[0-9]+)/?"
    ),
    Network.XIAOHONGSHU to ReaderPaths(
        "login|website-login|captcha|security/verify",
        PageLayout.FEED to "(?:explore/?)?",
        PageLayout.DETAIL to "(?:explore|discovery/item|user/profile/[a-fA-F0-9]{24})/[a-fA-F0-9]{24}/?"
    ),
    Network.DOUYIN to ReaderPaths(
        "login|passport/web/login|verify|captcha",
        PageLayout.VIDEO to "(?:(?:video/[0-9]{1,24}|follow)/?)?",
        PageLayout.FEED to "user/self/?",
        PageLayout.DETAIL to "note/[0-9]{1,24}/?"
    )
)

private val Network.readerPaths get() = paths.getValue(this)

// Only the live X browser can follow the site's own tabs, profiles and search routes.
// Both modes enforce the same HTTPS, port and exact first-party host checks.
internal fun Network.readerSite(raw: String, xWebsite: Boolean = false): HttpUrl? =
    site(raw)?.takeIf { (xWebsite && this == Network.X) || readerPaths.allows(it.encodedPath) }

internal fun Network.readerLayout(path: String) = readerPaths.layout(path)

internal fun Network.readerSignIn(path: String) = readerPaths.auth.matches(path)

internal fun Network.isReadingPage(raw: String): Boolean = site(raw)?.let { readerLayout(it.encodedPath) != null } == true

internal data class ReaderInsets(val top: Int = 0, val bottom: Int = 0)

internal class ReaderScripts(private val assets: AssetManager) {
    // If the worker is still reading at first install, the UI must not wait for a lazy lock.
    private val script by lazy(LazyThreadSafetyMode.PUBLICATION) {
        webTrace("readerAsset") { assets.open("reader.js").bufferedReader().use { it.readText() } }
    }
    private val xhsLogin by lazy { assets.open("xhs-login.js").bufferedReader().use { it.readText() } }
    private val xhsFeed by lazy { assets.open("xhs-feed.js").bufferedReader().use { it.readText() } }
    private val account by lazy { assets.open("account.js").bufferedReader().use { it.readText() } }
    private val xMotion by lazy { assets.open("x-home-motion.js").bufferedReader().use { it.readText() } }

    // Only the browser launcher opts in. The original reader keeps its own navigation policy.
    private val mobileStyles = Network.entries.associateWith { site ->
        lazy {
            fun css(name: String) = assets.open("ios/$name.css").bufferedReader().use { it.readText() }
            JSONObject().put("base", css(site.id)).apply {
                if (site == Network.X) put("home", css("x-home"))
            }.toString()
        }
    }

    fun prepare() {
        script
    }

    fun media(view: WebView, network: Network, active: Boolean, playOnEntry: Boolean) {
        if (!network.isReadingPage(view.url.orEmpty())) return
        val enter = if (playOnEntry) ",true" else ""
        view.evaluateJavascript("window[Symbol.for('chuan.reader')]?.setActive?.($active$enter);void 0", null)
    }

    fun probe(view: WebView, network: Network, result: (Boolean?) -> Unit) {
        if (!network.isReadingPage(view.url.orEmpty())) return result(null)
        view.evaluateJavascript("window[Symbol.for('chuan.reader')]?.hasContent?.() === true") {
            result(it?.toBooleanStrictOrNull())
        }
    }

    fun readAccount(view: WebView, network: Network, identityOnly: Boolean,
                    receive: (String?) -> Unit) {
        val url = network.site(view.url.orEmpty()) ?: return
        if (network.readerLayout(url.encodedPath) == null) return
        val host = JSONObject.quote(url.host)
        val path = JSONObject.quote(url.encodedPath)
        view.evaluateJavascript("($account)('${network.id}',$host,$path,$identityOnly)", receive)
    }

    /** Return a commit-time fallback only on WebViews without document-start support. */
    fun install(
        view: WebView, network: Network, insets: ReaderInsets, pauseInPage: Boolean,
        acceptsShade: (WebView) -> Boolean, liveBrowser: Boolean = false, setLoginShade: (Boolean) -> Unit
    ): String? {
        val origins = network.webHosts.map { "https://$it" }.toSet()
        // Only the top-level XHS document can request the two chrome tint states.
        // No replies, JavaScript interface, navigation commands or form data.
        if (network == Network.XIAOHONGSHU &&
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(view, "chuanLoginShade", origins) { sender, message, origin, main, _ ->
                if (!main || !acceptsShade(sender) || message.type != WebMessageCompat.TYPE_STRING) {
                    return@addWebMessageListener
                }
                val url = sender.url.orEmpty()
                if (origin.host != network.site(url)?.host) return@addWebMessageListener
                when (message.data) {
                    "show" -> if (network.isReadingPage(url)) setLoginShade(true)
                    "hide" -> setLoginShade(false)
                }
            }
        }
        val arguments = listOf(
            JSONObject.quote(network.id), JSONArray(origins).toString(),
            JSONObject(network.readerPaths.routes.entries.associate { it.key.name to it.value.pattern }).toString(),
            JSONObject.quote(network.readerPaths.auth.pattern),
            insets.top.toString(), insets.bottom.toString(), readerClearance.value.toInt().toString(),
            pauseInPage.toString()
        ).joinToString(",")
        val extensions = when {
            network == Network.XIAOHONGSHU -> ",($xhsLogin),($xhsFeed)"
            liveBrowser -> ",null,null"
            else -> ""
        }
        val styles = if (liveBrowser) "," + mobileStyles.getValue(network).value else ""
        val motion = if (liveBrowser && network == Network.X) ",($xMotion)" else ""
        val source = "($script)($arguments$extensions$styles$motion);"
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return source
        WebViewCompat.addDocumentStartJavaScript(view, source, origins)
        return null
    }
}
