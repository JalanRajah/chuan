package app.chuan

import android.content.Context
import android.os.Build
import android.os.Trace
import android.webkit.WebView
import androidx.webkit.Navigation as WebNavigation
import androidx.webkit.NavigationListener
import androidx.webkit.Page
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import androidx.webkit.WebViewStartUpResult
import androidx.webkit.WebViewStartupException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import java.util.concurrent.atomic.AtomicBoolean

/** Opt-in only. Neither startup outcome nor a navigation signal can select a tab or load a URL. */
internal object WebKitHooks : WebKitOptions {
    private val initiated = AtomicBoolean()

    override fun prepare(context: Context) {
        if (!initiated.compareAndSet(false, true)) return
        val span = WebSpan("backgroundStartup")
        val config = WebViewStartUpConfig.Builder(Dispatchers.IO.asExecutor())
            .setShouldRunUiThreadStartUpTasks(false).build()
        try {
            WebViewCompat.startUpWebView(context, config,
                object : WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException> {
                    override fun onResult(result: WebViewStartUpResult) = span.end()
                    override fun onError(error: WebViewStartupException) = webTrace("startupFailed") { span.end() }
                })
        } catch (_: Exception) {
            webTrace("startupUnavailable") { span.end() }
        }
    }

    override fun observe(view: WebView): (() -> Unit)? {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.NAVIGATION_LISTENER)) return null
        // Observation only. WebViewClient remains the sole policy and UI state owner.
        val listener = object : NavigationListener {
            private var latest: WebNavigation? = null
            private var visible: Page? = null

            override fun onNavigationStarted(navigation: WebNavigation) {
                webTrace(if (navigation.isSameDocument) "sameDocument" else "navigationStart") {
                    latest = navigation
                }
            }

            override fun onNavigationRedirected(navigation: WebNavigation) {
                if (latest === navigation) webTrace("navigationRedirect") {}
            }

            override fun onNavigationCompleted(navigation: WebNavigation) {
                val event = when {
                    latest !== navigation -> "navigationSuperseded"
                    !navigation.didCommit() -> "navigationCancelled"
                    navigation.didCommitErrorPage() -> "navigationError"
                    else -> "navigationCommitted"
                }
                webTrace(event) {
                    if (latest === navigation && navigation.didCommit()) visible = navigation.page
                }
            }

            override fun onFirstContentfulPaintMillis(page: Page, durationMillis: Long) {
                if (Build.VERSION.SDK_INT >= 29 && page === visible) Trace.setCounter("Chuan.fcpMs", durationMillis)
            }
        }
        try {
            WebViewCompat.addNavigationListener(view, listener)
        } catch (_: RuntimeException) {
            webTrace("navigationObserverUnavailable") {}
            return null
        }
        return { WebViewCompat.removeNavigationListener(view, listener) }
    }
}
