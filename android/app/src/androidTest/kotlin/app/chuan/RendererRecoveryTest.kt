package app.chuan

import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.lifecycle.LifecycleRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/** Exercise the real tab client and an actual renderer in an isolated debug application. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class RendererRecoveryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun <T> ui(action: () -> T): T {
        val task = FutureTask { action() }
        instrumentation.runOnMainSync(task)
        return task.get()
    }

    @Test fun terminatedRendererIsRemovedAndManualRetryRebindsTheSameProfileAndPost() {
        assumeTrue(ui { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) })
        val binding = "chuan-browser-x-" + UUID.randomUUID()
        val post = requireNotNull(PostLink.parse("https://x.com/fixture/status/123"))
        val requests = mutableListOf<String>()
        val initial = CompletableFuture<PageState>()
        val gone = CompletableFuture<PageState>()
        val restored = CompletableFuture<PageState>()
        val pane = ui { FrameLayout(context) }
        val tabs = ui {
            val host = object : BrowserWindow {
                override val lifecycle = LifecycleRegistry(this)
                override fun enterFullscreen(owner: Any, custom: View, callback: WebChromeClient.CustomViewCallback) =
                    callback.onCustomViewHidden()
                override fun leaveFullscreen(owner: Any?, notifyOwner: Boolean) = Unit
                override fun markDisplayed(kind: String) = Unit
            }
            val provider = AndroidSiteWebViews(context) { owner ->
                object : WebView(owner) {
                    override fun loadUrl(url: String) {
                        // No request is sent. Keep the real origin policy, profile binding and client.
                        settings.blockNetworkLoads = true
                        requests += url
                        loadDataWithBaseURL(url, "<!doctype html><article>Offline</article>", "text/html", "UTF-8", null)
                    }
                }
            }
            val isolated = object : SiteWebViews by provider {
                override fun activeProfile(network: Network) = binding
                override fun onFirstDisplay() = Unit
            }
            BrowserTabs(host, pane, isolated, WebExperiments(recoverRenderer = false)) { state ->
                if (!state.waitingForContent) when {
                    !initial.isDone -> initial.complete(state)
                    !gone.isDone && state.error != null -> gone.complete(state)
                    gone.isDone -> restored.complete(state)
                }
            }
        }
        try {
            ui { tabs.show(Network.X, post) }
            val loaded = initial.get(120, TimeUnit.SECONDS)
            assertNull(loaded.error)
            assertEquals(post, loaded.post)
            val original = ui {
                val view = pane.getChildAt(0) as WebView
                assertEquals(binding, WebViewCompat.getProfile(view).name)
                assertTrue(requireNotNull(view.webViewRenderProcess).terminate())
                view
            }
            assertNotNull(gone.get(120, TimeUnit.SECONDS).error)
            ui {
                assertEquals(0, pane.childCount)
                tabs.navigate(Navigation.RELOAD)
            }
            val next = restored.get(120, TimeUnit.SECONDS)
            assertNull(next.error)
            assertEquals(post, next.post)
            ui {
                val replacement = pane.getChildAt(0) as WebView
                assertNotSame(original, replacement)
                assertEquals(binding, WebViewCompat.getProfile(replacement).name)
                assertEquals(listOf(post.url, post.url), requests)
            }
        } finally {
            ui { tabs.destroy() }
        }
    }
}
