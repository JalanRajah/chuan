package app.chuan

import android.content.Context
import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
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

    @Test fun openingXDoesNotExposeTheOldHomeDocumentBeforeCommit() {
        val x = Network.X
        val doc = DocumentLoad(x)
        val post = "https://x.com/test/status/123"
        fun surface(opening: Boolean = false) = doc.state(requireNotNull(doc.address), true, false)
            .liveSurface(login = false, official = false, openingPost = opening)
        doc.start(x.home)
        assertTrue(doc.visible(x.home, x.home, finished = true))
        assertEquals("feed", surface())
        doc.start(post)
        assertEquals("opening", surface(opening = true))
        assertTrue(doc.pageStarted(post))
        doc.updateProgress(100)
        assertFalse(doc.visible(x.home, x.home, finished = true))
        assertEquals("opening", surface(opening = true))
        assertTrue(doc.visible(post, post, finished = false))
        assertEquals("post", surface(opening = true))
        assertTrue(doc.history("$post/photo/1"))
        assertEquals("post", surface())
        doc.start(x.home, fromApp = false)
        assertEquals("feed", surface())
    }

    @Test fun cancellingOrRedirectingAnOpeningPostNeverRevealsAStaleDetail() {
        val x = Network.X
        val post = "https://x.com/test/status/456"
        val doc = DocumentLoad(x)
        doc.start(post)
        doc.start(x.home)
        assertFalse(doc.visible(post, post, finished = false))
        val home = doc.state(x.home, false, false)
        assertEquals("feed", home.liveSurface(false, false, false))
        val challenge = "https://x.com/i/flow/login"
        doc.start(post)
        doc.redirect(challenge, get = true)
        assertEquals("opening", doc.state(challenge, false, false).liveSurface(false, false, true))
        assertTrue(doc.visible(challenge, challenge, finished = false))
        assertEquals("login", doc.state(challenge, false, false).liveSurface(false, false, true))
        doc.fail("unavailable")
        assertEquals("error", doc.state(challenge, false, false).liveSurface(false, false, true))
        val detail = PageState(Network.INSTAGRAM, layout = PageLayout.DETAIL)
        assertEquals("detail", detail.liveSurface(false, false, false))
    }

    @Test fun defaultDebugOpensTheBundledReaderWithTheOriginalAppId() {
        assertEquals("app.chuan.browser.debug", application.packageName)
        val launch = application.packageManager.getLaunchIntentForPackage(application.packageName)
        assertEquals(LiveActivity::class.java.name, launch?.component?.className)
        val page = application.assets.open("Chuan-Brand.html").bufferedReader().use { it.readText() }
        assertTrue(page.contains("chuanLive"))
        assertTrue(page.contains("live-reading"))
        assertTrue(page.contains("img-src data: blob: https://pbs.twimg.com;"))
        assertTrue(page.contains("default-src 'none'"))
        assertFalse(page.contains("connect-src https:"))
    }

    @Test fun onlyKnownPublicImagePathsAreAllowed() {
        assertTrue(allowLiveImage("https://pbs.twimg.com/media/Abc?format=jpg&name=small"))
        assertTrue(allowLiveImage("https://pbs.twimg.com/profile_images/123/abcd_normal.jpg"))
        for (url in listOf(
            "http://pbs.twimg.com/media/x", "https://pbs.twimg.com.other.example/media/x",
            "https://pbs.twimg.com:444/media/x", "https://user@pbs.twimg.com/media/x",
            "https://pbs.twimg.com/media/x?auth=1", "https://pbs.twimg.com/media/x#frag",
            "https://x.com/i/flow/login", "$SHELL_ORIGIN/assets/Chuan-Brand.html", "file:///media/x",
            "javascript:alert(1)", "data:text/html,hello"
        )) assertFalse(url, allowLiveImage(url))
    }

    @Test fun onlyBoundedDisplayFieldsCanReachTheReader() {
        val item = JSONObject().put("id", "1").put("handle", "@author").put("body", "a".repeat(7000))
            .put("avatar", "https://other.example/track").put("link", "https://other.example/arbitrary")
            .put("photos", JSONArray().put("file:///private").put("https://pbs.twimg.com/media/photo"))
            .put("counts", JSONArray().put("7").put(false)).put("liked", "yes")
        val post = requireNotNull(livePost(item))
        assertEquals("author", post.getString("name"))
        assertEquals(6000, post.getString("body").length)
        assertEquals("", post.getString("avatar"))
        assertFalse(post.has("link"))
        assertEquals(1, post.getJSONArray("photos").length())
        assertEquals(4, post.getJSONArray("counts").length())
        assertFalse(post.getBoolean("liked"))
        assertNull(livePost(item.put("handle", "@other/path")))
        assertNull(livePost(item.put("handle", "@author").put("id", "12?key=9")))
        assertNull(livePost(item.put("id", "2").put("body", "").apply { remove("photos") }))
        assertNotNull(livePost(item.put("video", true)))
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
        val tabs = BrowserTabs(host, pane, views) {}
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
            tabs.showInReader(true)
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
            assertTrue(mutedViews.getValue(first))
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
