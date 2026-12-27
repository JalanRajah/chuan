package app.chuan

import android.net.Uri
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.FrameLayout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Use the app's actual navigation and WebView callbacks with a local, network-free Android shadow. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class BrowserTabsTest {
    private val activity = Robolectric.buildActivity(BrowserActivity::class.java).get()
    private val pane = FrameLayout(activity)
    private val muted = mutableMapOf<WebView, Boolean>()
    private val views = object : SiteWebViews {
        override fun create(network: Network) = WebView(activity)
        override fun reset(network: Network) {}
        override val canMute = true
        override fun mute(view: WebView, muted: Boolean) { this@BrowserTabsTest.muted[view] = muted }
    }
    private val states = mutableListOf<PageState>()
    private val tabs = BrowserTabs(activity, pane, views) { states += it }
    private val ig = Network.INSTAGRAM
    private val x = Network.X

    @After fun close() = tabs.destroy()

    @Test fun reelsIsFirstAndReturningFromXDoesNotReloadTheReel() {
        tabs.show(ig)
        assertEquals(1, pane.childCount)
        val first = pane.getChildAt(0) as WebView
        assertEquals("https://www.instagram.com/reels/", shadowOf(first).lastLoadedUrl)
        assertTrue(first.settings.javaScriptEnabled)
        assertTrue(first.settings.domStorageEnabled)
        assertTrue(first.settings.loadsImagesAutomatically)
        assertFalse(first.settings.mediaPlaybackRequiresUserGesture)
        val reel = "https://www.instagram.com/reel/ThisVideo/"
        first.loadUrl(reel)
        first.webViewClient.onPageStarted(first, reel, null)
        first.webViewClient.onPageFinished(first, reel)
        tabs.show(x)
        val second = pane.getChildAt(1) as WebView
        assertEquals("https://x.com/home", shadowOf(second).lastLoadedUrl)
        assertEquals(View.INVISIBLE, first.visibility)
        assertEquals(true, muted[first])
        first.webViewClient.onPageFinished(first, reel)
        assertEquals(x, states.last().network)
        tabs.show(ig)
        assertEquals(2, pane.childCount)
        assertEquals(View.VISIBLE, first.visibility)
        assertEquals(reel, shadowOf(first).lastLoadedUrl)
        assertEquals(false, muted[first])
        assertEquals(true, muted[second])
        tabs.pause(true)
        assertEquals(true, muted[first])
        tabs.pause(false)
        assertEquals(false, muted[first])
        tabs.navigate(Navigation.HOME)
        assertEquals(ig.home, shadowOf(first).lastLoadedUrl)
    }

    @Test fun subresourceFailuresKeepThePageVisibleAndEmptyMainFrameCanRetry() {
        tabs.show(x)
        val view = pane.getChildAt(0) as WebView
        val client = view.webViewClient
        client.onPageStarted(view, x.home, null)
        val denied = WebResourceResponse("text/html", "utf-8", 403, "Forbidden",
            mapOf("content-length" to "0"), null)
        client.onReceivedHttpError(view, request(false), denied)
        assertNull(states.last().error)
        assertEquals(View.VISIBLE, view.visibility)
        client.onReceivedHttpError(view, request(true), denied)
        client.onPageFinished(view, x.home)
        assertTrue(states.last().error.orEmpty().contains("403"))
        assertEquals(View.INVISIBLE, view.visibility)
        assertEquals(true, muted[view])
        tabs.navigate(Navigation.RELOAD)
        assertNull(states.last().error)
        assertEquals(View.VISIBLE, view.visibility)
        assertTrue(states.last().waitingForContent)
        client.onPageCommitVisible(view, x.home)
        assertFalse(states.last().waitingForContent)
    }

    @Test fun instagramLoginCanRedirectBackToReelsWithoutLosingThePage() {
        tabs.show(ig)
        val view = pane.getChildAt(0) as WebView
        val client = view.webViewClient
        val login = "https://www.instagram.com/accounts/login/?next=%2Freels%2F"
        view.loadUrl(login)
        client.onPageStarted(view, login, null)
        client.onPageCommitVisible(view, login)
        assertFalse(states.last().waitingForContent)
        assertNull(states.last().post)
        assertEquals(View.VISIBLE, view.visibility)
        view.loadUrl(ig.home)
        client.onPageStarted(view, ig.home, null)
        client.onPageFinished(view, login)
        assertTrue(states.last().waitingForContent)
        client.onPageFinished(view, ig.home)
        assertFalse(states.last().waitingForContent)
        assertNull(states.last().error)
        assertSame(view, pane.getChildAt(0))
    }

    private fun request(main: Boolean) = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(x.home)
        override fun isForMainFrame() = main
        override fun isRedirect() = false
        override fun hasGesture() = false
        override fun getMethod() = "GET"
        override fun getRequestHeaders() = mutableMapOf<String, String>()
    }
}
