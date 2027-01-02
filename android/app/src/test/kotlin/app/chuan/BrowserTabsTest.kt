package app.chuan

import android.net.Uri
import android.net.http.SslCertificate
import android.net.http.SslError
import android.view.View
import android.webkit.OfflineWebError
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient.FileChooserParams
import android.widget.FrameLayout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow

/** Use the app's actual navigation and WebView callbacks with a local, network-free Android shadow. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class BrowserTabsTest {
    private val activity = Robolectric.buildActivity(BrowserActivity::class.java).get()
    private val pane = FrameLayout(activity)
    private val muted = mutableMapOf<WebView, Boolean>()
    private val views = object : SiteWebViews {
        override fun create(network: Network, profile: String?) = WebView(activity)
        override fun reset(network: Network) {}
        override val canMute = true
        override fun mute(view: WebView, muted: Boolean) { this@BrowserTabsTest.muted[view] = muted }
    }
    private val states = mutableListOf<PageState>()
    private val tabs = BrowserTabs(activity, pane, views) { states += it }
    private val ig = Network.INSTAGRAM
    private val x = Network.X
    private val reelsLogin = "https://www.instagram.com/accounts/login/" +
        "?next=https%3A%2F%2Fwww.instagram.com%2Freels%2F%3F__coig_login%3D1"

    @After fun close() = tabs.destroy()

    @Test fun historyChangesChooseTheNewLayoutAndRestoredTabsKeepTheirOwnPage() {
        val red = Network.XIAOHONGSHU
        tabs.show(red)
        val first = pane.getChildAt(0) as WebView
        val client = first.webViewClient
        client.onPageCommitVisible(first, red.home)
        assertEquals(PageLayout.FEED, states.last().layout)
        val note = "https://www.rednote.com/explore/6710a0b1000000001b123abc"
        first.loadUrl(note)
        client.doUpdateVisitedHistory(first, note, false)
        assertEquals(PageLayout.DETAIL, states.last().layout)
        tabs.show(Network.DOUYIN)
        assertEquals(PageLayout.VIDEO, states.last().layout)
        client.onPageFinished(first, note)
        assertEquals(PageLayout.VIDEO, states.last().layout)
        tabs.show(red)
        assertEquals(PageLayout.DETAIL, states.last().layout)
        first.loadUrl(red.home)
        client.doUpdateVisitedHistory(first, red.home, false)
        assertEquals(PageLayout.FEED, states.last().layout)
    }

    @Test fun unapprovedSameDocumentSectionsNeverRemainInteractive() {
        tabs.show(x)
        val view = pane.getChildAt(0) as WebView
        val inbox = "https://x.com/messages"
        view.loadUrl(inbox)
        view.webViewClient.doUpdateVisitedHistory(view, inbox, false)
        assertEquals(View.INVISIBLE, view.visibility)
        assertTrue(states.last().error.orEmpty().contains("浏览帖子"))
        tabs.navigate(Navigation.RELOAD)
        assertEquals(x.home, shadowOf(view).lastLoadedUrl)
        assertEquals(View.VISIBLE, view.visibility)
    }

    @Test fun readerDeclinesFileInputsWithoutLaunchingAnActivity() {
        tabs.show(ig)
        val view = pane.getChildAt(0) as WebView
        val params = object : FileChooserParams() {
            override fun getMode() = MODE_OPEN
            override fun getAcceptTypes() = arrayOf("image/*")
            override fun isCaptureEnabled() = false
            override fun getTitle(): CharSequence? = null
            override fun getFilenameHint(): String? = null
            override fun createIntent(): android.content.Intent = error("No picker in the reader")
        }
        var calls = 0
        assertTrue(view.webChromeClient!!.onShowFileChooser(view, {
            calls++
            assertNull(it)
        }, params))
        assertEquals(1, calls)
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test fun readerBlocksAccountActionsAndOffSiteLinksButKeepsPostsAndSubresources() {
        tabs.show(x)
        val view = pane.getChildAt(0) as WebView
        val client = view.webViewClient
        for (url in listOf("https://x.com/compose/post", "https://x.com/messages", "https://example.org/")) {
            val other = request(true, url, gesture = true)
            assertTrue(client.shouldOverrideUrlLoading(view, other))
            assertEquals(403, client.shouldInterceptRequest(view, other)?.statusCode)
        }
        val image = request(false, "https://pbs.twimg.com/media/test.jpg")
        assertFalse(client.shouldOverrideUrlLoading(view, image))
        assertNull(client.shouldInterceptRequest(view, image))
        val detail = request(true, "https://x.com/name/status/123/photo/1", gesture = true)
        assertFalse(client.shouldOverrideUrlLoading(view, detail))
        assertNull(client.shouldInterceptRequest(view, detail))
        val signIn = request(true, "https://x.com/i/jf/onboarding/web", gesture = true)
        assertFalse(client.shouldOverrideUrlLoading(view, signIn))
        assertNull(client.shouldInterceptRequest(view, signIn))
        assertNull(states.last().error)
        assertEquals(x.home, shadowOf(view).lastLoadedUrl)
    }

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

    @Test fun thirdTabFollowsOfficialRegionalRedirectsWithoutSharingViewsOrChangingOtherSites() {
        val red = Network.XIAOHONGSHU
        tabs.show(ig)
        val first = pane.getChildAt(0) as WebView
        tabs.show(x)
        val second = pane.getChildAt(1) as WebView
        tabs.show(red)
        val third = pane.getChildAt(2) as WebView
        assertEquals(3, pane.childCount)
        assertFalse(first.settings.loadWithOverviewMode)
        assertFalse(second.settings.loadWithOverviewMode)
        assertTrue(third.settings.loadWithOverviewMode)
        assertEquals("https://www.xiaohongshu.com/explore", shadowOf(third).lastLoadedUrl)
        val regional = "https://www.rednote.com/explore"
        val redirect = request(true, regional, redirect = true)
        val client = third.webViewClient
        assertFalse(client.shouldOverrideUrlLoading(third, redirect))
        assertNull(client.shouldInterceptRequest(third, redirect))
        assertTrue(client.shouldOverrideUrlLoading(third, request(true, "https://rednote.com.evil.test/")))
        third.loadUrl(regional)
        client.onPageStarted(third, regional, null)
        client.onPageFinished(third, regional)
        assertEquals("www.rednote.com", states.last().host)
        assertNull(states.last().error)
        assertNull(states.last().post)
        assertEquals(true, muted[first])
        assertEquals(true, muted[second])
        assertEquals(false, muted[third])
        tabs.show(x)
        assertEquals(true, muted[third])
        tabs.show(red)
        assertSame(third, pane.getChildAt(2))
        assertEquals(regional, shadowOf(third).lastLoadedUrl)
        tabs.navigate(Navigation.HOME)
        assertEquals(red.home, shadowOf(third).lastLoadedUrl)
        tabs.reset(red)
        assertEquals(2, pane.childCount)
        assertSame(first, pane.getChildAt(0))
        assertSame(second, pane.getChildAt(1))
    }

    @Test fun douyinDoesNotResizeAtCommitUnlessTheSystemInsetsHaveChanged() {
        val dy = Network.DOUYIN
        tabs.setInsets(ReaderInsets(50, 24))
        tabs.show(dy)
        val player = pane.getChildAt(0) as WebView
        player.webViewClient.onPageCommitVisible(player, dy.home)
        val shadow = shadowOf(player)
        assertNull(shadow.lastEvaluatedJavascript)
        tabs.setInsets(ReaderInsets(32, 48))
        assertTrue(shadow.lastEvaluatedJavascript.contains("'32px'"))
        assertTrue(shadow.lastEvaluatedJavascript.contains("'48px'"))
        assertNull(shadow.lastEvaluatedJavascriptCallback)
        player.evaluateJavascript("void 0", null)
        player.webViewClient.onPageCommitVisible(player, dy.home)
        assertTrue(shadow.lastEvaluatedJavascript.contains("'48px'"))
        player.loadUrl("https://www.douyin.com/login")
        tabs.setInsets(ReaderInsets())
        assertTrue(shadow.lastEvaluatedJavascript.contains("'48px'"))
        tabs.show(x)
        val other = pane.getChildAt(1) as WebView
        other.webViewClient.onPageCommitVisible(other, x.home)
        assertNull(shadowOf(other).lastEvaluatedJavascript)
    }

    @Test fun reelsUsesUpdatedInsetsWhenLeavingAnInPageSignInScreen() {
        tabs.show(ig)
        val view = pane.getChildAt(0) as WebView
        view.loadUrl(INSTAGRAM_LANDING)
        view.webViewClient.onPageCommitVisible(view, INSTAGRAM_LANDING)
        tabs.setInsets(ReaderInsets(41, 19))
        assertNull(shadowOf(view).lastEvaluatedJavascript)
        view.loadUrl(ig.home)
        view.webViewClient.doUpdateVisitedHistory(view, ig.home, false)
        assertEquals(PageLayout.VIDEO, states.last().layout)
        val script = shadowOf(view).lastEvaluatedJavascript
        assertTrue(script.contains("'41px'") && script.contains("'19px'"))
    }

    @Test fun douyinSectionsUseOnlyTheActiveDouyinWebViewAndReturnToRecommendations() {
        val dy = Network.DOUYIN
        val routes = listOf(
            Triple(Navigation.DOUYIN_FOLLOWING, "https://www.douyin.com/follow", PageLayout.VIDEO),
            Triple(Navigation.DOUYIN_LIKED, "https://www.douyin.com/user/self?showTab=like", PageLayout.FEED),
            Triple(Navigation.DOUYIN_FAVORITES, "https://www.douyin.com/user/self?showTab=favorite_collection", PageLayout.FEED)
        )
        tabs.show(x)
        val other = pane.getChildAt(0) as WebView
        routes.forEach { (action, _, _) -> tabs.navigate(action) }
        assertEquals(x.home, shadowOf(other).lastLoadedUrl)
        tabs.show(dy)
        val player = pane.getChildAt(1) as WebView
        for ((action, url, layout) in routes + Triple(Navigation.HOME, dy.home, PageLayout.VIDEO)) {
            tabs.navigate(action)
            assertEquals(url, shadowOf(player).lastLoadedUrl)
            assertFalse(player.webViewClient.shouldOverrideUrlLoading(player, request(true, url)))
            assertNull(player.webViewClient.shouldInterceptRequest(player, request(true, url)))
            player.webViewClient.onPageStarted(player, url, null)
            player.webViewClient.onPageCommitVisible(player, url)
            assertEquals(layout, states.last().layout)
            assertNull(states.last().post)
            assertEquals(dy.home, dy.publicDestination(url))
            assertEquals(2, pane.childCount)
            assertSame(player, pane.getChildAt(1))
        }
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test fun douyinKeepsThePlayingPageAndMutesWhenSwitchingToAnotherTab() {
        val dy = Network.DOUYIN
        Network.entries.forEach { tabs.show(it) }
        assertEquals(4, pane.childCount)
        val player = pane.getChildAt(3) as WebView
        val client = player.webViewClient
        assertEquals(dy.home, shadowOf(player).lastLoadedUrl)
        assertFalse(player.settings.mediaPlaybackRequiresUserGesture)
        assertEquals(false, muted[player])
        val video = "https://www.douyin.com/video/7345678912345678901"
        assertFalse(client.shouldOverrideUrlLoading(player, request(true, video)))
        assertNull(client.shouldInterceptRequest(player, request(false, "https://example.org/media.mp4")))
        for (url in listOf("snssdk1128://feed", "https://www.douyin.com/search/test",
            "https://live.douyin.com/", "https://www.douyin.com/user/abc")) {
            assertTrue(client.shouldOverrideUrlLoading(player, request(true, url, gesture = true)))
        }
        player.loadUrl(video)
        client.onPageStarted(player, video, null)
        client.onPageFinished(player, video)
        tabs.show(Network.XIAOHONGSHU)
        assertEquals(true, muted[player])
        assertEquals(View.INVISIBLE, player.visibility)
        tabs.show(dy)
        assertSame(player, pane.getChildAt(3))
        assertEquals(video, shadowOf(player).lastLoadedUrl)
        assertEquals(false, muted[player])
        tabs.navigate(Navigation.HOME)
        assertEquals(dy.home, shadowOf(player).lastLoadedUrl)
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

    @Test fun signedOutReelsOpensTheOfficialLandingPageOnceInTheSameTab() {
        tabs.show(ig)
        val view = pane.getChildAt(0) as WebView
        val client = view.webViewClient
        val signIn = request(true, reelsLogin, redirect = true)
        assertTrue(client.shouldOverrideUrlLoading(view, signIn))
        assertEquals("https://www.instagram.com/", shadowOf(view).lastLoadedUrl)
        assertEquals(PageLayout.SAFE, states.last().layout)
        client.onPageFinished(view, ig.home)
        assertTrue(states.last().waitingForContent)
        client.onPageStarted(view, INSTAGRAM_LANDING, null)
        client.onPageCommitVisible(view, INSTAGRAM_LANDING)
        assertEquals(PageLayout.SAFE, states.last().layout)
        assertFalse(states.last().waitingForContent)
        assertNull(states.last().error)
        assertNull(states.last().post)
        assertSame(view, pane.getChildAt(0))

        // Even a redirect chain back through Reels must not loop.
        assertFalse(client.shouldOverrideUrlLoading(view, request(true, ig.home, redirect = true)))
        assertFalse(client.shouldOverrideUrlLoading(view, signIn))
        tabs.navigate(Navigation.HOME)
        assertEquals(ig.home, shadowOf(view).lastLoadedUrl)
    }

    @Test fun loginFormsGesturesSubframesAndPostLinksAreNotRewritten() {
        tabs.show(ig)
        val view = pane.getChildAt(0) as WebView
        val client = view.webViewClient
        for (navigation in listOf(
            request(false, reelsLogin, redirect = true),
            request(true, reelsLogin),
            request(true, reelsLogin, redirect = true, gesture = true),
            request(true, reelsLogin, redirect = true, verb = "POST"),
            request(true, "https://www.instagram.com/challenge/", redirect = true)
        )) {
            tabs.navigate(Navigation.HOME)
            assertFalse(client.shouldOverrideUrlLoading(view, navigation))
            assertEquals(ig.home, shadowOf(view).lastLoadedUrl)
        }
        val post = PostLink.parse("https://www.instagram.com/p/Photo/")!!
        tabs.show(ig, post)
        assertFalse(client.shouldOverrideUrlLoading(view, request(true, reelsLogin, redirect = true)))
        assertEquals(post.url, shadowOf(view).lastLoadedUrl)
    }

    @Test fun emptyLoginErrorBeforePageStartSurvivesChromiumsErrorDocumentAndAllowsRetry() {
        tabs.show(ig)
        val view = pane.getChildAt(0) as WebView
        val client = view.webViewClient
        val login = "https://www.instagram.com/accounts/login/"
        val navigation = request(true, login, redirect = true)
        assertFalse(client.shouldOverrideUrlLoading(view, navigation))
        // The initial URL is still visible when the redirect response arrives.
        client.onReceivedHttpError(view, navigation, WebResourceResponse(
            "text/html", "utf-8", 429, "Too Many Requests", mapOf("content-length" to "0"), null))
        assertTrue(states.last().error.orEmpty().contains("429"))
        view.loadUrl(login)
        client.onPageStarted(view, login, null)
        client.onPageFinished(view, login)
        client.onPageCommitVisible(view, login)
        assertTrue(states.last().error.orEmpty().contains("429"))
        assertEquals(View.INVISIBLE, view.visibility)
        assertFalse(states.last().waitingForContent)
        assertEquals(login, shadowOf(view).lastLoadedUrl)
        tabs.navigate(Navigation.RELOAD)
        assertEquals(INSTAGRAM_LANDING, shadowOf(view).lastLoadedUrl)
        assertNull(states.last().error)
        assertEquals(View.VISIBLE, view.visibility)
    }

    @Test fun onlyTheCurrentMainFrameCanFailAndRetryUsesTheIntendedPost() {
        val old = PostLink.parse("https://x.com/example/status/13")!!
        val next = "https://x.com/example/status/14"
        tabs.show(x, old)
        val view = pane.getChildAt(0) as WebView
        val client = view.webViewClient
        client.onPageFinished(view, old.url)
        assertFalse(client.shouldOverrideUrlLoading(view, request(true, next, gesture = true)))
        client.onPageStarted(view, next, null)
        assertEquals(old.url, view.url)
        val denied = WebResourceResponse("text/html", "utf-8", 403, "Denied",
            mapOf("Content-Length" to "0"), null)
        client.onReceivedHttpError(view, request(true, old.url), denied)
        client.onPageCommitVisible(view, old.url)
        assertNull(states.last().error)
        assertTrue(states.last().waitingForContent)
        client.onReceivedHttpError(view, request(true, next), denied)
        assertTrue(states.last().error.orEmpty().contains("403"))
        tabs.navigate(Navigation.RELOAD)
        assertEquals(next, shadowOf(view).lastLoadedUrl)
    }

    @Test fun anOfficialChallengeBodyDoesNotGetReplacedByALocalError() {
        tabs.show(x)
        val view = pane.getChildAt(0) as WebView
        val client = view.webViewClient
        client.onReceivedHttpError(view, request(true), WebResourceResponse(
            "text/html", "utf-8", 403, "Denied", mapOf("content-length" to "81"), null))
        client.onPageCommitVisible(view, x.home)
        assertEquals(View.VISIBLE, view.visibility)
        assertNull(states.last().error)
        assertFalse(states.last().waitingForContent)
    }

    @Test @Suppress("DEPRECATION")
    fun aRateLimitCannotBeOverwrittenAndCertificateFailuresNeverProceed() {
        tabs.show(x)
        val view = pane.getChildAt(0) as WebView
        val client = view.webViewClient
        client.onReceivedHttpError(view, request(true), WebResourceResponse(
            "text/html", "utf-8", 429, "Too Many Requests", emptyMap(), null))
        val limited = states.last().error
        assertTrue(limited.orEmpty().contains("429"))
        client.onReceivedError(view, request(true), OfflineWebError(WebViewClient.ERROR_CONNECT))
        client.onPageFinished(view, x.home)
        assertEquals(limited, states.last().error)
        assertEquals(0, shadowOf(view).reloadInvocations)

        tabs.navigate(Navigation.RELOAD)
        val handler = Shadow.newInstanceOf(SslErrorHandler::class.java)
        val probe = shadowOf(handler)
        val expired = SslError(SslError.SSL_EXPIRED, SslCertificate("expired", "test", "", ""), x.home)
        client.onReceivedSslError(view, handler, expired)
        assertTrue(probe.wasCancelCalled())
        assertFalse(probe.wasProceedCalled())
        client.onReceivedError(view, request(true), OfflineWebError(WebViewClient.ERROR_FAILED_SSL_HANDSHAKE))
        assertEquals("无法建立安全连接", states.last().error)
        assertEquals(View.INVISIBLE, view.visibility)
    }

    private fun request(
        main: Boolean, target: String = x.home, redirect: Boolean = false,
        gesture: Boolean = false, verb: String = "GET"
    ) = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(target)
        override fun isForMainFrame() = main
        override fun isRedirect() = redirect
        override fun hasGesture() = gesture
        override fun getMethod() = verb
        override fun getRequestHeaders() = mutableMapOf<String, String>()
    }
}
