package app.chuan

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Insets
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.drawToBitmap
import androidx.lifecycle.lifecycleScope
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Render the real Compose chrome against a local, network-free WebSession. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w390dp-h844dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrowserScreenTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private var carouselSamples by mutableStateOf(lazyOf(emptyList<CarouselSample>()))
    private val visits = mutableListOf<Network>()
    private val actions = mutableListOf<Navigation>()
    private val entries = mutableMapOf<PostLink, SavedLink>()
    private var covered = false
    private var resets = 0
    private var pageTaps = 0
    private lateinit var session: WebSession
    private var rendered by mutableStateOf<BrowserController?>(null)
    private val browser get() = requireNotNull(rendered)
    private lateinit var inputMode: InputModeManager
    private lateinit var host: View
    private lateinit var site: View

    @Before fun render() {
        session = object : WebSession {
            override fun show(network: Network, post: PostLink?) { visits += network }
            override fun cover(covered: Boolean) { this@BrowserScreenTest.covered = covered }
            override fun navigate(action: Navigation) { actions += action }
            override fun back() = false
            override fun reset(network: Network) { resets++ }
        }
        val store = object : BookmarkStore {
            override suspend fun load() = entries.values.toList()
            override suspend fun put(record: SavedLink) { entries[record.link] = record }
            override suspend fun remove(link: PostLink) { entries.remove(link) }
        }
        rendered = BrowserController(session, store, ui.activity.lifecycleScope, {})
        ui.runOnUiThread { browser.start() }
        ui.setContent {
            inputMode = LocalInputModeManager.current
            host = LocalView.current
            CompositionLocalProvider(LocalCarouselSamples provides carouselSamples) {
                BrowserScreen(browser) { size ->
                    AndroidView(
                        factory = { context ->
                            View(context).apply {
                                site = this
                                setOnClickListener { pageTaps++ }
                            }
                        },
                        modifier = size.testTag("website")
                    )
                }
            }
        }
        ui.waitForIdle()
    }

    private fun openMenu() {
        ui.onNode(isSelected()).performTouchInput { longClick() }
    }

    private val picker by lazy { TestAccounts(session) }
    private class TestAccounts(delegate: WebSession) : WebSession by delegate, AccountSessions {
        val switches = mutableListOf<String?>()
        var ig = AccountList("a", listOf(LocalAccount("a", "Adam", "@adam", 1),
            LocalAccount("b", "Priya", "@priya", 123)))
        var x = AccountList("x1", emptyList())
        var reads = 0
        var directory: Map<Network, AccountList> = emptyMap()
        val requests = mutableListOf<List<Network>>()
        var directoryStops = 0
        override fun observePlatformAccounts(networks: List<Network>, update: (Network, AccountList) -> Unit): () -> Unit {
            requests += networks
            networks.forEach { site -> directory[site]?.let { update(site, it) } }
            return { directoryStops++ }
        }
        override fun readAccounts(network: Network, update: (AccountList) -> Unit) {
            reads++
            update(directory[network] ?: if (network == Network.INSTAGRAM) ig else x)
        }
        override fun switchAccount(network: Network, id: String?) {
            switches += id
            val group = directory[network]
            if (group != null) directory = directory + (network to group.copy(active = id ?: "new"))
            else if (network == Network.X) x = x.copy(active = id ?: "new")
            else ig = ig.copy(active = id ?: "new")
        }
        override fun saveCurrent(network: Network, nickname: String): AccountList {
            x = x.copy(saved = listOf(LocalAccount(x.active, nickname)))
            return x
        }
    }

    @Test fun holdingReaderTabsDoesNotOpenAccountsOrGoHome() {
        ui.runOnIdle {
            visits.clear()
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
        }
        for ((index, network) in Network.entries.withIndex()) {
            val tab = ui.onNodeWithContentDescription(network.title)
            if (index > 0) tab.performTouchInput { click() }
            tab.assertIsSelected().assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnLongClick))
            tab.performTouchInput { longClick() }
            tab.assertIsSelected()
            ui.runOnIdle {
                assertNull(browser.panel)
                assertFalse(covered)
                assertEquals(0, picker.reads)
                assertTrue(actions.isEmpty())
            }
        }
        // Holding must not swallow the next deliberate tap or prevent a subsequent drag.
        val current = ui.onNode(isSelected())
        current.performTouchInput { click() }
        ui.onNodeWithText("切换账号").assertIsDisplayed()
        ui.runOnIdle { assertTrue(covered); assertTrue(actions.isEmpty()); assertEquals(0, picker.reads) }
        ui.onNodeWithText("推荐").performTouchInput { click() }
        current.performTouchInput {
            down(center)
            advanceEventTime(800)
            moveBy(Offset(-width.toFloat(), 0f))
            up()
        }
        ui.runOnIdle {
            assertEquals(listOf(Navigation.HOME), actions)
            assertEquals(Network.entries + Network.XIAOHONGSHU, visits)
            assertEquals(0, picker.reads)
            assertEquals(0, pageTaps)
        }
    }

    private fun startWithProfiles() {
        ui.runOnIdle {
            picker.directory = Network.entries.associateWith { site ->
                AccountList(site.id + "1", listOf(
                    LocalAccount(site.id + "1", site.title + " 一"),
                    LocalAccount(site.id + "2", site.title + " 二")
                ))
            }
            visits.clear()
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
        }
    }

    @Test fun douyinOffersFourReadingDestinationsBeforeAccountSwitching() {
        startWithProfiles()
        val tab = ui.onNodeWithContentDescription("抖音")
        tab.performClick()
        val destinations = linkedMapOf(
            "推荐" to Navigation.HOME,
            "关注" to Navigation.DOUYIN_FOLLOWING,
            "喜欢" to Navigation.DOUYIN_LIKED,
            "收藏" to Navigation.DOUYIN_FAVORITES
        )
        for ((label, target) in destinations) {
            tab.assertIsSelected().performClick()
            val rows = (destinations.keys + "切换账号").map {
                ui.onNodeWithText(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            }
            assertTrue(rows.zipWithNext().all { (a, b) -> a.bottom < b.top && a.center.x == b.center.x })
            ui.onNodeWithText(label).performClick()
            ui.runOnIdle {
                assertEquals(target, actions.last())
                assertFalse(covered)
                assertNull(browser.panel)
                assertTrue(picker.requests.isEmpty())
                assertTrue(picker.switches.isEmpty())
            }
        }
        assertEquals(destinations.values.toList(), actions)
        ui.onNodeWithContentDescription("X").performClick().performClick()
        destinations.keys.forEach { ui.onNodeWithText(it).assertDoesNotExist() }
        ui.onNodeWithText("首页").assertIsDisplayed()
    }

    @Test fun everyPlatformEndsWithItsOwnAccountSelector() {
        startWithProfiles()
        val homes = listOf("Reels", "首页", "发现", "推荐")
        for ((index, site) in Network.entries.withIndex()) {
            val tab = ui.onNodeWithContentDescription(site.title)
            if (index > 0) tab.performTouchInput { click() }
            tab.assertIsSelected().performTouchInput { click() }
            val button = ui.onNodeWithText("切换账号").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            val home = ui.onNodeWithText(homes[index]).assertIsDisplayed().fetchSemanticsNode()
            val resting = button.fetchSemanticsNode().boundsInRoot
            assertTrue(home.boundsInRoot.bottom < resting.top)
            ui.runOnIdle { assertTrue(covered); assertEquals(index * 2, picker.requests.size) }
            button.performTouchInput { click() }
            val raised = button.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val list = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, site.title + " 的账号"))
                .fetchSemanticsNode().boundsInRoot
            assertTrue(raised.top < resting.top && raised.bottom < list.top)
            assertEquals(raised.center.x, list.center.x, 1f)
            ui.onNodeWithText(homes[index]).assertDoesNotExist()
            ui.onNodeWithText(site.title + " 一").assertIsSelected()
            Network.entries.filterNot { it == site }.forEach { ui.onNodeWithText(it.title + " 二").assertDoesNotExist() }
            ui.runOnIdle { assertTrue(browser.back()); assertTrue(covered) }
            ui.onNodeWithText(site.title + " 一").assertDoesNotExist()
            assertEquals(resting, button.fetchSemanticsNode().boundsInRoot)
            ui.onNodeWithText(homes[index]).assertIsDisplayed()
            button.assertIsDisplayed().performClick()
            ui.onNodeWithText(site.title + " 二").assertIsNotSelected().performTouchInput { click() }
            button.assertDoesNotExist()
            tab.assertIsSelected()
            ui.runOnIdle {
                assertFalse(covered)
                assertEquals(site.id + "2", picker.switches.last())
                assertTrue(actions.isEmpty())
                assertEquals(0, pageTaps)
            }
        }
        ui.runOnIdle {
            assertEquals(Network.entries, visits)
            assertEquals(Network.entries.map { it.id + "2" }, picker.switches)
            assertEquals(Network.entries.flatMap { listOf(listOf(it), listOf(it)) }, picker.requests)
            assertEquals(picker.requests.size, picker.directoryStops)
            assertEquals(0, picker.reads)
        }
    }

    @Test fun selectingFromDirectoryPreservesPageAndUpdatesBothAccountPickers() {
        startWithProfiles()
        openDockEditor()
        val row = ui.onNodeWithContentDescription("X 账号")
        val at = row.fetchSemanticsNode().boundsInRoot
        row.performClick()
        ui.onNodeWithText("X 二").performTouchInput { click() }
        ui.onNodeWithText("X 二").assertDoesNotExist()
        assertEquals(at, row.fetchSemanticsNode().boundsInRoot)
        ui.runOnIdle {
            assertEquals(listOf(Network.INSTAGRAM), visits)
            assertTrue(covered)
            assertEquals(listOf("x2"), picker.switches)
        }
        row.performClick()
        ui.onNodeWithText("X 二").assertIsSelected().performClick()
        ui.runOnIdle { assertEquals(1, picker.switches.size); assertTrue(browser.back()) }
        ui.onNodeWithText("设置起始页").assertIsDisplayed()
        ui.runOnIdle { assertTrue(browser.back()) }
        val x = ui.onNodeWithContentDescription("X")
        x.performClick()
        x.performClick()
        ui.onNodeWithText("切换账号").performClick()
        ui.onNodeWithText("X 二").assertIsSelected()
        ui.onNodeWithText("X 一").performClick()
        openDockEditor()
        row.performClick()
        ui.onNodeWithText("X 一").assertIsSelected()
        ui.runOnIdle {
            assertEquals(listOf("x2", "x1"), picker.switches)
            assertEquals(listOf(Network.INSTAGRAM, Network.X), visits)
        }
    }

    @Test fun quickSwitcherUsesOnlyTheRealRowsOnAnOpaqueSurface() {
        startWithProfiles()
        val popup = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Instagram 的账号"))
        ui.runOnIdle { site.setBackgroundColor(Color.BLACK) }
        ui.onNodeWithContentDescription("Instagram").performClick()
        for (count in listOf(1, 2)) {
            ui.runOnIdle {
                picker.directory = mapOf(Network.INSTAGRAM to AccountList("1",
                    (1..count).map { LocalAccount("$it", "用户 $it", "@user.$it") }))
            }
            ui.onNodeWithText("切换账号").performTouchInput { click() }
            popup.assertHeightIsEqualTo((12 + 54 * count).dp)
            val frame = popup.fetchSemanticsNode().boundsInRoot
            val image = captureWindow()
            // Sample an unpainted part of the row. A glass tint would let the dark page through.
            val pixel = image.getPixel((frame.right - frame.width * .13f).toInt(), frame.center.y.toInt())
            assertEquals(Color.WHITE, pixel)
            if (count == 1) ui.onNodeWithText("用户 2").assertDoesNotExist()
            ui.onNodeWithText("用户 $count").assertIsDisplayed()
            ui.runOnIdle { assertTrue(browser.back()) }
            popup.assertDoesNotExist()
        }
    }

    @Test fun longSwitcherScrollsToLastAccountWithoutMovingHeadingOrPage() {
        startWithProfiles()
        ui.runOnIdle {
            picker.directory = mapOf(Network.INSTAGRAM to AccountList("0",
                (0..13).map { LocalAccount("$it", "账户 $it", "@user.$it") }))
        }
        val ig = ui.onNodeWithContentDescription("Instagram")
        val heading = ui.onNodeWithText("切换账号")
        val popup = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Instagram 的账号"))
        ig.performTouchInput { click() }
        heading.performTouchInput { click() }
        val top = heading.fetchSemanticsNode().boundsInRoot
        val panel = popup.fetchSemanticsNode().boundsInRoot
        val screen = ui.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue(top.top >= screen.top && top.bottom < screen.height * .25f)
        assertTrue(panel.top > top.bottom && panel.bottom < screen.bottom - with(ui.density) { 68.dp.toPx() })
        val last = ui.onNodeWithText("账户 13")
        last.assertIsNotDisplayed()
        popup.performTouchInput { swipeUp() }
        last.assertIsDisplayed()
        assertEquals(top, heading.fetchSemanticsNode().boundsInRoot)
        assertEquals(panel, popup.fetchSemanticsNode().boundsInRoot)
        last.performTouchInput { click() }
        ig.assertIsSelected().performClick()
        heading.performClick()
        last.assertIsSelected().assertIsDisplayed()
        popup.performTouchInput { swipeDown() }
        ui.onNodeWithText("账户 0").assertIsDisplayed()
        assertEquals(top, heading.fetchSemanticsNode().boundsInRoot)
        ui.onNodeWithText("账户 1").performClick()
        ig.performClick()
        heading.performClick()
        ui.onNodeWithText("账户 0").assertIsDisplayed()
        ui.onNodeWithText("账户 1").assertIsDisplayed().assertIsSelected()
        heading.performTouchInput { click() }
        popup.assertDoesNotExist()
        ui.onNodeWithText("Reels").assertIsDisplayed()
        ui.runOnIdle {
            assertEquals(0, pageTaps)
            assertEquals(listOf("13", "1"), picker.switches)
            assertEquals(listOf(Network.INSTAGRAM), visits)
        }
    }

    @Config(sdk = [35], qualifiers = "zh-rCN-w640dp-h260dp-land-night-xhdpi")
    @Test fun actionAccountListFitsShortLandscapeAndAllowsScrolling() {
        startWithProfiles()
        ui.runOnIdle { picker.directory = mapOf(Network.INSTAGRAM to AccountList("0",
            (0..8).map { LocalAccount("$it", "用户 $it") })) }
        ui.onNodeWithContentDescription("Instagram").performClick()
        ui.onNodeWithText("切换账号").performClick()
        val heading = ui.onNodeWithText("切换账号")
        val top = heading.fetchSemanticsNode().boundsInRoot
        val popup = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Instagram 的账号"))
        val panel = popup.fetchSemanticsNode().boundsInRoot
        assertTrue(top.top >= 0 && top.bottom < panel.top)
        assertTrue(panel.bottom <= ui.onRoot().fetchSemanticsNode().boundsInRoot.bottom)
        val last = ui.onNodeWithText("用户 8").performScrollTo().assertIsDisplayed()
        assertEquals(top, heading.fetchSemanticsNode().boundsInRoot)
        last.performClick()
        ui.runOnIdle { assertEquals(listOf("8"), picker.switches); assertFalse(covered) }
    }

    @Test fun standaloneAccountPreviewKeepsPlatformAccountsSeparate() {
        ui.runOnIdle {
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
        }
        val ig = ui.onNodeWithContentDescription("Instagram")
        val x = ui.onNodeWithContentDescription("X")
        x.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnLongClick))
        val anchor = ig.fetchSemanticsNode().boundsInRoot
        // The standalone preview opens the picker directly on startup.
        ui.runOnIdle { browser.openAccounts() }
        ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Instagram 账号"))
            .assertWidthIsEqualTo(214.dp).assertHeightIsEqualTo(159.dp)
        ui.onNodeWithText("Adam").assertIsSelected().assertHeightIsAtLeast(48.dp)
        ui.onNodeWithText("@priya").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        ui.onNodeWithContentDescription("上次查看时未读消息 99+ 条").assertExists()
        ui.onNodeWithText("添加账号").assertIsDisplayed().assertHeightIsAtLeast(48.dp).also {
            assertTrue(it.fetchSemanticsNode().boundsInRoot.bottom < anchor.top)
        }
        ui.runOnIdle { assertTrue(covered) }
        ui.onNodeWithText("Priya").performClick()
        ui.runOnIdle { assertEquals(listOf("b"), picker.switches); assertFalse(covered) }
        ui.runOnIdle { browser.openAccounts() }
        ui.onNodeWithText("Priya").assertIsSelected().performClick()
        ui.runOnIdle { assertTrue(actions.isEmpty()); assertEquals(1, picker.switches.size) }
        x.performClick()
        ui.runOnIdle { browser.openAccounts() }
        ui.onNodeWithText("Adam").assertDoesNotExist()
        ui.onNodeWithText("保存当前账号").performClick()
        ui.onNodeWithText("保存").assertIsNotEnabled()
        ui.onNode(hasSetTextAction()).performTextInput("My local X")
        ui.onNodeWithText("保存").performClick()
        ui.onNodeWithText("My local X").assertIsSelected()
        ui.runOnIdle { assertTrue(browser.back()); assertFalse(covered) }
        ui.onNodeWithText("My local X").assertDoesNotExist()
        x.performClick()
        ui.onNodeWithText("首页").performClick()
        ui.runOnIdle { assertEquals(listOf(Navigation.HOME), actions) }
    }

    // PixelCopy exercises the hardware render path, unlike drawToBitmap().
    private fun captureWindow(): Bitmap = ui.runOnIdle {
        val window = ui.activity.window
        val view = window.decorView
        Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { bitmap ->
            PixelCopy.request(window, bitmap, { assertEquals(PixelCopy.SUCCESS, it) }, Handler(Looper.getMainLooper()))
        }
    }

    @Test fun glassSoftensThePageEdgeOnlyInsideTheAccountList() {
        ui.runOnIdle {
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
            // A sharp vertical black/white edge runs through the picker and the page above it.
            val stripe = Bitmap.createBitmap(intArrayOf(Color.BLACK, Color.WHITE), 2, 1, Bitmap.Config.ARGB_8888)
            site.background = BitmapDrawable(site.resources, stripe).apply { isFilterBitmap = false }
        }
        ui.runOnIdle { browser.openAccounts() }
        val row = ui.onNodeWithText("Adam").fetchSemanticsNode().boundsInRoot
        val image = captureWindow()
        fun contrast(y: Int, distance: Int): Int {
            val x = image.width / 2
            return Color.red(image.getPixel(x + distance, y)) - Color.red(image.getPixel(x - distance, y))
        }
        val inside = row.bottom.toInt() + 1
        assertTrue("The page must stay sharp", contrast((row.top - row.height).toInt(), 3) > 200)
        assertTrue("Blur softens fine detail", contrast(inside, 3) < 25)
        assertTrue("Glass still transmits backdrop colour", contrast(inside, 40) > 35)
    }

    @Config(qualifiers = "zh-rCN-w320dp-h520dp-port-xhdpi")
    @Test fun compactPickerScrollsToAllAccountsOnANarrowScreen() {
        ui.runOnIdle {
            picker.ig = AccountList("0", List(9) {
                LocalAccount("$it", "昵称很长的账号 $it", "@user_$it", 100)
            })
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
        }
        val ig = ui.onNodeWithContentDescription("Instagram")
        val anchor = ig.fetchSemanticsNode().boundsInRoot
        ui.runOnIdle { browser.openAccounts() }
        val sheet = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Instagram 账号"))
        val bounds = sheet.fetchSemanticsNode().boundsInRoot
        val root = ui.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.left >= root.left && bounds.right <= root.right)
        assertTrue(bounds.top >= root.top && bounds.bottom < anchor.top)
        assertTrue(bounds.height <= with(ui.density) { 303.dp.toPx() })
        ui.onNodeWithText("添加账号").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("@user_8").performScrollTo().assertIsDisplayed().performClick()
        ui.runOnIdle { assertEquals(listOf("8"), picker.switches) }
    }

    @Test fun standalonePickerStaysAboveFixedDockAndOutsideTapDoesNotReachWebsite() {
        ui.runOnIdle {
            picker.x = picker.ig
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
            browser.select(Network.X)
        }
        val tab = ui.onNodeWithContentDescription("X")
        val before = tab.fetchSemanticsNode().boundsInRoot
        tab.performTouchInput { swipe(center, Offset(centerX, -1900f), durationMillis = 370) }
        assertEquals(before, tab.fetchSemanticsNode().boundsInRoot)
        ui.runOnIdle { browser.openAccounts() }
        ui.onNodeWithText("Adam").assertIsDisplayed()
        val sheet = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "X 账号"))
        assertTrue(sheet.fetchSemanticsNode().boundsInRoot.bottom < before.top)
        ui.onRoot().performTouchInput { click(Offset(10f, height - 12f)) }
        ui.onNodeWithText("Adam").assertDoesNotExist()
        ui.runOnIdle { assertEquals(0, pageTaps); assertFalse(covered); assertTrue(actions.isEmpty()) }
    }

    @Test fun onlyDedicatedVideoReachesBothEdgesAndTheDockDoesNotMoveOnLayoutChanges() {
        ui.runOnIdle {
            rendered = BrowserController(session, null, ui.activity.lifecycleScope, {})
            browser.start()
            browser.select(Network.DOUYIN)
            browser.receive(PageState(Network.DOUYIN, layout = PageLayout.VIDEO))
            host.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 100, 0, 0))
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 48))
                .build())
        }
        val root = ui.onRoot().fetchSemanticsNode().boundsInRoot
        val web = ui.onNodeWithTag("website")
        assertEquals(root, web.fetchSemanticsNode().boundsInRoot)
        val tab = ui.onNodeWithContentDescription("抖音")
        val position = tab.fetchSemanticsNode().boundsInRoot
        assertEquals(root.bottom - 48f - with(ui.density) { 20.dp.toPx() }, position.bottom, 1f)
        ui.runOnIdle { browser.receive(PageState(Network.DOUYIN)) }
        val login = web.fetchSemanticsNode().boundsInRoot
        assertEquals(root.top + 100f, login.top, 1f)
        assertEquals(position.top - with(ui.density) { 12.dp.toPx() }, login.bottom, 1f)
        assertEquals(position, tab.fetchSemanticsNode().boundsInRoot)
        ui.runOnIdle { browser.receive(PageState(Network.DOUYIN, layout = PageLayout.DETAIL)) }
        assertEquals(login, web.fetchSemanticsNode().boundsInRoot)
        ui.runOnIdle { browser.receive(PageState(Network.DOUYIN, layout = PageLayout.FEED)) }
        val feed = web.fetchSemanticsNode().boundsInRoot
        assertEquals(login.top, feed.top, 1f)
        assertEquals(root.bottom - 48f, feed.bottom, 1f)
        ui.runOnIdle { browser.receive(PageState(Network.DOUYIN, layout = PageLayout.VIDEO)) }
        assertEquals(root, web.fetchSemanticsNode().boundsInRoot)
        assertEquals(position, tab.fetchSemanticsNode().boundsInRoot)
    }

    @Test fun xhsLoginShadesBothInsetsAndTheDockWithoutMovingThePage() {
        val page = PageState(Network.XIAOHONGSHU, layout = PageLayout.DETAIL)
        ui.runOnIdle {
            rendered = BrowserController(session, null, ui.activity.lifecycleScope, {})
            browser.start()
            browser.select(page.network)
            browser.receive(page)
            host.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 100, 0, 0))
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 48))
                .build())
        }
        val web = ui.onNodeWithTag("website")
        val bounds = web.fetchSemanticsNode().boundsInRoot
        val dock = ui.onNode(isSelected()).fetchSemanticsNode().boundsInRoot
        fun verify(brightness: Int) {
            // Draw the Compose host directly. Robolectric has no window compositor.
            val pixels = ui.runOnIdle { host.drawToBitmap() }
            for (y in listOf(40, dock.center.y.toInt(), pixels.height - 10)) {
                assertEquals(Color.rgb(brightness, brightness, brightness), pixels.getPixel(20, y))
            }
            assertEquals(bounds, web.fetchSemanticsNode().boundsInRoot)
            assertEquals(dock, ui.onNode(isSelected()).fetchSemanticsNode().boundsInRoot)
        }
        verify(255)
        ui.runOnIdle { browser.receive(page.copy(loginVisible = true)) }
        verify(191)
        ui.runOnIdle { browser.receive(page) }
        verify(255)
    }

    @Test fun switchingSitesAndSlowLoadsKeepThePageTappableWithoutLoadingOverlays() {
        ui.runOnIdle {
            rendered = BrowserController(session, null, ui.activity.lifecycleScope, {})
            browser.start()
        }
        val progress = ui.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        val site = ui.onNodeWithTag("website")
        var taps = 0
        for ((index, network) in Network.entries.withIndex()) {
            val tab = ui.onNodeWithContentDescription(network.title)
            if (index > 0) tab.performClick()
            val layout = if (network == Network.DOUYIN) PageLayout.VIDEO else PageLayout.FEED
            val pending = PageState(network, progress = 65, waitingForContent = true, layout = layout)
            val committed = pending.copy(waitingForContent = false)
            ui.runOnIdle { browser.receive(pending.copy(progress = 1)) }
            val bounds = site.fetchSemanticsNode().boundsInRoot
            // WebView can report partial progress even after the first visible commit.
            val states = listOf(
                pending, pending.copy(slowLoading = true),
                committed, committed.copy(progress = 100, slowLoading = true)
            )
            for (page in states) {
                ui.runOnIdle { browser.receive(page) }
                ui.onNodeWithText("网页加载较慢").assertDoesNotExist()
                ui.onNodeWithText("重试").assertDoesNotExist()
                ui.onNodeWithText("关闭").assertDoesNotExist()
                ui.onNodeWithText("外部打开").assertDoesNotExist()
                progress.assertDoesNotExist()
                tab.assertIsSelected()
                assertEquals(bounds, site.fetchSemanticsNode().boundsInRoot)
                site.performTouchInput { click(Offset(centerX, 24.dp.toPx())) }
                taps++
            }
        }
        ui.runOnIdle {
            assertEquals(taps, pageTaps)
            assertTrue(actions.isEmpty())
            assertFalse(covered)
        }
    }

    @Test fun readerKeepsTheBarInPlaceAndExposesOnlyRetryOnErrors() {
        ui.runOnIdle {
            rendered = BrowserController(session, null, ui.activity.lifecycleScope, {})
            browser.start()
        }
        val initial = ui.onNode(isSelected()).fetchSemanticsNode().boundsInRoot.bottom
        for (network in Network.entries) {
            if (network != Network.INSTAGRAM) ui.onNodeWithContentDescription(network.title).performClick()
            val active = ui.onNodeWithContentDescription(network.title).assertIsSelected()
            assertEquals(initial, active.fetchSemanticsNode().boundsInRoot.bottom, 1f)
            active.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnLongClick))
            ui.onNodeWithText("本机收藏").assertDoesNotExist()
        }
        ui.runOnIdle {
            browser.receive(PageState(Network.DOUYIN, error = "网页载入失败"))
            assertTrue(actions.isEmpty())
        }
        ui.onNodeWithText("外部打开").assertDoesNotExist()
        ui.onNodeWithText("重试").performClick()
        ui.runOnIdle {
            assertEquals(listOf(Navigation.RELOAD), actions)
            browser.receive(PageState(Network.DOUYIN, progress = 30, waitingForContent = true))
        }
        ui.onNodeWithText("重试").assertDoesNotExist()
        ui.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertDoesNotExist()
    }

    @Test fun gearIsAnAccessibleTopLeftActionOnVideoAndFeedWithNoIntermediateMenu() {
        ui.runOnIdle {
            visits.clear()
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
            host.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 98, 0, 0))
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 60)).build())
        }
        val gear = ui.onNodeWithContentDescription("打开设置")
        val pane = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Chuan 设置"))
        for ((index, network) in Network.entries.withIndex()) {
            if (index > 0) ui.onNodeWithContentDescription(network.title).performClick()
            ui.runOnIdle {
                val layout = if (index % 2 == 0) PageLayout.VIDEO else PageLayout.FEED
                browser.receive(PageState(network, layout = layout))
            }
            val reader = ui.onNodeWithTag("website").fetchSemanticsNode().boundsInRoot
            val rect = gear.assertIsDisplayed().assertWidthIsEqualTo(48.dp).assertHeightIsAtLeast(48.dp)
                .fetchSemanticsNode().boundsInRoot
            assertEquals(24f, rect.left, 1f)
            assertEquals(98f + 24f, rect.top, 1f)
            gear.performTouchInput { click() }
            pane.assertIsDisplayed().assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            gear.assertDoesNotExist()
            ui.onNodeWithContentDescription("打开侧边栏").assertDoesNotExist()
            ui.onNodeWithContentDescription("当前 X 账号头像").assertDoesNotExist()
            ui.onNodeWithText("账号管理").assertDoesNotExist()
            ui.onNodeWithText("正在关注", substring = true).assertDoesNotExist()
            ui.onNodeWithText("设置").assertIsDisplayed().assertHasNoClickAction()
            ui.onNodeWithText("设置起始页").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            ui.onNodeWithText("平台管理").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            ui.onAllNodes(hasClickAction()).assertCountEquals(3)
            ui.runOnIdle { assertTrue(covered); assertEquals(0, picker.reads) }
            ui.onNodeWithContentDescription("关闭设置").performTouchInput { click() }
            pane.assertDoesNotExist()
            gear.assertIsDisplayed()
            ui.onNodeWithContentDescription(network.title).assertIsSelected()
            assertEquals(reader, ui.onNodeWithTag("website").fetchSemanticsNode().boundsInRoot)
            ui.runOnIdle { assertFalse(covered); assertEquals(0, pageTaps) }
        }
        ui.runOnIdle {
            assertEquals(Network.entries.toList(), visits)
            assertEquals(0, picker.directoryStops)
            assertTrue(actions.isEmpty())
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun settingsConsumeEscapeAndAccessibilityDismissBeforeTheReader() {
        val gear = ui.onNodeWithContentDescription("打开设置")
        val pane = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Chuan 设置"))
        val dock = ui.onNodeWithContentDescription("Instagram")
        dock.performTouchInput { swipe(center, Offset(centerX, -420f), durationMillis = 370) }
        val before = dock.fetchSemanticsNode().boundsInRoot
        gear.performClick()
        pane.performKeyInput { pressKey(Key.Escape) }
        gear.assertIsDisplayed().performClick()
        pane.performSemanticsAction(SemanticsActions.Dismiss)
        pane.assertDoesNotExist()
        gear.assertIsDisplayed()
        assertEquals(before, dock.fetchSemanticsNode().boundsInRoot)
        ui.runOnIdle {
            assertFalse(covered)
            assertEquals(0, pageTaps)
            assertEquals(listOf(Network.INSTAGRAM), visits)
        }
    }

    @Test fun blankSheetSpaceDoesNotTapThroughAndTheTopStripClosesToTheSameReader() {
        val gear = ui.onNodeWithContentDescription("打开设置")
        gear.performTouchInput { click() }
        ui.onRoot().performTouchInput { click(Offset(width * .9f, centerY)) }
        ui.onNodeWithText("设置起始页").assertIsDisplayed()
        ui.runOnIdle { assertTrue(covered); assertEquals(0, pageTaps) }
        ui.onRoot().performTouchInput { click(Offset(centerX, 38f)) }
        gear.assertIsDisplayed()
        ui.runOnIdle { assertFalse(covered); assertEquals(0, pageTaps) }
        ui.onRoot().performTouchInput { click(center) }
        ui.runOnIdle { assertEquals(1, pageTaps) }
    }

    @Test fun loginAndPageKeyboardTemporarilyHideTheGear() {
        val gear = ui.onNodeWithContentDescription("打开设置")
        val dock = ui.onNodeWithContentDescription("Instagram")
        val initial = dock.fetchSemanticsNode().boundsInRoot
        val page = PageState(Network.INSTAGRAM, layout = PageLayout.VIDEO)
        ui.runOnIdle { browser.receive(page.copy(loginVisible = true)) }
        gear.assertDoesNotExist()
        ui.runOnIdle {
            browser.receive(page)
            host.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, 560))
                .setVisible(WindowInsets.Type.ime(), true).build())
        }
        gear.assertDoesNotExist()
        dock.assertDoesNotExist()
        ui.runOnIdle { host.dispatchApplyWindowInsets(WindowInsets.Builder().build()) }
        gear.assertIsDisplayed()
        assertEquals(initial, dock.fetchSemanticsNode().boundsInRoot)
    }

    @Test fun settingsRemainReachableWithAnEmptyDock() {
        ui.runOnIdle { browser.settings.updateDockOrder(emptyList()) }
        ui.onNodeWithContentDescription("Instagram").assertDoesNotExist()
        openDockEditor()
        ui.onNodeWithText("拖到这里添加").assertIsDisplayed()
        ui.runOnIdle { assertTrue(browser.back()) }
        ui.onNodeWithText("设置起始页").assertIsDisplayed()
        ui.runOnIdle { assertTrue(browser.back()) }
        ui.onNodeWithContentDescription("打开设置").assertIsDisplayed()
        ui.runOnIdle { assertFalse(covered); assertEquals(0, pageTaps) }
    }

    @Config(sdk = [28], qualifiers = "zh-rCN-w720dp-h360dp-land-night-xhdpi")
    @Test fun darkLandscapeGearOpensSettingsAndBackReturnsStraightToThePage() {
        val gear = ui.onNodeWithContentDescription("打开设置")
        gear.performTouchInput { click() }
        ui.onNodeWithText("设置起始页").assertIsDisplayed()
        ui.onNodeWithText("平台管理").assertIsDisplayed()
        ui.runOnIdle { assertTrue(browser.back()) }
        gear.assertIsDisplayed()
        ui.runOnIdle { assertFalse(covered); assertEquals(0, pageTaps) }
    }

    @Test fun obsoleteAppearanceValuesAreIgnoredWhenLoadingPreferences() {
        val prefs = ui.activity.getSharedPreferences("chuan_appearance", 0)
        // Even an incorrectly typed old flag must not be read on startup.
        prefs.edit().putInt("sidebar_opacity", 30).putString("movable_dock", "true").apply()
        val settings = ui.activity.loadAppSettings()
        settings.chooseStartPage(Network.X)
        assertEquals(Network.X, ui.activity.loadAppSettings().startPage)
        assertEquals("true", prefs.getString("movable_dock", null))
    }

    @Config(sdk = [35], qualifiers = "zh-rCN-w390dp-h844dp-port-notnight-xhdpi")
    @Test fun settingsSheetDimsTheActualReaderAtTheTopAndFillsTheBottomCorners() {
        ui.runOnIdle { site.setBackgroundColor(Color.rgb(50, 125, 220)) }
        val before = captureWindow()
        ui.onNodeWithContentDescription("打开设置").performClick()
        val title = ui.onNodeWithText("设置").assertHasNoClickAction().fetchSemanticsNode().boundsInRoot
        val close = ui.onNodeWithContentDescription("关闭设置").assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode().boundsInRoot
        val row = ui.onNodeWithText("设置起始页").fetchSemanticsNode().boundsInRoot
        val manage = ui.onNodeWithText("平台管理").fetchSemanticsNode().boundsInRoot
        assertEquals(row.left, manage.left, 1f)
        assertEquals(row.right, manage.right, 1f)
        assertEquals(row.bottom, manage.top, 1f)
        val settings = captureWindow()
        val x = settings.width / 2
        val top = (settings.height * .0656f).toInt()
        assertEquals(x.toFloat(), title.center.x, 1f)
        assertEquals(top + 74f, title.center.y, 2f)
        assertEquals(title.center.y, close.center.y, 2f)
        assertEquals(36f, row.left, 1f)
        assertEquals(settings.width - 36f, row.right, 1f)
        assertEquals(top + 174f, row.top, 2f)
        val source = before.getPixel(x, top / 2)
        val shaded = settings.getPixel(x, top / 2)
        val dim = Color.red(shaded)
        assertEquals(Color.red(source) * .8f, dim.toFloat(), 2f)
        assertEquals(Color.green(source) * .8f, Color.green(shaded).toFloat(), 2f)
        assertEquals(Color.blue(source) * .8f, Color.blue(shaded).toFloat(), 2f)
        assertEquals(dim, Color.red(settings.getPixel(1, top + 4)))
        assertEquals(dim, Color.red(settings.getPixel(settings.width - 2, top + 4)))
        val surface = settings.getPixel(x, top + 4)
        assertEquals(Color.rgb(250, 250, 251), surface)
        // A clear strip between the label and value crosses both rows, including their edges.
        val gap = (row.left + row.width * .56f).toInt()
        for (y in row.top.toInt()..manage.bottom.toInt()) {
            assertEquals("Settings rows must sit directly on the sheet at y=$y",
                surface, settings.getPixel(gap, y))
        }
        assertEquals(surface, settings.getPixel(1, settings.height - 2))
        assertEquals(surface, settings.getPixel(settings.width - 2, settings.height - 2))
    }

    @Test fun pullingSettingsDownReturnsToReaderAndShortOrCancelledDragsSnapBack() {
        val settings = ui.onNodeWithContentDescription("打开设置")
        settings.performClick()
        val close = ui.onNodeWithContentDescription("关闭设置")
        val row = ui.onNodeWithText("平台管理")
        val initial = row.fetchSemanticsNode().boundsInRoot
        ui.onRoot().performTouchInput {
            swipe(initial.center, initial.center + Offset(2f, 116f), durationMillis = 440)
        }
        close.assertIsDisplayed()
        assertEquals(initial, row.fetchSemanticsNode().boundsInRoot)
        ui.onRoot().performTouchInput {
            down(center)
            moveBy(Offset(0f, 350f))
            cancel()
        }
        assertEquals(initial, row.fetchSemanticsNode().boundsInRoot)
        ui.onRoot().performTouchInput {
            swipe(center, center - Offset(350f, 12f), durationMillis = 250)
            swipe(center, center - Offset(0f, 375f), durationMillis = 250)
        }
        close.assertIsDisplayed()
        ui.onRoot().performTouchInput {
            swipe(initial.center, initial.center + Offset(2f, 375f), durationMillis = 540)
        }
        close.assertDoesNotExist()
        settings.assertIsDisplayed().assertHasClickAction().performClick()
        row.performClick()
        ui.onNodeWithContentDescription("返回 Chuan 设置").assertIsDisplayed()
        ui.onRoot().performTouchInput { swipe(center, center + Offset(0f, 380f), durationMillis = 360) }
        row.assertDoesNotExist()
        settings.assertIsDisplayed().assertHasClickAction().performClick()
        close.assertIsDisplayed()
        ui.runOnIdle {
            assertTrue(covered)
            assertEquals(0, pageTaps)
            assertTrue(actions.isEmpty())
        }
    }

    @Test fun quickPullFromTheTitleClearsTheSheetBelowATallStatusBar() {
        ui.runOnIdle {
            host.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 144, 0, 0)).build())
        }
        val settings = ui.onNodeWithContentDescription("打开设置")
        settings.performClick()
        val title = ui.onNodeWithText("设置").assertHasNoClickAction().fetchSemanticsNode().boundsInRoot
        assertEquals(144f + 16f + 74f, title.center.y, 2f)
        // Below the normal distance threshold, but with a deliberate downward flick.
        ui.onRoot().performTouchInput {
            swipe(title.center, title.center + Offset(0f, 168f), durationMillis = 72)
        }
        settings.assertIsDisplayed().assertHasClickAction()
        ui.onNodeWithContentDescription("关闭设置").assertDoesNotExist()
        ui.runOnIdle { assertFalse(covered); assertEquals(0, pageTaps) }
    }

    @Test fun startPageMenuSelectsOnlyTheNextLaunchAndPersistsWithoutChangingTheLiveWebsite() {
        ui.runOnIdle {
            visits.clear()
            val settings = ui.activity.loadAppSettings()
            rendered = BrowserController(session, null, ui.activity.lifecycleScope, { fail(it) }, settings = settings)
            browser.start()
        }
        ui.onNodeWithContentDescription("打开设置").performClick()
        val start = ui.onNodeWithText("设置起始页")
        start.assert(hasText("Instagram")).performTouchInput { click() }
        ui.onAllNodes(hasClickAction()).assertCountEquals(4)
        ui.onNodeWithText("Instagram").assertIsSelected()
        ui.onNodeWithText("X").assertIsNotSelected().performTouchInput { click() }
        start.assert(hasText("X")).assertIsDisplayed()
        ui.onNodeWithText("平台管理").assertIsDisplayed()
        ui.runOnIdle {
            assertTrue(covered)
            assertEquals(Network.INSTAGRAM, browser.page.network)
            assertEquals(listOf(Network.INSTAGRAM), visits)
            assertTrue(actions.isEmpty())
            assertEquals(0, pageTaps)
            assertTrue(browser.back())
            assertFalse(covered)
            val stored = ui.activity.loadAppSettings()
            assertEquals(Network.X, stored.startPage)
            rendered = BrowserController(session, null, ui.activity.lifecycleScope, { fail(it) }, settings = stored)
            assertEquals(Network.X, browser.page.network)
            browser.start()
            assertEquals(listOf(Network.INSTAGRAM, Network.X), visits)
        }
        ui.onNodeWithContentDescription("X").assertIsSelected()
        ui.onNodeWithContentDescription("打开设置").performClick()
        start.performClick()
        ui.onNodeWithText("X").assertIsSelected()
        ui.onRoot().performTouchInput { click(Offset(42f, centerY)) }
        start.assert(hasText("X")).assertIsDisplayed().performClick()
        ui.runOnIdle { assertTrue(browser.back()) }
        start.assert(hasText("X")).assertIsDisplayed()
        ui.runOnIdle { assertTrue(covered); assertEquals(0, pageTaps) }
    }

    @Config(sdk = [35], qualifiers = "zh-rCN-w640dp-h260dp-land-night-xhdpi")
    @Test fun startPageMenuFitsAllPlatformsInShortWindowsAndDoesNotDismissTheSheet() {
        ui.runOnIdle {
            host.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 80, 0, 0))
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 76)).build())
        }
        ui.onNodeWithContentDescription("打开设置").performClick()
        val start = ui.onNodeWithText("设置起始页")
        start.performClick()
        val bottom = ui.onRoot().fetchSemanticsNode().boundsInRoot.bottom - 76f
        for (site in Network.entries) {
            val bounds = ui.onNodeWithText(site.title).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
                .fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.top > 80f && bounds.bottom <= bottom)
        }
        ui.onNodeWithText("抖音").performTouchInput { click() }
        start.assert(hasText("抖音")).assertIsDisplayed()
        ui.runOnIdle {
            assertEquals(Network.DOUYIN, browser.startPage)
            assertEquals(Network.INSTAGRAM, browser.page.network)
            assertTrue(covered)
        }
    }

    @Test fun unknownPlatformKeysFallBackToTheFirstPlatformAndDoNotAffectAppearance() {
        val prefs = ui.activity.getSharedPreferences("chuan_appearance", 0)
        prefs.edit().putInt("start_page_platform", 27).putInt("sidebar_opacity", 45).apply()
        assertNull(ui.activity.loadAppSettings().startPage)
        prefs.edit().putString("start_page_platform", "unknown").apply()
        val loaded = ui.activity.loadAppSettings()
        assertNull(loaded.startPage)
        assertEquals(45, prefs.getInt("sidebar_opacity", -1))
        loaded.chooseStartPage(Network.XIAOHONGSHU)
        assertEquals("xhs", prefs.getString("start_page_platform", null))
        assertEquals(Network.XIAOHONGSHU, ui.activity.loadAppSettings().startPage)
    }

    private fun openDockEditor() {
        ui.onNodeWithContentDescription("打开设置").performClick()
        ui.onNodeWithText("平台管理").performClick()
    }

    private fun centerOf(label: String) = ui.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot.center

    private fun holdAndDrag(from: Offset, to: Offset, via: Offset? = null, abort: Boolean = false) {
        ui.onRoot().performTouchInput {
            down(from)
            advanceEventTime(650)
            moveTo(from)
            if (via != null) moveTo(via, 80)
            moveTo(to, 90)
            if (abort) cancel() else up()
        }
        ui.waitForIdle()
    }

    @Test fun dockAndCarouselStayInUpperMiddleAboveThePlatformRows() {
        ui.runOnIdle {
            host.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 60, 0, 0))
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 48)).build())
        }
        openDockEditor()
        val root = ui.onRoot().fetchSemanticsNode().boundsInRoot
        val headerBottom = centerOf("返回 Chuan 设置").y + with(ui.density) { 37.dp.toPx() }
        val contentBottom = root.bottom - 48f
        fun checkCentered() {
            val dock = ui.onNodeWithContentDescription("底栏预览").fetchSemanticsNode().boundsInRoot
            val ring = ui.onNodeWithContentDescription("支持的平台").fetchSemanticsNode().boundsInRoot
            assertEquals(root.center.x, dock.center.x, 1f)
            assertEquals(root.center.x, ring.center.x, 1f)
            val middle = (dock.top + ring.bottom) / 2f
            assertEquals(headerBottom + (contentBottom - headerBottom) * .28f, middle, 2f)
            assertTrue(middle / root.height in .35f.. .42f)
            val field = ui.onNodeWithContentDescription("搜索平台").fetchSemanticsNode().boundsInRoot
            assertTrue(dock.top > field.bottom && dock.bottom <= ring.top)
            assertTrue(centerOf("Instagram 账号").y > ring.bottom)
            assertTrue(centerOf("抖音 账号").y < contentBottom)
        }
        checkCentered()
        ui.onNodeWithContentDescription("从底栏移除 X").performClick()
        checkCentered()
    }

    @Test fun dockPreviewLeavesTheSheetClearBetweenIcons() = checkDockGlass()

    @Config(sdk = [35], qualifiers = "zh-rCN-w390dp-h844dp-port-night-xhdpi")
    @Test fun dockPreviewDoesNotWashOutTheDarkSheet() = checkDockGlass()

    private fun checkDockGlass() {
        openDockEditor()
        val dock = ui.onNodeWithContentDescription("底栏预览").fetchSemanticsNode().boundsInRoot
        val x = (centerOf("底栏中的 X").x + centerOf("底栏中的 小红书").x) / 2
        val image = captureWindow()
        val outside = (dock.left - dock.height / 2).toInt()
        // Sample below the removal badges and away from the blue selection and the rim.
        val y = dock.center.y.toInt()
        for (row in y..(dock.bottom - dock.height / 6).toInt()) {
            assertEquals("The dock must not tint its centre at y=$row",
                image.getPixel(outside, row), image.getPixel(x.toInt(), row))
        }
        val paper = image.getPixel(outside, y)
        assertTrue("The clear dock should keep its glass edge",
            (dock.left.toInt() until (dock.left + dock.height / 10).toInt()).any { image.getPixel(it, y) != paper })

        val field = ui.onNodeWithContentDescription("搜索平台")
        fun checkSearchGlass(frame: Bitmap) {
            val rect = field.fetchSemanticsNode().boundsInRoot
            val cy = rect.center.y.toInt()
            // The field's face should match the bare sheet even when the result list is frosted.
            val middle = (rect.height / 4).toInt()
            for (row in (cy - middle)..(cy + middle)) {
                assertEquals("Search must leave the sheet clear at y=$row",
                    paper, frame.getPixel(rect.center.x.toInt(), row))
            }
            assertTrue("The field should retain its glass rim",
                (rect.left.toInt() until (rect.left + rect.height / 10).toInt()).any { frame.getPixel(it, cy) != paper })
        }
        checkSearchGlass(image)
        field.performClick().performTextInput("推特")
        ui.onNodeWithContentDescription("平台搜索结果").assertIsDisplayed()
        checkSearchGlass(captureWindow())
    }

    @Test fun platformAccountsFloatOverTheOtherRowsAndCloseBeforeSettings() {
        ui.runOnIdle {
            carouselSamples = ui.activity.assets.carouselSamples()
            picker.directory = mapOf(
                Network.INSTAGRAM to picker.ig,
                Network.X to AccountList("x2", listOf(
                    LocalAccount("x1", "Adam Marsh", "@adam.marsh"),
                    LocalAccount("x2", "Nora Wilder", "@nora.wilder"),
                    LocalAccount("x3", "Priya Raman", "@priya"))),
                Network.DOUYIN to AccountList("d", listOf(
                    LocalAccount("d", "晚风", "@wind"), LocalAccount("d2", "山河", "@hillwalk")))
            )
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
        }
        openDockEditor()
        val accounts = Network.entries.map { it.title + " 账号" }
        val labels = listOf("底栏预览", "平台图标预览") + accounts
        fun positions() = labels.map { centerOf(it) }
        val before = positions()
        for (name in accounts) ui.onNodeWithContentDescription(name).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        ui.onNodeWithContentDescription("Bluesky 账号").assertDoesNotExist()
        ui.onNodeWithText("@nora.wilder").assertDoesNotExist()
        ui.onNodeWithText("Nora Wilder").assertDoesNotExist()
        for (site in Network.entries) {
            val title = ui.onNodeWithText(site.title).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertEquals(centerOf(site.title + " 账号").y, title.center.y, 1f)
        }
        ui.onNodeWithContentDescription("X 账号").performTouchInput { click() }
        val sheet = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "X 的账号"))
        sheet.assertIsDisplayed()
        ui.onNodeWithText("Adam Marsh").assertIsDisplayed()
        ui.onNodeWithText("@nora.wilder").assertIsDisplayed()
        ui.onNodeWithText("Nora Wilder").assert(SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription, "当前账号"))
        assertEquals(before, positions())
        val frame = sheet.fetchSemanticsNode().boundsInRoot
        assertTrue(frame.top > centerOf("X 账号").y)
        assertTrue(frame.bottom > centerOf("小红书 账号").y)
        ui.onRoot().performTouchInput { click(Offset(30f, center.y)) }
        sheet.assertDoesNotExist()
        ui.onNodeWithText("@nora.wilder").assertDoesNotExist()
        assertEquals(before, positions())
        ui.onNodeWithContentDescription("抖音 账号").performClick()
        val bottom = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "抖音 的账号"))
        assertTrue(bottom.fetchSemanticsNode().boundsInRoot.bottom < centerOf("抖音 账号").y)
        assertEquals(before, positions())
        ui.runOnIdle { assertTrue(browser.back()) }
        bottom.assertDoesNotExist()
        ui.onNodeWithContentDescription("小红书 账号").performClick()
        ui.onNodeWithText("暂无可显示的账号").assertIsDisplayed()
        ui.runOnIdle { assertTrue(browser.back()) }
        ui.onNodeWithContentDescription("从底栏移除 X").performClick()
        ui.onNodeWithContentDescription("X 账号").assertIsDisplayed()
        assertEquals(before, positions())
        ui.onNodeWithContentDescription("返回 Chuan 设置").performClick()
        ui.onNodeWithText("设置起始页").assertIsDisplayed()
        ui.runOnIdle {
            assertTrue(picker.switches.isEmpty())
            assertEquals(0, picker.reads)
            assertEquals(1, picker.directoryStops)
            assertEquals(0, pageTaps)
            assertTrue(covered)
        }
    }

    @Config(sdk = [35], qualifiers = "zh-rCN-w640dp-h260dp-land-notnight-xhdpi")
    @Test fun tapOutsideTheNarrowEditorClosesOnlyTheAccountLayer() {
        ui.runOnIdle {
            picker.directory = mapOf(Network.X to picker.ig)
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
        }
        openDockEditor()
        val row = ui.onNodeWithContentDescription("X 账号").performScrollTo()
        val before = row.fetchSemanticsNode().boundsInRoot
        val panel = ui.onNodeWithContentDescription("收起账号列表")
        for (onDimmer in listOf(false, true)) {
            row.performClick()
            panel.assertIsDisplayed()
            // Landscape margins and the strip above Settings both lie outside the editor.
            ui.onRoot().performTouchInput { click(if (onDimmer) Offset(center.x, 6f) else Offset(12f, center.y)) }
            panel.assertDoesNotExist()
            assertEquals(before, row.fetchSemanticsNode().boundsInRoot)
        }
        ui.runOnIdle { assertEquals(0, pageTaps) }
    }

    @Config(sdk = [35], qualifiers = "zh-rCN-w305dp-h535dp-port-night-xhdpi")
    @Test fun platformAccountsAreScrollableOnSmallScreensAndDoNotPushTheCatalogue() {
        ui.runOnIdle {
            picker.directory = mapOf(Network.DOUYIN to AccountList("8",
                (0..8).map { LocalAccount("$it", "本机用户 $it", "@user.$it") }))
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
        }
        openDockEditor()
        val row = ui.onNodeWithContentDescription("抖音 账号")
        row.performScrollTo().assertIsDisplayed()
        val origin = row.fetchSemanticsNode().boundsInRoot
        row.performClick()
        val menu = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "抖音 的账号"))
        menu.assertIsDisplayed()
        ui.onNodeWithText("本机用户 8").performScrollTo().assertIsDisplayed()
        assertEquals(origin, row.fetchSemanticsNode().boundsInRoot)
        ui.runOnIdle { assertTrue(browser.back()) }
        menu.assertDoesNotExist()
        assertEquals(origin, row.fetchSemanticsNode().boundsInRoot)
        ui.onNodeWithContentDescription("搜索平台").performClick().performTextInput("推特")
        ui.onNodeWithText("X").performClick()
        ui.onNodeWithContentDescription("X").assertIsSelected().assertIsDisplayed()
    }

    @Test fun platformSearchLocatesHiddenIconsWithoutChangingTheReaderOrTheDock() {
        ui.runOnIdle { carouselSamples = ui.activity.assets.carouselSamples() }
        openDockEditor()
        val field = ui.onNodeWithContentDescription("搜索平台").assertIsDisplayed().assertIsNotFocused()
        val bounds = field.fetchSemanticsNode().boundsInRoot
        val dock = ui.onNodeWithContentDescription("底栏预览").fetchSemanticsNode().boundsInRoot
        assertEquals(dock.center.x, bounds.center.x, 1f)
        assertTrue(bounds.top > centerOf("返回 Chuan 设置").y && bounds.bottom < dock.top)
        val icon = ui.onNodeWithContentDescription("微博（示例）")
        icon.assertDoesNotExist()
        field.performClick().performTextInput(" WeiBo ")
        ui.onNodeWithText("示例").assertIsDisplayed()
        ui.onNodeWithText("微博").performTouchInput { click() }
        icon.assertIsSelected()
        field.assertIsNotFocused()
        field.performClick().performTextInput("推特")
        field.performImeAction()
        ui.onNodeWithContentDescription("X").assertIsSelected()
        ui.runOnIdle {
            assertEquals(Network.entries.map { it.id }, browser.dockOrder)
            assertEquals(Network.INSTAGRAM, browser.startPage)
            assertEquals(listOf(Network.INSTAGRAM), visits)
            assertTrue(covered)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun platformSearchHandlesUnknownNamesDismissAndKeyboardCompletion() {
        openDockEditor()
        val field = ui.onNodeWithContentDescription("搜索平台")
        field.performClick().performTextInput("不存在的平台")
        ui.onNodeWithText("未找到匹配的平台").assertIsDisplayed()
        ui.runOnIdle { assertTrue(browser.back()) }
        field.assertIsNotFocused()
        ui.onNodeWithText("未找到匹配的平台").assertDoesNotExist()
        field.performClick().performTextInput("In")
        field.performKeyInput { pressKey(Key.Tab) }
        field.assert(hasText("Instagram"))
        field.performKeyInput { pressKey(Key.Escape) }
        field.assertIsNotFocused()
        field.performClick().performTextInput("RedNote")
        ui.onNodeWithText("小红书").assertIsDisplayed()
        ui.onRoot().performTouchInput { click(center) }
        field.assertIsNotFocused()
        ui.runOnIdle { assertTrue(browser.back()) }
        ui.onNodeWithText("设置起始页").assertIsDisplayed()
        field.assertDoesNotExist()
    }

    @Test fun platformSearchScrollsOverTheDockAboveTheKeyboard() {
        ui.runOnIdle { carouselSamples = ui.activity.assets.carouselSamples() }
        openDockEditor()
        val original = centerOf("底栏预览")
        val field = ui.onNodeWithContentDescription("搜索平台")
        field.performClick().performTextInput("t")
        val keyboardHeight = 910
        ui.runOnIdle {
            host.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, keyboardHeight))
                .setVisible(WindowInsets.Type.ime(), true).build())
        }
        val list = ui.onNodeWithContentDescription("平台搜索结果")
        val availableBottom = ui.onRoot().fetchSemanticsNode().boundsInRoot.bottom - keyboardHeight
        assertTrue(list.fetchSemanticsNode().boundsInRoot.bottom <= availableBottom)
        list.performScrollToNode(hasText("X"))
        ui.onNodeWithText("X").assertIsDisplayed().performClick()
        ui.runOnIdle { host.dispatchApplyWindowInsets(WindowInsets.Builder().build()) }
        ui.onNodeWithContentDescription("X").assertIsSelected()
        assertEquals(original, centerOf("底栏预览"))
    }

    @Test fun platformSearchLayersTrackRemovedPlatformsAndAllowDraggingAfterSelection() {
        openDockEditor()
        ui.onNodeWithContentDescription("从底栏移除 X").performClick()
        val field = ui.onNodeWithContentDescription("搜索平台")
        field.performClick()
        val addable = ui.onNodeWithContentDescription("可添加")
        addable.assertDoesNotExist()
        ui.mainClock.advanceTimeBy(2700)
        addable.assertIsDisplayed().performClick()
        ui.onNodeWithText("X").assertIsDisplayed()
        ui.onNodeWithText("Instagram").assertDoesNotExist()
        field.performImeAction()
        ui.onNodeWithContentDescription("X").assertIsSelected()
        ui.onNodeWithContentDescription("底栏中的 X").assertDoesNotExist()
        holdAndDrag(centerOf("X"), centerOf("底栏预览"))
        ui.onNodeWithContentDescription("底栏中的 X").assertIsDisplayed()
        field.performClick().performTextInput("Twitter")
        ui.onNodeWithText("已添加").assertIsDisplayed()
        ui.onNodeWithText("可添加").assertDoesNotExist()
    }

    @Test fun dockEditorDragDropAndMinusChangeOnlyShortcuts() {
        openDockEditor()
        val original = Network.entries.map { it.id }
        fun checkOrder(vararg ids: String) {
            ui.onNodeWithContentDescription("底栏预览").assertIsDisplayed()
            ui.runOnIdle {
                assertEquals(ids.toList(), browser.dockOrder)
                assertEquals(Network.INSTAGRAM, browser.page.network)
                assertEquals(Network.INSTAGRAM, browser.startPage)
                assertEquals(listOf(Network.INSTAGRAM), visits)
                assertTrue(actions.isEmpty())
                assertEquals(0, pageTaps)
            }
        }
        val start = centerOf("底栏中的 Instagram")
        val end = centerOf("底栏中的 抖音")
        val outside = start + Offset(0f, 416f)
        holdAndDrag(start, outside, abort = true)
        checkOrder(*original.toTypedArray())
        holdAndDrag(start, end, via = outside)
        checkOrder("x", "xhs", "dy", "ig")
        holdAndDrag(centerOf("底栏中的 Instagram"), outside)
        checkOrder("x", "xhs", "dy")
        holdAndDrag(centerOf("Instagram"), outside)
        checkOrder("x", "xhs", "dy")
        holdAndDrag(centerOf("Instagram"), start)
        checkOrder("ig", "x", "xhs", "dy")
        holdAndDrag(centerOf("X"), end)
        checkOrder("ig", "xhs", "dy", "x")
        ui.onNodeWithContentDescription("从底栏移除 Instagram").performTouchInput { click() }
        checkOrder("xhs", "dy", "x")
        ui.onNodeWithContentDescription("返回 Chuan 设置").performClick()
        ui.onNodeWithContentDescription("关闭设置").performClick()
        ui.runOnIdle { assertFalse(covered) }
        ui.onNodeWithContentDescription("Instagram").assertDoesNotExist()
        ui.onNodeWithContentDescription("小红书").assertIsNotSelected()
        assertTrue(centerOf("小红书").x < centerOf("X").x)
        ui.onNodeWithContentDescription("X").performClick().assertIsSelected()
        ui.runOnIdle { assertEquals(listOf(Network.INSTAGRAM, Network.X), visits) }
    }

    @Test fun dockEditorWorksWhenEmptyAndSamplesStayInTheEditor() {
        ui.runOnIdle { carouselSamples = ui.activity.assets.carouselSamples() }
        openDockEditor()
        for (network in Network.entries) {
            ui.onNodeWithContentDescription("从底栏移除 ${network.title}").performClick()
        }
        ui.onNodeWithText("拖到这里添加").assertIsDisplayed()
        ui.runOnIdle { assertTrue(browser.dockPlatforms.isEmpty()) }
        holdAndDrag(centerOf("Bluesky（示例）"), centerOf("底栏预览") - Offset(109f, 0f))
        ui.onNodeWithContentDescription("从底栏移除 Bluesky（示例）").assertIsDisplayed()
        ui.runOnIdle { assertTrue(browser.dockPlatforms.isEmpty()) }
        holdAndDrag(centerOf("X"), centerOf("底栏预览") + Offset(60f, 0f))
        ui.runOnIdle {
            assertEquals(listOf("sample-Bluesky", "x"), browser.dockOrder)
            assertEquals(listOf(Network.X), browser.dockPlatforms)
            assertEquals(Network.entries.toList(), browser.platforms)
            assertEquals(listOf(Network.INSTAGRAM), visits)
        }
    }

    @Test fun carouselHoldLiftsInPlaceAndToleratesSmallFingerMovements() {
        ui.runOnIdle { carouselSamples = ui.activity.assets.carouselSamples() }
        openDockEditor()
        for (label in listOf("小红书", "Threads（示例）")) {
            ui.onNodeWithContentDescription(label).performTouchInput { click() }.assertIsSelected()
        }
        val center = centerOf("Threads（示例）")
        val dp = with(ui.density) { 1.dp.toPx() }
        val original = ui.runOnIdle { browser.dockOrder }
        // Measure the artwork, not the unscaled hit area. Scan across the dark tile to skip its white mark.
        fun darkRows(image: Bitmap = captureWindow()): IntRange {
            val columns = (center.x - 12 * dp).toInt()..(center.x + 12 * dp).toInt()
            val rows = (center.y - 42 * dp).toInt()..(center.y + 42 * dp).toInt()
            val occupied = rows.filter { y -> columns.any { x -> Color.red(image.getPixel(x, y)) < 150 } }
            return occupied.first()..occupied.last()
        }
        // Just inside the top edge the tile should retain its original, solid colour.
        fun topColour(image: Bitmap, rows: IntRange) =
            image.getPixel(center.x.toInt(), rows.first + (2 * dp).toInt())
        val before = captureWindow()
        val resting = darkRows(before)
        val viewport = ui.onRoot()
        val grip = center + Offset(11 * dp, -10 * dp)
        ui.mainClock.autoAdvance = false
        try {
            viewport.performTouchInput { down(grip) }
            ui.mainClock.advanceTimeBy(1000)
            val pressed = captureWindow()
            val lifted = darkRows(pressed)
            assertEquals("Pickup must not paint over the icon", topColour(before, resting), topColour(pressed, lifted))
            assertTrue("The tile should grow gently", lifted.count().toFloat() / resting.count() in 1.05f..1.14f)
            assertTrue("An off-centre hold must not jump to the finger",
                abs((lifted.first + lifted.last) - (resting.first + resting.last)) <= 2 * dp)
            viewport.performTouchInput { moveTo(grip + Offset(dp, -2 * dp), delayMillis = 1000) }
            ui.mainClock.advanceTimeBy(300)
            assertEquals(lifted, darkRows())
            ui.onNodeWithContentDescription("从底栏移除 Instagram").assertIsDisplayed()
            viewport.performTouchInput { up() }
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.waitForIdle()
        assertEquals(resting, darkRows())
        ui.runOnIdle { assertEquals(original, browser.dockOrder) }
        ui.onNodeWithContentDescription("Threads（示例）").assertIsSelected()
    }

    @Test fun rotatedShortcutRefractsOnlyWhileHeldAndDropsTheVisiblePlatform() {
        val original = listOf("ig", "x", "dy", "sample-Threads")
        ui.runOnIdle {
            carouselSamples = ui.activity.assets.carouselSamples()
            browser.settings.updateDockOrder(original)
        }
        openDockEditor()
        for (label in listOf("小红书", "Threads（示例）")) {
            ui.onNodeWithContentDescription(label).performTouchInput { click() }.assertIsSelected()
        }
        val start = centerOf("Mastodon（示例）")
        val target = centerOf("底栏预览") + Offset(with(ui.density) { 104.dp.toPx() }, 0f)
        // Sample the magnified tile beyond its unscaled 24 dp half-width, away from the white mark.
        val sampleX = (target.x - with(ui.density) { 25.dp.toPx() }).toInt()
        val sampleY = (target.y - with(ui.density) { 12.dp.toPx() }).toInt()
        fun hasPurpleEdge(): Boolean {
            val pixel = captureWindow().getPixel(sampleX, sampleY)
            return Color.blue(pixel) - Color.red(pixel) > 90
        }
        val viewport = ui.onRoot()
        ui.mainClock.autoAdvance = false
        try {
            viewport.performTouchInput { down(start) }
            ui.mainClock.advanceTimeBy(650)
            viewport.performTouchInput { moveTo(target, delayMillis = 650) }
            // Let Android lay out the first drag frame before timing a stationary hold.
            ui.mainClock.advanceTimeByFrame()
            ui.waitForIdle()
            ui.mainClock.advanceTimeByFrame()
            assertTrue("The lens must appear as soon as the icon enters the dock", hasPurpleEdge())
            ui.mainClock.advanceTimeBy(5000)
            ui.runOnIdle { assertEquals(original, browser.dockOrder) }
            assertTrue("The lens must still magnify the held Mastodon tile", hasPurpleEdge())
            viewport.performTouchInput { up() }
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.runOnIdle { assertEquals(original + "sample-Mastodon", browser.dockOrder) }
        assertFalse("The resting dock must not retain the enlarged tile", hasPurpleEdge())
    }

    @Test fun dockEditorScrollsAlongTheEdgeAndKeepsUnpinnedContentAvailable() {
        ui.runOnIdle { carouselSamples = ui.activity.assets.carouselSamples() }
        openDockEditor()
        val ids = Network.entries.map { it.id } + carouselSamples.value.map { "sample-${it.label}" }
        ui.runOnIdle { browser.settings.updateDockOrder(ids) }
        val bar = ui.onNodeWithContentDescription("底栏预览").fetchSemanticsNode().boundsInRoot
        val first = centerOf("底栏中的 Instagram")
        val edge = Offset(bar.right - 12f, bar.center.y)
        val viewport = ui.onRoot()
        ui.mainClock.autoAdvance = false
        try {
            viewport.performTouchInput { down(first) }
            ui.mainClock.advanceTimeBy(650L)
            viewport.performTouchInput { moveTo(edge, delayMillis = 650L) }
            ui.mainClock.advanceTimeBy(1900L)
            ui.runOnIdle { assertEquals(ids, browser.dockOrder) }
            viewport.performTouchInput { up() }
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.onNodeWithContentDescription("从底栏移除 Instagram").assertIsDisplayed()
        ui.runOnIdle {
            assertEquals(ids.drop(1) + "ig", browser.dockOrder)
            assertEquals(listOf("x", "xhs", "dy", "ig"), browser.dockPlatforms.map { it.id })
            assertEquals(listOf(Network.INSTAGRAM), visits)
        }
        // Non-held horizontal movement scrolls an overflowing row instead of editing it.
        ui.onNodeWithContentDescription("底栏预览").performTouchInput {
            swipe(Offset(32f, centerY), Offset(width - 32f, centerY), 260)
        }
        ui.onNodeWithContentDescription("从底栏移除 X").assertIsDisplayed()
        ui.runOnIdle { assertEquals(ids.drop(1) + "ig", browser.dockOrder) }
    }

    @Test fun dockEditorNeverConfusesAShortTapOrSecondFingerWithRemoval() {
        openDockEditor()
        val start = centerOf("底栏中的 Instagram")
        val original = Network.entries.map { it.id }
        ui.onRoot().performTouchInput {
            click(start)
            down(0, start)
            advanceEventTime(650L)
            moveTo(0, start + Offset(0f, 230f))
            down(1, start)
            up(0)
            up(1)
        }
        ui.onNodeWithContentDescription("底栏预览").assertIsDisplayed()
        ui.runOnIdle {
            assertEquals(original, browser.dockOrder)
            assertNull(browser.settings.dockOrder)
        }
        ui.onRoot().performTouchInput { longClick(start) }
        ui.runOnIdle { assertNull(browser.settings.dockOrder) }
    }

    @Test fun dockEditorPersistsShortcutsSeparatelyFromStartPage() {
        val prefs = ui.activity.getSharedPreferences("chuan_appearance", 0)
        prefs.edit().clear().putString("dock_platforms_v1", "invalid").apply()
        val settings = ui.activity.loadAppSettings()
        assertNull(settings.dockOrder)
        settings.chooseStartPage(Network.X)
        settings.updateDockOrder(listOf("dy", "ig", "ig"))
        assertEquals(listOf("dy", "ig"), ui.activity.loadAppSettings().dockOrder)
        settings.updateDockOrder(emptyList())
        assertEquals(emptyList<String>(), ui.activity.loadAppSettings().dockOrder)
        assertEquals(Network.X, ui.activity.loadAppSettings().startPage)
    }

    @Test fun platformPreviewMirrorsTheReaderAndLeavesUnheldSwipesToTheSheet() {
        ui.onNodeWithContentDescription("X").performClick()
        ui.onNodeWithContentDescription("打开设置").performClick()
        ui.onNodeWithText("平台管理").performClick()
        val preview = ui.onNodeWithContentDescription("底栏预览")
        val selected = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "当前平台 X")
        preview.assertIsDisplayed().assertHasNoClickAction().assert(selected)
            .assertWidthIsEqualTo(214.dp).assertHeightIsEqualTo(48.dp)
        val dock = preview.fetchSemanticsNode().boundsInRoot
        val ring = ui.onNodeWithContentDescription("支持的平台").fetchSemanticsNode().boundsInRoot
        assertTrue(dock.bottom <= ring.top)
        assertEquals(ring.center.x, dock.center.x, 1f)
        preview.performTouchInput {
            click(Offset(width * .125f, centerY))
            swipe(Offset(width * .85f, centerY), Offset(width * .2f, centerY), durationMillis = 350)
        }
        ui.onNodeWithContentDescription("Instagram").assertIsSelected()
        ui.onNodeWithContentDescription("小红书").performTouchInput { click() }.assertIsSelected()
        preview.assert(selected)
        ui.runOnIdle {
            assertEquals(Network.X, browser.page.network)
            assertEquals(Network.INSTAGRAM, browser.startPage)
            assertEquals(listOf(Network.INSTAGRAM, Network.X), visits)
            assertTrue(actions.isEmpty())
            assertEquals(0, pageTaps)
        }
        preview.performTouchInput { swipe(center, center + Offset(0f, 380f), durationMillis = 360) }
        preview.assertDoesNotExist()
        ui.onNodeWithContentDescription("打开设置").assertIsDisplayed().assertHasClickAction()
    }

    @Test fun debugCarouselCanReachTwelveMarksWithoutRegisteringSamplePlatforms() {
        ui.runOnIdle {
            carouselSamples = ui.activity.assets.carouselSamples()
            assertFalse(carouselSamples.isInitialized())
        }
        ui.onNodeWithContentDescription("打开设置").performClick()
        ui.onNodeWithText("平台管理").performClick()
        val arc = ui.onNodeWithContentDescription("平台图标预览").assertIsDisplayed()
        val dock = ui.onNodeWithContentDescription("底栏预览")
        val icons = Network.entries.map { it.title } + carouselSamples.value.map { "${it.label}（示例）" }
        assertEquals(12, icons.distinct().size)
        // At rest five icons and two faded edge hints are visible. Also count Back, search, account triggers and the four minus buttons.
        ui.onAllNodes(hasClickAction()).assertCountEquals(9 + 2 * Network.entries.size)
        ui.onNodeWithContentDescription("微博（示例）").assertDoesNotExist()
        val front = ui.onNodeWithContentDescription("Instagram").assertIsSelected()
        val widthFraction = front.fetchSemanticsNode().boundsInRoot.width / arc.fetchSemanticsNode().boundsInRoot.width
        assertTrue(widthFraction in 0.13f..0.14f)
        ui.mainClock.advanceTimeBy(10_000)
        front.assertIsSelected()
        // Cross the wrap point, then tap each visible next icon including the mock marks.
        ui.onNodeWithContentDescription(icons.last()).performTouchInput { click() }.assertIsSelected()
        for (label in icons) {
            ui.onNodeWithContentDescription(label).performTouchInput { click() }.assertIsSelected()
            dock.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "当前平台 Instagram"))
            ui.onAllNodes(hasClickAction()).assertCountEquals(9 + 2 * Network.entries.size)
        }
        // Hit a faded edge item using its actual screen coordinates.
        ui.onNodeWithContentDescription("小红书").performTouchInput { click() }.assertIsSelected()
        arc.performTouchInput {
            val dx = Offset(width * .19f, 0f)
            swipe(center + dx, center - dx, durationMillis = 580)
        }
        ui.onNodeWithContentDescription("Threads（示例）").assertIsSelected()
        front.assertDoesNotExist()
        ui.onNodeWithContentDescription("微博（示例）").performTouchInput { click() }.assertIsSelected()
        ui.onNodeWithContentDescription("返回 Chuan 设置").performClick()
        ui.onNodeWithText("设置起始页").assert(hasText("Instagram")).performClick()
        ui.onAllNodes(hasClickAction()).assertCountEquals(Network.entries.size)
        ui.runOnIdle {
            assertEquals(Network.entries.toList(), browser.platforms)
            assertEquals(Network.INSTAGRAM, browser.startPage)
            assertEquals(listOf(Network.INSTAGRAM), visits)
            assertTrue(actions.isEmpty())
            assertEquals(0, pageTaps)
        }
    }

    @Test fun platformCarouselShowsEachIconOnceAndOnlyRotatesOnInput() {
        ui.onNodeWithContentDescription("打开设置").performClick()
        ui.onNodeWithText("平台管理").performClick()
        val ring = ui.onNodeWithContentDescription("支持的平台").assertIsDisplayed()
        val icons = Network.entries.map { ui.onNodeWithContentDescription(it.title).assertIsDisplayed() }
        val first = icons.first().assertIsSelected()
        val initial = icons.map { it.fetchSemanticsNode().boundsInRoot }
        assertTrue(initial[3].center.x < initial[0].center.x && initial[0].center.x < initial[1].center.x)
        assertTrue(initial[0].center.y > initial[2].center.y && initial[0].width > initial[2].width)
        ui.mainClock.advanceTimeBy(16_000)
        assertEquals(initial, icons.map { it.fetchSemanticsNode().boundsInRoot })
        icons[1].performTouchInput { click() }.assertIsSelected()
        first.assertIsNotSelected()
        // A left swipe brings the next icon to the front, even if it starts over a button.
        ring.performTouchInput {
            val dx = Offset(width * .086f, 0f)
            swipe(center + dx, center - dx, durationMillis = 420)
        }
        icons[2].assertIsSelected()
        ring.performTouchInput {
            down(center)
            moveBy(Offset(width * .33f, 0f))
            cancel()
        }
        icons[2].assertIsSelected()
        // A rear icon remains reachable through the visible part of the ring.
        first.performTouchInput { click() }.assertIsSelected()
        ring.performTouchInput {
            val dx = Offset(width * .086f, 0f)
            swipe(center - dx, center + dx, durationMillis = 420)
        }
        icons.last().assertIsSelected()
        ui.onNodeWithContentDescription("返回 Chuan 设置").performClick()
        ui.onNodeWithText("设置起始页").assert(hasText("Instagram"))
        ui.runOnIdle {
            assertTrue(covered)
            assertEquals(Network.INSTAGRAM, browser.page.network)
            assertEquals(listOf(Network.INSTAGRAM), visits)
            assertTrue(actions.isEmpty())
            assertEquals(0, pageTaps)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun platformCarouselHandlesKeyboardAndLetsTheSheetOwnDownwardDrags() {
        ui.onNodeWithContentDescription("打开设置").performClick()
        ui.onNodeWithText("平台管理").performClick()
        ui.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        val ig = ui.onNodeWithContentDescription("Instagram")
        ig.performSemanticsAction(SemanticsActions.RequestFocus).assertIsFocused()
        ig.performKeyInput { pressKey(Key.DirectionLeft) }
        ui.onNodeWithContentDescription("抖音").assertIsSelected()
        ig.performKeyInput { pressKey(Key.DirectionRight) }
        ig.assertIsSelected()
        ig.performKeyInput { pressKey(Key.MoveEnd) }
        ui.onNodeWithContentDescription("抖音").assertIsSelected()
        ig.performKeyInput { pressKey(Key.MoveHome) }
        ig.assertIsSelected()
        ig.performTouchInput { swipe(center, center + Offset(4f, 380f), durationMillis = 350) }
        ui.onNodeWithContentDescription("支持的平台").assertDoesNotExist()
        ui.onNodeWithContentDescription("打开设置").assertIsDisplayed().assertHasClickAction()
        ui.runOnIdle {
            assertFalse(covered)
            assertEquals(listOf(Network.INSTAGRAM), visits)
            assertEquals(0, pageTaps)
        }
    }

    @Test fun platformManagementPreservesExistingAppearanceAndHorizontalSwitching() {
        ui.runOnIdle {
            // Stored by an older version. Opening settings must not reset the reader.
            ui.activity.getSharedPreferences("chuan_appearance", 0).edit()
                .putInt("sidebar_opacity", 64).putBoolean("movable_dock", true).apply()
            rendered = BrowserController(session, null, ui.activity.lifecycleScope, {},
                settings = ui.activity.loadAppSettings())
            browser.start()
        }
        val open = ui.onNodeWithContentDescription("打开设置")
        open.performClick()
        ui.onNodeWithText("64%").assertDoesNotExist()
        ui.onNodeWithText("平台管理").performClick()
        ui.runOnIdle {
            assertTrue(browser.back())
            assertEquals(64, ui.activity.getSharedPreferences("chuan_appearance", 0).getInt("sidebar_opacity", -1))
            assertTrue(browser.back())
            assertFalse(covered)
        }
        val first = ui.onNodeWithContentDescription("Instagram")
        val initial = first.fetchSemanticsNode().boundsInRoot
        first.performTouchInput { swipe(center, center - Offset(0f, height * 3f), durationMillis = 350) }
        assertEquals(initial, first.fetchSemanticsNode().boundsInRoot)
        first.assertIsSelected()
        first.performTouchInput { swipe(center, center + Offset(width.toFloat(), 0f), durationMillis = 350) }
        ui.onNodeWithContentDescription("X").assertIsSelected()
        open.performClick()
        ui.onNodeWithText("平台管理").assertIsDisplayed()
        ui.onNodeWithContentDescription("侧边栏不透明度").assertDoesNotExist()
        ui.onNodeWithText("允许上下拖动底栏").assertDoesNotExist()
        ui.runOnIdle { assertTrue(actions.isEmpty()); assertEquals(0, pageTaps) }
    }

    @Test fun floatingBarLeavesTheFullViewportTappableOutsideItsBounds() {
        val web = ui.onNodeWithTag("website")
        val page = web.fetchSemanticsNode().boundsInRoot
        assertEquals(ui.onRoot().fetchSemanticsNode().boundsInRoot, page)
        val ig = ui.onNodeWithContentDescription("Instagram")
        val x = ui.onNodeWithContentDescription("X")
        ui.onNodeWithContentDescription("功能菜单").assertDoesNotExist()
        ui.onNodeWithText("本机收藏").assertDoesNotExist()
        ui.onAllNodes(hasClickAction()).assertCountEquals(5)
        val first = ig.fetchSemanticsNode().boundsInRoot
        val red = ui.onNodeWithContentDescription("小红书").fetchSemanticsNode().boundsInRoot
        val last = ui.onNodeWithContentDescription("抖音").fetchSemanticsNode().boundsInRoot
        assertEquals(page.center.x, x.fetchSemanticsNode().boundsInRoot.right, 1f)
        assertEquals(page.center.x, red.left, 1f)
        assertEquals(page.center.x, (first.left + last.right) / 2, 1f)
        assertTrue(first.left > page.width * .1f && last.right < page.width * .9f)
        ig.assertWidthIsEqualTo(52.dp)
        x.assertWidthIsEqualTo(52.dp)
        ig.assertHeightIsEqualTo(48.dp).assertWidthIsAtLeast(48.dp)
        x.assertHeightIsEqualTo(48.dp).assertWidthIsAtLeast(48.dp)
        web.performTouchInput {
            click(Offset(width * .1f, first.center.y))
            click(Offset(centerX, height - 6f))
        }
        ui.runOnIdle { assertEquals(2, pageTaps) }
    }

    @Config(sdk = [35], qualifiers = "zh-rCN-w640dp-h260dp-land-night-xhdpi")
    @Test fun fixedDockStaysCentredAboveNavigationBarForEveryShortcutCount() {
        ui.runOnIdle {
            rendered = BrowserController(session, null, ui.activity.lifecycleScope, {})
            browser.start()
            host.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 54)).build())
        }
        val root = ui.onRoot().fetchSemanticsNode().boundsInRoot
        for (count in 1..Network.entries.size) {
            val sites = Network.entries.take(count)
            ui.runOnIdle { browser.settings.updateDockOrder(sites.map { it.id }) }
            val first = ui.onNodeWithContentDescription(sites.first().title)
            val left = first.fetchSemanticsNode().boundsInRoot
            val right = ui.onNodeWithContentDescription(sites.last().title).fetchSemanticsNode().boundsInRoot
            assertEquals(root.center.x, (left.left + right.right) / 2, 1f)
            assertEquals(root.bottom - 54f - with(ui.density) { 20.dp.toPx() }, left.bottom, 1f)
            first.performTouchInput {
                down(center)
                moveBy(Offset(0f, -height * .4f))
                moveTo(center)
                up()
            }
            assertEquals(left, first.fetchSemanticsNode().boundsInRoot)
            ui.runOnIdle { assertNull(browser.panel); assertTrue(actions.isEmpty()); assertEquals(0, pageTaps) }
        }
    }

    @Test fun verticalSwipesCannotMoveDockOrActivateTabsEvenAfterReturningToTheStart() {
        val x = ui.onNodeWithContentDescription("X")
        val web = ui.onNodeWithTag("website")
        val original = web.fetchSemanticsNode().boundsInRoot
        val start = x.fetchSemanticsNode().boundsInRoot
        x.performTouchInput {
            down(center)
            moveBy(Offset(0f, -3f * height), delayMillis = 100)
        }
        assertEquals(start, x.fetchSemanticsNode().boundsInRoot)
        x.performTouchInput {
            moveTo(center)
            up()
        }
        x.performTouchInput { swipe(center, center + Offset(0f, height * .35f), durationMillis = 180) }
        x.performTouchInput {
            down(center)
            moveBy(Offset(0f, -height * .4f))
            moveBy(Offset(width.toFloat(), 0f))
            up()
        }
        assertEquals(start, x.fetchSemanticsNode().boundsInRoot)
        assertEquals(original, web.fetchSemanticsNode().boundsInRoot)
        ui.onNodeWithContentDescription("Instagram").assertIsSelected()
        ui.runOnIdle { assertEquals(listOf(Network.INSTAGRAM), visits) }
        x.performClick().assertIsSelected()
        assertEquals(start, x.fetchSemanticsNode().boundsInRoot)
        openMenu()
        ui.onNodeWithText("本机收藏").assertIsDisplayed()
        ui.runOnIdle {
            assertEquals(listOf(Network.INSTAGRAM, Network.X), visits)
            assertTrue(actions.isEmpty())
            assertEquals(0, pageTaps)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun switchingViaKeyboardUpdatesSelection() {
        ui.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        val ig = ui.onNodeWithContentDescription("Instagram")
        val x = ui.onNodeWithContentDescription("X")
        ig.performSemanticsAction(SemanticsActions.RequestFocus).assertIsFocused()
        ig.performKeyInput { pressKey(Key.DirectionRight) }
        x.assertIsSelected()
        x.performSemanticsAction(SemanticsActions.RequestFocus).assertIsFocused()
        x.performKeyInput { pressKey(Key.MoveEnd) }
        val dy = ui.onNodeWithContentDescription("抖音")
        dy.assertIsSelected().performSemanticsAction(SemanticsActions.RequestFocus).assertIsFocused()
        dy.performKeyInput { pressKey(Key.MoveHome) }
        ig.assertIsSelected()
        ui.runOnIdle { assertTrue(actions.isEmpty()) }
    }

    @Test fun startupSwitchReselectAndDrag() {
        ui.onNodeWithText("全部").assertDoesNotExist()
        ui.onNodeWithText("首页").assertDoesNotExist()
        ui.onNodeWithContentDescription("Instagram").assertIsSelected()
        ui.onNodeWithContentDescription("X").performClick().assertIsSelected()
        ui.onNodeWithContentDescription("X").performClick()
        ui.onNodeWithContentDescription("X").performTouchInput {
            swipe(center, Offset(-width * .6f, centerY), durationMillis = 360)
        }
        ui.onNodeWithContentDescription("Instagram").assertIsSelected()
        ui.runOnIdle {
            assertEquals(listOf(Network.INSTAGRAM, Network.X, Network.INSTAGRAM), visits)
            assertEquals(listOf(Navigation.HOME), actions)
        }
    }

    @Test fun dragToFourthTabThenReselectOpensDouyinHome() {
        val dy = ui.onNodeWithContentDescription("抖音")
        dy.assertWidthIsEqualTo(52.dp).assertHeightIsEqualTo(48.dp)
        ui.onNodeWithContentDescription("Instagram").performTouchInput {
            swipe(center, center + Offset(width * 3f, 0f), durationMillis = 360)
        }
        dy.assertIsSelected().performClick()
        ui.runOnIdle {
            assertEquals(listOf(Network.INSTAGRAM, Network.DOUYIN), visits)
            assertEquals(listOf(Navigation.HOME), actions)
        }
    }

    @Test fun thirdTabCanBeDraggedToReselectedAndResetIndependently() {
        val red = ui.onNodeWithContentDescription("小红书")
        red.assertWidthIsEqualTo(52.dp).assertHeightIsEqualTo(48.dp)
        val initial = red.fetchSemanticsNode().boundsInRoot
        ui.onNodeWithContentDescription("Instagram").performTouchInput {
            swipe(center, center + Offset(width * 2f, 0f), durationMillis = 360)
        }
        red.assertIsSelected().performClick()
        assertEquals(initial, red.fetchSemanticsNode().boundsInRoot)
        openMenu()
        ui.onNodeWithText("重置本站登录").performClick()
        ui.onNodeWithText("重置 小红书 登录？").assertIsDisplayed()
        ui.onNodeWithText("确认重置").performClick()
        ui.runOnIdle {
            assertEquals(1, resets)
            assertEquals(listOf(Network.INSTAGRAM, Network.XIAOHONGSHU, Network.XIAOHONGSHU), visits)
            assertEquals(listOf(Navigation.HOME), actions)
        }
        ui.onNodeWithContentDescription("Instagram").performClick()
        assertEquals(initial, red.fetchSemanticsNode().boundsInRoot)
    }

    @Test fun savedSheetAndLinkImport() {
        openMenu()
        ui.onNodeWithText("收藏当前帖子").assertIsNotEnabled()
        ui.onNodeWithText("本机收藏").performClick()
        ui.onNodeWithText("导入链接").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("https://x.com/User/status/123?ref=private")
        ui.onNodeWithText("https://x.com/user/status/123").assertExists()
        ui.runOnIdle { assertTrue(covered) }
        ui.onNodeWithText("保存到收藏").performScrollTo().performClick()
        ui.onNodeWithText("本机收藏").assertExists()
        ui.runOnIdle {
            assertEquals("https://x.com/user/status/123", entries.values.single().link.url)
            assertEquals(listOf(Network.INSTAGRAM), visits)
        }
        ui.onNodeWithContentDescription("关闭").performClick()
        ui.runOnIdle { assertFalse(covered) }
    }

    @Test fun resetRequiresConfirmationAndRetryDoesNotReplaceTheTabBar() {
        openMenu()
        ui.onNodeWithText("重置本站登录").performClick()
        ui.onNodeWithText("取消").performClick()
        ui.runOnIdle {
            assertEquals(0, resets)
            browser.receive(PageState(Network.INSTAGRAM, progress = 100, error = "网页载入失败"))
        }
        ui.onNodeWithText("重试").assertIsDisplayed().performClick()
        ui.onNodeWithContentDescription("X").assertIsDisplayed().performClick()
        ui.runOnIdle {
            assertEquals(Navigation.RELOAD, actions.single())
            assertEquals(Network.X, visits.last())
        }
    }

    @Test fun emptyResponseOffersAnExplicitHandoffAndKeepsSiteSwitchingAvailable() {
        ui.runOnIdle { browser.receive(PageState(Network.X, error = "inactive")) }
        ui.onNodeWithText("inactive").assertDoesNotExist()
        ui.onNodeWithContentDescription("X").performClick()
        ui.runOnIdle { browser.receive(PageState(Network.X, progress = 100, error = "X 拒绝了本次访问（403）")) }
        ui.onNodeWithText("X 拒绝了本次访问（403）").assertIsDisplayed()
        ui.onNodeWithText("外部打开").performClick()
        ui.runOnIdle { assertEquals(listOf(Navigation.OPEN_EXTERNAL), actions) }
        ui.onNodeWithContentDescription("Instagram").performClick().assertIsSelected()
        ui.onNodeWithText("重试").assertDoesNotExist()
    }
}
