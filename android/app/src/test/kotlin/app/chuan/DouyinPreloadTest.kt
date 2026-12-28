package app.chuan

import android.app.Activity
import android.content.ComponentCallbacks2
import android.net.NetworkCapabilities
import android.os.Looper
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.lifecycle.LifecycleRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], manifest = Config.NONE)
class DouyinPreloadTest {
    private val host = Robolectric.buildActivity(Activity::class.java).setup()
    private val pane = FrameLayout(host.get())
    private val window = object : BrowserWindow {
        override val lifecycle = LifecycleRegistry(this)
        override fun markDisplayed(kind: String) = Unit
        override fun enterFullscreen(owner: Any, custom: View, callback: WebChromeClient.CustomViewCallback) = Unit
        override fun leaveFullscreen(owner: Any?, notifyOwner: Boolean) = Unit
    }
    private val wifi = object : PreloadNetwork {
        var available = false
        var listener: ((Boolean) -> Unit)? = null
        override fun watch(changed: (Boolean) -> Unit) {
            listener = changed
            changed(available)
        }
        override fun allowed() = available
        override fun close() { listener = null }
        fun change(value: Boolean) {
            available = value
            listener?.invoke(value)
        }
    }
    private val loads = mutableListOf<String>()
    private val states = mutableListOf<PageState>()
    private val dy = Network.DOUYIN
    private inner class Page : WebView(host.get()) {
        var muted = false
        var paused = false
        var disposed = false
        override fun onPause() { paused = true }
        override fun onResume() { paused = false }
        override fun destroy() { disposed = true; super.destroy() }
        override fun loadUrl(url: String) {
            loads += url
            super.loadUrl(url)
        }
        override fun postVisualStateCallback(requestId: Long, callback: VisualStateCallback) {
            callback.onComplete(requestId)
        }
        fun commit() {
            val address = shadowOf(this).lastLoadedUrl
            webViewClient.onPageStarted(this, address, null)
            webViewClient.onPageFinished(this, address)
        }
    }
    private val views = object : SiteWebViews {
        override var lowRam = false
        override var canMute = true
        var fail = false
        var account = "first"
        override fun activeProfile(network: Network) = account
        override fun create(network: Network, profile: String?): WebView {
            if (fail && network == dy) throw BrowserError("Test provider failure")
            return Page()
        }
        override fun reset(network: Network) = Unit
        override fun mute(view: WebView, muted: Boolean) { (view as Page).muted = muted }
    }
    private val tabs = BrowserTabs(window, pane, views, preloadNetwork = wifi) { states += it }
    private val player get() = pane.getChildAt(1) as Page
    private val main = shadowOf(Looper.getMainLooper())
    private fun advance(ms: Long = 2_000L) = main.idleFor(ms, TimeUnit.MILLISECONDS)

    private fun displayFirstPage(wireless: Boolean = true) {
        wifi.available = wireless
        host.get().setContentView(pane)
        tabs.show(Network.INSTAGRAM)
        main.idle()
        pane.layout(0, 0, 400, 800)
        val first = pane.getChildAt(0) as Page
        first.right = 400
        first.bottom = 800
        first.commit()
        pane.viewTreeObserver.dispatchOnPreDraw()
        assertNotNull("first display starts observing the network", wifi.listener)
    }

    @After fun finish() {
        tabs.destroy()
        host.pause().stop().destroy()
    }

    @Test fun delayedWifiLoadIsHiddenAndTheSameInFlightPlayerIsClaimedOnce() {
        displayFirstPage(wireless = false)
        advance()
        assertEquals(listOf(Network.INSTAGRAM.home), loads)
        wifi.change(true)
        advance(600)
        assertEquals(1, pane.childCount)
        advance()
        val ready = player
        assertTrue(ready.paused && ready.muted)
        assertEquals(View.INVISIBLE, ready.visibility)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, ready.importantForAccessibility)
        assertTrue(states.all { it.network == Network.INSTAGRAM })
        tabs.show(dy)
        assertSame(ready, player)
        assertFalse(ready.paused || ready.muted)
        assertEquals(View.VISIBLE, ready.visibility)
        assertEquals(dy, states.last().network)
        assertNull(wifi.listener)
        wifi.change(false)
        advance(125_000)
        assertFalse(ready.disposed)
        assertEquals(listOf(Network.INSTAGRAM.home, dy.home), loads)
    }

    @Test fun completedWarmTabDoesNotPublishUntilSelected() {
        displayFirstPage()
        advance()
        val before = states.size
        player.commit()
        assertEquals(before, states.size)
        assertTrue(player.paused && player.muted)
        tabs.show(dy)
        assertFalse(states.last().waitingForContent)
        assertEquals(PageLayout.VIDEO, states.last().layout)
        assertEquals(2, loads.size)
    }

    @Test fun pendingRequestRechecksTheDefaultRouteAndManualSelectionWins() {
        displayFirstPage()
        wifi.available = false // The callback has not arrived yet.
        advance()
        assertEquals(1, pane.childCount)
        wifi.change(false)
        wifi.change(true)
        tabs.show(dy)
        advance()
        assertEquals(2, loads.size)
        assertFalse(player.paused || player.muted)
    }

    @Test fun wifiLossReleasesTheUnclaimedPageAndDoesNotLoop() {
        displayFirstPage()
        advance()
        val old = player
        wifi.change(false)
        assertTrue(old.disposed)
        wifi.change(true)
        advance()
        assertEquals(1, pane.childCount)
        assertEquals(2, loads.size)
        tabs.show(dy)
        assertNotSame(old, player)
        assertEquals(3, loads.size)
    }

    @Test fun anAccountChangeCannotRevealAnotherProfilesVideo() {
        displayFirstPage()
        advance()
        val old = player
        old.commit()
        views.account = "second"
        tabs.show(dy)
        assertTrue(old.disposed)
        assertNotSame(old, player)
        assertEquals(3, loads.size)
    }

    @Test fun openingASpecificPostDiscardsTheSpeculativeHomepage() {
        displayFirstPage()
        advance()
        val old = player
        val post = requireNotNull(PostLink.parse("https://www.douyin.com/video/17"))
        tabs.show(dy, post)
        assertTrue(old.disposed)
        assertEquals(listOf(Network.INSTAGRAM.home, dy.home, post.url), loads)
        assertFalse(player.paused || player.muted)
    }

    @Test fun aRejectedSpeculativeNavigationCannotReplaceTheCurrentPage() {
        displayFirstPage()
        advance()
        val old = player
        old.webViewClient.onPageStarted(old, "https://www.douyin.com/search/food", null)
        main.idle()
        assertTrue(old.disposed)
        assertTrue(states.all { it.network == Network.INSTAGRAM && it.error == null })
        tabs.show(dy)
        assertNotSame(old, player)
        assertEquals(dy.home, loads.last())
    }

    @Test fun hidingAndResumingTheAppNeverLeavesAnUnusedPlayerBehind() {
        displayFirstPage()
        advance()
        val old = player
        tabs.pause(true)
        assertTrue(old.disposed)
        assertNull(wifi.listener)
        tabs.pause(false)
        advance()
        assertEquals(1, pane.childCount)
    }

    @Test fun noPreloadWithoutMute() {
        views.canMute = false
        displayFirstPage()
        advance()
        assertEquals(1, pane.childCount)
    }

    @Test fun noPreloadOnLowRamDevices() {
        views.lowRam = true
        displayFirstPage()
        advance()
        assertEquals(1, loads.size)
    }

    @Suppress("DEPRECATION")
    @Test fun aSheetDelaysPreloadAndPressureReclaimsIt() {
        displayFirstPage()
        tabs.cover(true)
        advance()
        assertEquals(1, loads.size)
        tabs.cover(false)
        advance()
        val old = player
        tabs.trimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertTrue(old.disposed)
        assertEquals(1, pane.childCount)
    }

    @Test fun unclaimedPageExpires() {
        displayFirstPage()
        advance()
        val old = player
        advance(121_000)
        assertTrue(old.disposed)
        assertEquals(1, pane.childCount)
        assertNull(wifi.listener)
    }

    @Test fun speculativeFailureDoesNotReplaceTheVisiblePage() {
        views.fail = true
        displayFirstPage()
        advance()
        assertEquals(1, pane.childCount)
        assertTrue(states.all { it.network == Network.INSTAGRAM && it.error == null })
        views.fail = false
        tabs.show(dy)
        assertEquals(dy.home, loads.last())
    }

    @Test fun requiresValidatedUnmeteredWifiWithoutCellularOrCaptivePortal() {
        val caps = ShadowNetworkCapabilities.newInstance()
        val network = shadowOf(caps)
        network.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        network.addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        assertFalse(caps.allowsVideoPreload())
        network.addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        assertFalse(caps.allowsVideoPreload())
        network.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        assertTrue(caps.allowsVideoPreload())
        network.addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
        assertFalse(caps.allowsVideoPreload())
        network.removeTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
        network.addCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
        assertFalse(caps.allowsVideoPreload())
    }
}
