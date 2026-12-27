package app.chuan

import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.*

private class FakeSession : WebSession {
    val visits = mutableListOf<Pair<Network, PostLink?>>()
    val resets = mutableListOf<Network>()
    val coverChanges = mutableListOf<Boolean>()
    val commands = mutableListOf<Navigation>()
    var history = 0

    override fun show(network: Network, post: PostLink?) { visits += network to post }
    override fun cover(covered: Boolean) { coverChanges += covered }
    override fun navigate(action: Navigation) { commands += action }
    override fun back(): Boolean {
        if (history < 1) return false
        history--
        return true
    }
    override fun reset(network: Network) { resets += network }
}

private class FakeLibrary : BookmarkStore {
    val rows = mutableMapOf<PostLink, SavedLink>()
    var failing = false
    override suspend fun load() = rows.values.toList()
    override suspend fun put(record: SavedLink) {
        check(!failing)
        rows[record.link] = record
    }
    override suspend fun remove(link: PostLink) { rows.remove(link) }
}

class BrowserTest {
    private val ig = Network.INSTAGRAM
    private val x = Network.X
    private val web = FakeSession()
    private val shelf = FakeLibrary()
    private val post = PostLink.parse("https://x.com/name/status/0746464564")!!

    @Test fun defaultOpensOnlyInstagramWithoutWaitingForRoom() = runTest {
        val browser = BrowserController(web, shelf, this, {})
        browser.start()
        browser.start()
        assertEquals(listOf(ig), web.visits.map { it.first })
        assertFalse(browser.ready)
        yield()
        assertTrue(browser.ready)
        browser.select(x)
        browser.select(x)
        assertEquals(listOf(ig, x), web.visits.map { it.first })
        assertEquals(listOf(Navigation.HOME), web.commands)
    }

    @Test fun defaultIsReelsAndExplicitPostsStillOpenDirectly() = runTest {
        val browser = BrowserController(web, shelf, this, {})
        browser.start()
        assertEquals("https://www.instagram.com/reels/", web.visits.single().first.home)
        assertNull(PostLink.parse(ig.home))
        browser.select(x)
        browser.select(ig)
        assertTrue(web.commands.isEmpty())
        browser.select(ig)
        assertEquals(Navigation.HOME, web.commands.single())
        val reel = PostLink.parse("https://www.instagram.com/reel/Video-1/")!!
        browser.open(reel)
        assertEquals(ig to reel, web.visits.last())
        assertEquals("https://x.com/home", x.home)
    }

    @Test fun reorderedTabsStartOnFirstAndIgnoreLateEvents() = runTest {
        val browser = BrowserController(web, shelf, this, {}, listOf(x, ig))
        browser.start()
        assertEquals(x, web.visits.single().first)
        browser.receive(PageState(x, post = post))
        assertEquals(post, browser.page.post)
        browser.select(ig)
        browser.receive(PageState(x, progress = 100, error = "old page"))
        assertEquals(PageState(ig), browser.page)
        assertEquals(listOf(x, ig), web.visits.map { it.first })
    }

    @Test fun overlayConsumesBackBeforeHistoryAndMutesOnlyOnce() = runTest {
        val browser = BrowserController(web, shelf, this, {})
        browser.start()
        web.history = 1
        browser.display(Panel.Menu)
        browser.display(Panel.Saved)
        browser.display(Panel.Editor(fromShelf = true))
        assertTrue(browser.back())
        assertEquals(Panel.Saved, browser.panel)
        assertTrue(browser.back())
        assertNull(browser.panel)
        assertEquals(1, web.history)
        assertTrue(browser.back())
        assertFalse(browser.back())
        assertEquals(listOf(true, false), web.coverChanges)
    }

    @Test fun onlyAnExplicitResetAffectsTheSelectedSite() = runTest {
        val browser = BrowserController(web, shelf, this, {})
        browser.start()
        browser.select(x)
        browser.display(Panel.Reset(x))
        browser.dismiss()
        browser.confirmReset()
        assertTrue(web.resets.isEmpty())
        browser.display(Panel.Reset(x))
        browser.confirmReset()
        assertEquals(listOf(x), web.resets)
        assertEquals(x, web.visits.last().first)
        assertNull(browser.panel)
    }

    @Test fun sharingIsLocalUntilExplicitOpenAndDuplicateSaveIsAnUpdate() = runTest {
        val browser = BrowserController(web, shelf, this, {})
        browser.start()
        yield()
        browser.share("来自 X https://mobile.twitter.com/NAME/status/0746464564/video/2?s=token")
        assertEquals(Panel.Editor(post), browser.panel)
        assertEquals(1, web.visits.size)
        assertTrue(shelf.rows.isEmpty())
        browser.save(SavedLink(post, title = "first"))
        yield()
        browser.save(SavedLink(post, title = "updated", tags = "travel", note = "private"))
        yield()
        assertEquals("updated", browser.saved.single().title)
        assertEquals(1, web.visits.size)
        assertEquals(1, shelf.rows.size)
        browser.open(post)
        assertEquals(x to post, web.visits.last())
        browser.remove(post)
        yield()
        assertTrue(shelf.rows.isEmpty())
        assertTrue(browser.saved.isEmpty())
    }

    @Test fun saveFailureDoesNotDropTheEditorOrPretendItSaved() = runTest {
        val messages = mutableListOf<String>()
        val browser = BrowserController(web, shelf, this, messages::add)
        browser.start()
        yield()
        browser.display(Panel.Editor(post))
        shelf.failing = true
        browser.save(SavedLink(post, title = "keep"))
        yield()
        assertFalse(browser.busy)
        assertTrue(browser.saved.isEmpty())
        assertEquals(Panel.Editor(post), browser.panel)
        assertTrue(messages.single().contains("无法"))
    }

    @Test fun importCanonicalizesOnlyPermalinks() {
        assertEquals("https://www.instagram.com/reel/AB-c_1/",
            PostLink.parse("https://instagram.com/reel/AB-c_1?igsh=private#view")?.url)
        assertEquals("https://x.com/i/web/status/12", PostLink.parse("https://x.com/i/web/status/12")?.url)
        assertEquals("https://x.com/test/status/12345",
            PostLink.fromShare("帖子 https://www.x.com/Test/status/12345/photo/1?s=20。")?.url)
        assertEquals("https://www.instagram.com/p/Abc/", PostLink.fromShare("https://m.instagram.com/p/Abc/")?.url)
        listOf("http://x.com/a/status/1", "https://www.instagram.com/direct/inbox/",
            "https://x.com/home", "https://www.instagram.com/p/invalid%20id/",
            "https://evil.test@x.com/u/status/1", "https://x.com.evil.test/name/status/1",
            "https://x.com:8080/name/status/1", "https://x.com/NAME/status/123/quotes",
            "https://x.com/user/../u/status/1", "https://x.com/xx/status/2\\later").forEach {
            assertNull(PostLink.fromShare(it), it)
        }
        assertFailsWith<IllegalArgumentException> { SavedLink(post, title = "a".repeat(81)) }
    }

    @Test fun dragsLandOnNearestTabAtBothEdges() {
        fun tab(x: Float, rtl: Boolean = false) = nearestTab(dragPosition(x, 180f, 2, rtl), 2)
        assertEquals(0, tab(-150f))
        assertEquals(0, tab(89f))
        assertEquals(1, tab(91f))
        assertEquals(1, tab(480f))
        assertEquals(0, tab(179f, true))
        assertEquals(1, tab(5f, true))
    }
}
