package app.chuan

import android.content.Context
import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiveReaderTest {
    private val application = RuntimeEnvironment.getApplication()

    @Test fun theWebsiteOwnsXHomePostsListsAndSearchWithoutASecondHeader() {
        val x = Network.X
        val doc = DocumentLoad(x, xWebsite = true)
        doc.start(x.home)
        assertTrue(doc.visible(x.home, x.home, finished = true))
        for (url in listOf(x.home, "https://x.com/i/lists/147", "https://x.com/explore",
            "https://x.com/search?q=sky", "https://x.com/sky", "https://x.com/sky/status/12",
            "https://x.com/sky/status/12/photo/1", "https://x.com/i/flow/login")) {
            assertTrue(url, doc.history(url))
            val page = doc.state(url, true, false)
            assertEquals("web", page.liveSurface(login = false))
            assertEquals(url, url.endsWith("/i/flow/login"), page.loginVisible)
            assertEquals("login", page.liveSurface(login = true))
        }
        assertTrue(doc.history("https://x.com/i/flow/verify_account"))
        assertTrue(doc.state("https://x.com/i/flow/verify_account", true, false).loginVisible)
        assertTrue(doc.history(x.home))
        assertFalse(doc.state(x.home, true, false).loginVisible)
        doc.fail("network")
        assertEquals("error", doc.state(x.home, false, false).liveSurface(false))
        assertEquals("detail", PageState(Network.INSTAGRAM, layout = PageLayout.DETAIL).liveSurface(false))
        assertEquals("login", PageState(Network.INSTAGRAM, layout = PageLayout.SAFE).liveSurface(false))
    }

    @Test fun nativeXNavigationIsOptInAndDoesNotRelaxOriginsOrOtherPlatforms() {
        val x = Network.X
        assertNull(x.readerSite("https://x.com/explore"))
        assertNotNull(x.readerSite("https://mobile.x.com/explore", true))
        assertNull(Network.INSTAGRAM.readerSite("https://www.instagram.com/direct/", true))
        val doc = DocumentLoad(x, xWebsite = true)
        doc.start(x.home)
        assertTrue(doc.visible(x.home, x.home, true))
        for (bad in listOf("http://x.com/home", "https://x.com.malicious.test/home",
            "https://x.com:444/search", "https://user@x.com/home", "https://t.co/example",
            "https://appassets.androidplatform.net/assets/Chuan-Brand.html", "javascript:alert(1)")) {
            assertNull(bad, x.readerSite(bad, true))
            assertFalse(doc.history(bad))
        }
        val post = "https://x.com/sky/status/12"
        doc.start(post)
        assertFalse(doc.history(x.home))
        assertFalse(doc.visible(x.home, x.home, true))
        assertTrue(doc.visible(post, post, true))
        assertEquals(post, doc.state(post, true, false).post?.url)
    }

    @Test fun theLiveShellIsLocalAndHasNoTimelineOrPostRewriter() {
        assertEquals("app.chuan.browser.debug", application.packageName)
        val launch = application.packageManager.getLaunchIntentForPackage(application.packageName)
        assertEquals(LiveActivity::class.java.name, launch?.component?.className)
        val page = application.assets.open("Chuan-Brand.html").bufferedReader().use { it.readText() }
        assertTrue(page.contains("chuanLive"))
        assertTrue(page.contains("img-src data: blob:;"))
        assertTrue(page.contains("default-src 'none'"))
        assertFalse(page.contains("connect-src https:"))
        assertFalse(page.contains("live-reading"))
        assertFalse(page.contains("pbs.twimg.com"))
        val names = application.assets.list("").orEmpty()
        assertFalse("x-timeline.js" in names || "x-post-back.js" in names)
        assertTrue("x-home-tab.js" in names)
        assertTrue("x-home-motion.js" in names)
    }

    @Test fun theLiveBuildPacksOnlyLocalPresentationRulesForEachSupportedPlatform() {
        val files = application.assets.list("ios").orEmpty()
        assertEquals(Network.entries.map { it.id + ".css" }.toSet() + "x-home.css", files.toSet())
        for (name in files) {
            val rules = application.assets.open("ios/$name").bufferedReader().use { it.readText() }
            assertTrue(name, rules.contains("@scope"))
            assertFalse(name, rules.contains("@import") || rules.contains("url("))
        }
    }

    @Test fun recentPostsAreCanonicalDeduplicatedBoundedAndClearedOnAccountChange() {
        val visited = XHistory()
        fun post(id: Int) = PageState(Network.X, post = PostLink.parse("https://x.com/joe/status/$id?s=secret"))
        visited.visit(post(1).copy(waitingForContent = true))
        visited.visit(post(2).copy(error = "offline"))
        visited.visit(post(3).copy(network = Network.INSTAGRAM))
        assertEquals(0, visited.items().length())
        (1..82).forEach { visited.visit(post(it)) }
        visited.visit(post(50))
        assertEquals(80, visited.items().length())
        assertNull(visited.find("2"))
        assertEquals("50", visited.items().getJSONObject(0).getString("id"))
        assertEquals("@joe", visited.items().getJSONObject(0).getString("author"))
        assertEquals("https://x.com/joe/status/50", visited.find("50")?.url)
        assertFalse(visited.items().toString().contains("secret"))
        visited.clear()
        assertNull(visited.find("50"))
    }

    @Test fun addingCancellingAndResumingASignInRetainsTheFirstProfileAndMutesItsSource() {
        val host = Robolectric.buildActivity(BrowserActivity::class.java).get()
        val pane = FrameLayout(host)
        val prefs = application.getSharedPreferences("live-session-test", Context.MODE_PRIVATE)
        val profiles = BrowserProfiles(prefs)
        val mutedViews = mutableMapOf<WebView, Boolean>()
        val views = object : SiteWebViews {
            override val accounts = profiles
            override val canMute = true
            override fun create(network: Network, profile: String?) = WebView(host)
            override fun reset(network: Network) = error("Reset must not run during sign-in")
            override fun mute(view: WebView, muted: Boolean) { mutedViews[view] = muted }
        }
        val tabs = BrowserTabs(host, pane, views, liveBrowser = true) {}
        val x = Network.X
        fun active() = (0 until pane.childCount).map { pane.getChildAt(it) as WebView }
            .single { it.visibility == View.VISIBLE }
        fun commit(view: WebView) {
            val url = requireNotNull(view.url)
            view.webViewClient.onPageStarted(view, url, null)
            view.webViewClient.onPageFinished(view, url)
        }
        try {
            tabs.show(x)
            val first = active()
            assertNull(tabs.selectedReader(x))
            commit(first)
            assertSame(first, tabs.selectedReader(x))
            assertNull(tabs.selectedReader(Network.INSTAGRAM))
            assertFalse(mutedViews.getValue(first))
            assertFalse(tabs.openXSection("@user/../other"))
            assertFalse(tabs.openXSection(""))
            assertTrue(tabs.openXSection("@test_user"))
            assertEquals("https://x.com/test_user", first.url)
            commit(first)
            assertTrue(tabs.openXSection())
            assertEquals("https://x.com/explore", first.url)
            commit(first)
            tabs.navigate(Navigation.HOME)
            commit(first)
            val original = tabs.saveCurrent(x, "First").active
            tabs.cover(true)
            tabs.addAccount(x)
            val other = active()
            val pending = profiles.active(x)
            assertNotEquals(original, pending)
            assertTrue(profiles.retained(x).containsAll(listOf(original, pending)))
            assertEquals("https://x.com/i/flow/login", other.url)
            commit(other)
            assertNull(tabs.selectedReader(x))
            assertTrue(mutedViews.getValue(first))
            tabs.cover(false)
            tabs.cover(true)
            tabs.switchAccount(x, original)
            tabs.cover(false)
            assertSame(first, active())
            assertFalse(mutedViews.getValue(first))
            assertEquals(original, profiles.active(x))
            assertEquals(listOf(original), profiles.list(x).saved.map { it.id })
            tabs.cover(true)
            tabs.addAccount(x)
            assertEquals(pending, profiles.active(x))
            tabs.saveCurrent(x, "Second")
            tabs.switchAccount(x, original)
            assertEquals(setOf(original, pending), profiles.snapshot(x).saved.map { it.id }.toSet())
        } finally {
            tabs.destroy()
        }
    }
}
