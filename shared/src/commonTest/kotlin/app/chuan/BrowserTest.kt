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

    @Test fun shortcutsNeverSelectSitesOrReplaceTheStartPageCatalogue() = runTest {
        val writes = mutableListOf<List<String>>()
        val settings = AppSettings(startPage = x, persistDockOrder = { writes += it })
        val browser = BrowserController(web, null, this, { fail(it) }, settings = settings)
        browser.start()
        val initial = browser.dockOrder
        val reordered = placeShortcut(initial, "x", 3)
        assertEquals(listOf("ig", "xhs", "dy", "x"), reordered)
        assertEquals(listOf("ig", "x", "xhs", "dy"), initial)
        settings.updateDockOrder(reordered)
        settings.updateDockOrder(reordered + "x")
        assertEquals(listOf(reordered), writes)
        settings.updateDockOrder(listOf("sample-Bluesky", "dy", "unknown", "ig"))
        assertEquals(listOf(Network.DOUYIN, ig), browser.dockPlatforms)
        settings.updateDockOrder(emptyList())
        assertTrue(browser.dockPlatforms.isEmpty())
        assertEquals(Network.entries.toList(), browser.platforms)
        assertEquals(x, browser.startPage)
        assertEquals(x, browser.page.network)
        assertEquals(listOf(x), web.visits.map { it.first })
        assertTrue(web.commands.isEmpty())
        assertEquals(initial, savedShortcuts(listOf("retired"), initial))
    }

    @Test fun earlySelectionWinsOverDeferredStartupWithoutLoadingAnExtraSite() = runTest {
        val browser = BrowserController(web, null, this, { fail(it) })
        browser.select(x)
        browser.start()
        assertEquals(listOf(x), web.visits.map { it.first })
        assertEquals(x, browser.page.network)
        assertTrue(web.commands.isEmpty())
        browser.select(x)
        assertEquals(listOf(Navigation.HOME), web.commands)
    }

    @Test fun startPageChoiceDoesNotNavigateOrChangeTheOrderAndFirstFrameMatchesTheFirstVisit() = runTest {
        val writes = mutableListOf<Network>()
        val settings = AppSettings(persistStartPage = { writes += it })
        val browser = BrowserController(web, null, this, { fail(it) }, settings = settings)
        browser.start()
        assertEquals(ig, browser.startPage)
        browser.openSettings()
        val sheet = assertIs<Panel.Settings>(browser.panel)
        browser.openStartPagePicker()
        assertEquals(SettingsSection.START_PAGE, sheet.section)
        assertTrue(browser.back())
        assertEquals(SettingsSection.ROOT, sheet.section)
        browser.selectStartPage(x)
        assertTrue(writes.isEmpty())
        for (site in Network.entries.reversed()) {
            browser.openStartPagePicker()
            browser.selectStartPage(site)
            assertSame(sheet, browser.panel)
            assertEquals(SettingsSection.ROOT, sheet.section)
            assertEquals(site, browser.startPage)
            assertEquals(ig, browser.page.network)
            assertEquals(Network.entries.toList(), browser.platforms)
            browser.openStartPagePicker()
            browser.selectStartPage(site)
            val next = FakeSession()
            val relaunched = BrowserController(next, null, this, { fail(it) }, settings = settings)
            assertEquals(site, relaunched.page.network)
            assertTrue(next.visits.isEmpty())
            relaunched.start()
            relaunched.start()
            assertEquals(listOf<Pair<Network, PostLink?>>(site to null), next.visits)
        }
        assertEquals(Network.entries.reversed(), writes)
        assertEquals(listOf(ig), web.visits.map { it.first })
        assertEquals(listOf(true), web.coverChanges)
        assertTrue(web.commands.isEmpty())
    }

    @Test fun unavailableAndReorderedStartPagesFollowTheEnabledListWithoutErasingThePreference() = runTest {
        val settings = AppSettings(startPage = ig, persistStartPage = { fail("Unexpected write") })
        val browser = BrowserController(web, null, this, { fail(it) }, listOf(x, Network.DOUYIN), settings)
        assertEquals(x, browser.page.network)
        browser.start()
        assertEquals(listOf(x), web.visits.map { it.first })
        browser.openSettings()
        browser.openStartPagePicker()
        browser.selectStartPage(ig)
        assertEquals(SettingsSection.START_PAGE, assertIs<Panel.Settings>(browser.panel).section)
        assertEquals(ig, settings.startPage)
        val restored = BrowserController(web, null, this, { fail(it) }, listOf(x, ig), settings)
        assertEquals(ig, restored.page.network)
        restored.select(x)
        restored.start()
        assertEquals(listOf(x, x), web.visits.map { it.first })
    }

    @Test fun closingAndReopeningThePickerIgnoresAnEarlierAvatarUpdate() = runTest {
        val reads = mutableListOf<(AccountList) -> Unit>()
        val session = object : WebSession by web, AccountSessions {
            override fun readAccounts(network: Network, update: (AccountList) -> Unit) { reads += update }
            override fun saveCurrent(network: Network, nickname: String): AccountList = fail("Unexpected save")
            override fun switchAccount(network: Network, id: String?) = fail("Unexpected switch")
        }
        val browser = BrowserController(session, null, this, { fail(it) })
        browser.start()
        browser.openAccounts()
        browser.dismiss()
        browser.select(x)
        browser.openAccounts()
        val current = AccountList("current", listOf(LocalAccount("current", "X")))
        reads.last()(current)
        reads.first()(AccountList("old", listOf(LocalAccount("old", "Instagram"))))
        assertEquals(current, (browser.panel as Panel.Accounts).choices)
    }

    @Test fun bothSwitchersRejectStaleRowsAndKeepSelectionOnFailure() = runTest {
        val updates = mutableListOf<(Network, AccountList) -> Unit>()
        val switches = mutableListOf<Pair<Network, String?>>()
        val messages = mutableListOf<String>()
        val choices = AccountList("a", listOf(LocalAccount("a", "First"), LocalAccount("b", "Second")))
        var reject = true
        val session = object : WebSession by web, AccountSessions {
            override fun observePlatformAccounts(networks: List<Network>, update: (Network, AccountList) -> Unit): () -> Unit {
                updates += update
                networks.forEach { update(it, choices) }
                return {}
            }
            override fun readAccounts(network: Network, update: (AccountList) -> Unit) = fail("Unexpected badge read")
            override fun saveCurrent(network: Network, nickname: String): AccountList = fail("Unexpected save")
            override fun switchAccount(network: Network, id: String?) {
                check(!reject)
                switches += network to id
            }
        }
        val browser = BrowserController(session, null, this, { messages += it })
        browser.start()
        browser.receive(PageState(ig, loginVisible = true))
        browser.tapPlatform(ig)
        val menu = assertIs<Panel.Actions>(browser.panel)
        browser.openActionAccounts()
        browser.observePlatformAccounts()
        browser.dismiss()
        browser.openActionAccounts()
        browser.observePlatformAccounts()
        updates.first()(ig, AccountList("old", emptyList()))
        updates.last()(x, AccountList("foreign", emptyList()))
        browser.selectSavedAccount(x, "b")
        browser.selectSavedAccount(ig, "unknown")
        assertSame(choices, menu.picker?.choices)
        assertTrue(messages.isEmpty())
        browser.selectSavedAccount(ig, "b")
        assertEquals(1, messages.size)
        assertSame(choices, menu.picker?.choices)
        assertSame(menu, browser.panel)
        assertTrue(switches.isEmpty())
        browser.selectSavedAccount(ig, "a")
        assertNull(browser.panel)
        assertTrue(switches.isEmpty())
        browser.receive(PageState(ig))
        browser.openSettings()
        browser.openPlatformManagement()
        browser.observePlatformAccounts()
        val settings = assertIs<Panel.Settings>(browser.panel)
        settings.expandedPlatform = x
        browser.selectSavedAccount(ig, "b")
        browser.selectSavedAccount(x, "b")
        assertEquals(2, messages.size)
        assertEquals(x, settings.expandedPlatform)
        assertEquals("a", settings.directory[x]?.active)
        reject = false
        browser.selectSavedAccount(x, "b")
        updates.last()(x, choices)
        assertNull(settings.expandedPlatform)
        assertEquals("b", settings.directory[x]?.active)
        assertEquals("a", settings.directory[ig]?.active)
        assertEquals(listOf<Pair<Network, String?>>(x to "b"), switches)
        assertEquals(listOf(ig), web.visits.map { it.first })
        assertTrue(web.commands.isEmpty())
    }

    @Test fun onlyAnAcceptedSwitchToAnotherSavedAccountStartsTheWave() = runTest {
        val changes = mutableListOf<String?>()
        val messages = mutableListOf<String>()
        val session = object : WebSession by web, AccountSessions {
            override fun readAccounts(network: Network, update: (AccountList) -> Unit) {
                update(AccountList("a", listOf(LocalAccount("a", "A"), LocalAccount("b", "B"))))
            }
            override fun saveCurrent(network: Network, nickname: String): AccountList = fail("Unexpected save")
            override fun switchAccount(network: Network, id: String?) {
                if (id == "b" && changes.isEmpty()) error("Profile unavailable")
                changes += id
            }
        }
        val browser = BrowserController(session, null, this, { messages += it })
        browser.start()
        assertFalse(browser.chooseAccount("b"))
        browser.openAccounts()
        assertFalse(browser.chooseAccount("missing"))
        assertFalse(browser.chooseAccount("b"))
        assertEquals(1, messages.size)
        assertIs<Panel.Accounts>(browser.panel)
        assertFalse(browser.chooseAccount("a"))
        assertNull(browser.panel)
        browser.openAccounts()
        assertFalse(browser.chooseAccount(null))
        browser.openAccounts()
        assertTrue(browser.chooseAccount("b"))
        assertNull(browser.panel)
        assertFalse(browser.chooseAccount("b"))
        assertEquals(listOf(null, "b"), changes)
    }

    @Test fun settingsCoverOnceAndConsumesBackBeforePageHistory() = runTest {
        val browser = BrowserController(web, null, this, { fail(it) })
        browser.start()
        web.history = 1
        browser.openSettings()
        browser.openSettings()
        assertIs<Panel.Settings>(browser.panel)
        browser.select(x)
        assertEquals(ig, browser.page.network)
        assertTrue(browser.back())
        assertNull(browser.panel)
        assertEquals(listOf(true, false), web.coverChanges)
        assertEquals(1, web.history)
        assertTrue(browser.back())
        assertEquals(0, web.history)
        assertTrue(web.commands.isEmpty())
    }

    @Test fun allSitesReachSettingsDirectlyAndKeepTheSameReaderUntilClose() = runTest {
        val browser = BrowserController(web, null, this, { fail(it) })
        browser.start()
        web.history = 2
        browser.openPlatformManagement()
        assertNull(browser.panel)
        for ((index, site) in Network.entries.withIndex()) {
            if (index > 0) browser.select(site)
            val reading = browser.page
            browser.openSettings()
            val sheet = assertIs<Panel.Settings>(browser.panel)
            assertEquals(SettingsSection.ROOT, sheet.section)
            browser.openPlatformManagement()
            browser.openSettings()
            assertEquals(SettingsSection.PLATFORMS, sheet.section)
            assertTrue(browser.back())
            assertSame(sheet, browser.panel)
            assertEquals(SettingsSection.ROOT, sheet.section)
            assertTrue(web.coverChanges.last())
            browser.select(if (site == ig) x else ig)
            assertTrue(browser.back())
            assertNull(browser.panel)
            assertSame(reading, browser.page)
        }
        assertEquals(Network.entries.flatMap { listOf(true, false) }, web.coverChanges)
        assertEquals(Network.entries.toList(), web.visits.map { it.first })
        assertEquals(2, web.history)
        assertTrue(web.commands.isEmpty())
    }

    @Test fun closingAWholeSheetRestoresPlaybackOnceAndReopensAtRoot() = runTest {
        val browser = BrowserController(web, null, this, { fail(it) })
        browser.start()
        browser.dismissSettings()
        browser.openSettings()
        browser.openPlatformManagement()
        val first = assertIs<Panel.Settings>(browser.panel)
        first.platformSearchActive = true
        browser.dismissSettings()
        browser.dismissSettings()
        assertNull(browser.panel)
        browser.openSettings()
        val next = assertIs<Panel.Settings>(browser.panel)
        assertNotSame(first, next)
        assertEquals(SettingsSection.ROOT, next.section)
        assertFalse(next.platformSearchActive)
        browser.dismissSettings()
        assertEquals(listOf(true, false, true, false), web.coverChanges)
        assertEquals(listOf(ig), web.visits.map { it.first })
    }

    @Test fun loginAndOtherPanelsPreventSettingsFromStealingFocus() = runTest {
        val browser = BrowserController(web, shelf, this, { fail(it) })
        browser.start()
        browser.receive(PageState(ig, loginVisible = true))
        browser.openSettings()
        assertNull(browser.panel)
        assertTrue(web.coverChanges.isEmpty())
        browser.receive(PageState(ig))
        browser.display(Panel.About)
        browser.openSettings()
        browser.dismissSettings()
        assertSame(Panel.About, browser.panel)
        assertEquals(listOf(true), web.coverChanges)
    }

    @Test fun reorderingDockIconsDoesNotRewriteTheStartPage() {
        val writes = mutableListOf<List<String>>()
        val settings = AppSettings(startPage = ig, persistStartPage = { fail("Unexpected write") },
            persistDockOrder = { writes += it })
        val order = listOf(x.id, ig.id)
        settings.updateDockOrder(order)
        settings.updateDockOrder(order)
        assertEquals(listOf(order), writes)
        assertEquals(ig, settings.startPage)
    }

    @Test fun openingSettingsOnXDoesNotReadOrSwitchAccounts() = runTest {
        val calls = mutableListOf<Network>()
        val session = object : WebSession by web, AccountSessions {
            override fun readAccounts(network: Network, update: (AccountList) -> Unit) {
                calls += network
                update(AccountList("x1", listOf(LocalAccount("x1", "First"), LocalAccount("x2", "Next"))))
            }
            override fun saveCurrent(network: Network, nickname: String): AccountList = fail("Unexpected save")
            override fun switchAccount(network: Network, id: String?) {
                assertEquals(Network.X, network)
                assertEquals("x2", id)
            }
        }
        val browser = BrowserController(session, null, this, { fail(it) })
        browser.start()
        browser.select(x)
        browser.openSettings()
        browser.openAccounts()
        assertIs<Panel.Settings>(browser.panel)
        assertTrue(calls.isEmpty())
        browser.openPlatformManagement()
        browser.openAccounts()
        assertTrue(calls.isEmpty())
        browser.dismissSettings()
        assertEquals(listOf(true, false), web.coverChanges)
        web.coverChanges.clear()
        browser.openAccounts()
        browser.openAccounts()
        assertEquals(listOf(x), calls)
        assertEquals(listOf(true), web.coverChanges)
        assertTrue(browser.chooseAccount("x2"))
        assertNull(browser.panel)
        assertEquals(listOf(true, false), web.coverChanges)
        assertTrue(web.commands.isEmpty())
    }

    @Test fun readerKeepsViewingAndHistoryWithoutOpeningToolsOrModifyingData() = runTest {
        val browser = BrowserController(web, null, this, { fail(it) })
        browser.start()
        assertTrue(browser.readingOnly)
        browser.share(post.url)
        browser.display(Panel.Menu)
        browser.display(Panel.Saved)
        browser.display(Panel.Reset(ig))
        browser.confirmReset()
        browser.save(SavedLink(post))
        browser.remove(post)
        browser.navigate(Navigation.OPEN_EXTERNAL)
        assertNull(browser.panel)
        assertFalse(browser.ready)
        assertTrue(web.coverChanges.isEmpty())
        assertTrue(web.commands.isEmpty())
        assertTrue(web.resets.isEmpty())
        browser.select(x)
        browser.select(x)
        browser.select(Network.XIAOHONGSHU)
        browser.select(Network.DOUYIN)
        browser.navigate(Navigation.RELOAD)
        assertEquals(Network.entries, web.visits.map { it.first })
        assertEquals(listOf(Navigation.HOME, Navigation.RELOAD), web.commands)
        web.history = 1
        assertTrue(browser.back())
    }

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

    @Test fun rednoteAndXiaohongshuNotesStayOnTheirOriginalDomainAndDropShareParameters() {
        val id = "6710a0b1000000001b123abc"
        for (host in listOf("rednote.com", "xiaohongshu.com")) {
            val canonical = "https://www.$host/explore/$id"
            val note = PostLink.fromShare("分享笔记 https://$host/discovery/item/$id?xsec_token=private#comment")
            assertEquals(Network.XIAOHONGSHU, note?.network)
            assertEquals(canonical, note?.url)
            assertEquals(note, PostLink.parse("https://www.$host/user/profile/$id/$id/"))
            assertEquals(note, PostLink.parse(canonical))
            for (invalid in listOf("https://$host/user/profile/$id", "https://$host/explore",
                "https://$host/explore/fake", "https://$host.ex.org/explore/$id", "https://other@$host/explore/$id",
                "http://$host/explore/$id", "https://$host/explore/$id/add", "https://$host/login?next=$canonical")) {
                assertNull(PostLink.parse(invalid), invalid)
            }
        }
    }

    @Test fun rednoteIsThirdAndDoesNotLoadUntilSelectedOrOpened() = runTest {
        val browser = BrowserController(web, shelf, this, {})
        val red = Network.XIAOHONGSHU
        assertEquals(red, browser.platforms[2])
        browser.start()
        browser.share("来自小红书 https://www.rednote.com/explore/6710a0b1000000001b123abc?xsec_token=private")
        val note = requireNotNull((browser.panel as Panel.Editor).link)
        assertEquals(listOf(ig), web.visits.map { it.first })
        browser.open(note)
        assertEquals(red to note, web.visits.last())
        browser.select(red)
        assertEquals(listOf(Navigation.HOME), web.commands)
        browser.display(Panel.Reset(red))
        browser.confirmReset()
        assertEquals(listOf(red), web.resets)
    }

    @Test fun douyinIsFourthAndItsLinksKeepOnlyTheOfficialPostPath() = runTest {
        val browser = BrowserController(web, null, this, { fail(it) })
        val dy = Network.DOUYIN
        assertEquals(listOf(ig, x, Network.XIAOHONGSHU, dy), browser.platforms)
        assertEquals(browser.platforms.size, browser.platforms.map { it.id }.distinct().size)
        browser.start()
        assertEquals(listOf(ig), web.visits.map { it.first })
        browser.select(dy)
        browser.select(dy)
        assertEquals(listOf(ig, dy), web.visits.map { it.first })
        assertEquals(listOf(Navigation.HOME), web.commands)
        for (kind in listOf("video", "note")) {
            val path = "$kind/7345678912345678901"
            val post = PostLink.parse("https://douyin.com/$path/?from=private#detail")
            assertEquals(dy, post?.network)
            assertEquals("https://www.douyin.com/$path", post?.url)
        }
        assertNull(PostLink.parse(dy.home))
        assertNull(PostLink.parse("https://v.douyin.com/short/"))
        assertNull(PostLink.parse("https://www.douyin.com/user/123"))
        assertNull(PostLink.parse("https://www.douyin.com.evil.test/video/123"))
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
