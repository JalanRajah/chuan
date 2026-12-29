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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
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
        val sidebarReads = mutableListOf<(SidebarProfile) -> Unit>()
        override fun readSidebarProfile(network: Network, update: (SidebarProfile) -> Unit) {
            assertEquals(Network.X, network)
            sidebarReads += update
        }
        override fun readAccounts(network: Network, update: (AccountList) -> Unit) {
            reads++
            update(if (network == Network.INSTAGRAM) ig else x)
        }
        override fun switchAccount(network: Network, id: String?) {
            switches += id
            if (network == Network.X) x = x.copy(active = id ?: "new")
            else ig = ig.copy(active = id ?: "new")
        }
        override fun saveCurrent(network: Network, nickname: String): AccountList {
            x = x.copy(saved = listOf(LocalAccount(x.active, nickname)))
            return x
        }
    }

    @Test fun selectedTabOnlyOffersItsOwnAccountsAndDoesNotRefreshOnRelease() {
        ui.runOnIdle {
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
        }
        val ig = ui.onNodeWithContentDescription("Instagram")
        val x = ui.onNodeWithContentDescription("X")
        x.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnLongClick))
        val anchor = ig.fetchSemanticsNode().boundsInRoot
        ig.performTouchInput { longClick() }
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
        ig.performTouchInput { longClick() }
        ui.onNodeWithText("Priya").assertIsSelected().performClick()
        ui.runOnIdle { assertTrue(actions.isEmpty()); assertEquals(1, picker.switches.size) }
        x.performClick().performTouchInput { longClick() }
        ui.onNodeWithText("Adam").assertDoesNotExist()
        ui.onNodeWithText("保存当前账号").performClick()
        ui.onNodeWithText("保存").assertIsNotEnabled()
        ui.onNode(hasSetTextAction()).performTextInput("My local X")
        ui.onNodeWithText("保存").performClick()
        ui.onNodeWithText("My local X").assertIsSelected()
        ui.runOnIdle { assertTrue(browser.back()); assertFalse(covered) }
        ui.onNodeWithText("My local X").assertDoesNotExist()
        x.performClick()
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
        ui.onNodeWithContentDescription("Instagram").performTouchInput { longClick() }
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
        ig.performTouchInput { longClick() }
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

    @Test fun outsideTapDismissesWithoutReachingWebsiteAndMovedDockCanOpenPicker() {
        ui.runOnIdle {
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
        }
        val tab = ui.onNodeWithContentDescription("Instagram")
        tab.performTouchInput { swipe(center, Offset(centerX, -1900f), durationMillis = 370) }
        tab.performTouchInput { longClick() }
        ui.onNodeWithText("Adam").assertIsDisplayed()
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

    @Test fun fullHeightSidebarFadesToTheUnchangedPage() {
        ui.runOnIdle {
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
            browser.receive(PageState(Network.INSTAGRAM, layout = PageLayout.VIDEO))
            // Equally sharp edges in the frosted area, the fade and the exposed part of the video.
            val pixels = IntArray(10) { if (it % 2 == 0) Color.BLACK else Color.WHITE }
            val stripe = Bitmap.createBitmap(pixels, 10, 1, Bitmap.Config.ARGB_8888)
            site.background = BitmapDrawable(site.resources, stripe).apply { isFilterBitmap = false }
            host.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 100, 0, 0))
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 48))
                .build())
        }
        val before = captureWindow()
        ui.onNodeWithContentDescription("打开侧边栏").performClick()
        val pane = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "侧边栏"))
        val bounds = pane.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val root = ui.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(root.left, bounds.left, 1f)
        assertEquals(root.top, bounds.top, 1f)
        assertEquals(root.bottom, bounds.bottom, 1f)
        assertEquals(root.width * .73f, bounds.width, 1f)

        val after = captureWindow()
        fun contrast(image: Bitmap, edge: Int, y: Int = image.height / 2, distance: Int = 2): Int {
            val x = image.width * edge / 10
            return abs(Color.red(image.getPixel(x + distance, y)) - Color.red(image.getPixel(x - distance, y)))
        }
        val levels = listOf(3, 5, 6, 7).map { contrast(after, it) }
        assertTrue("Source edge must be sharp", contrast(before, 3) > 220)
        assertTrue("Translucent frost softens fine detail: $levels", levels.first() in 15..85)
        assertTrue("Large shapes retain their colours", contrast(after, 3, distance = 30) > 175)
        assertTrue("Detail returns gradually: $levels", levels.zipWithNext().all { (a, b) -> b > a + 15 })
        assertTrue("The edge is nearly clear: $levels", levels.last() > 230)
        for (y in listOf(16, after.height - 16)) {
            assertTrue("Frost reaches behind system bars", contrast(after, 3, y) < contrast(before, 3, y) / 2)
        }
        for (x in listOf(after.width * 9 / 10 - 6, after.width * 9 / 10 + 6)) {
            assertEquals(before.getPixel(x, before.height / 2), after.getPixel(x, after.height / 2))
        }

        pane.performTouchInput { click() }
        pane.assertIsDisplayed()
        ui.runOnIdle {
            assertTrue(covered)
            assertEquals(0, pageTaps)
            assertTrue(browser.back())
        }
        pane.assertDoesNotExist()
        ui.runOnIdle { assertFalse(covered) }
    }

    @Config(sdk = [28], qualifiers = "zh-rCN-w720dp-h360dp-land-night-xhdpi")
    @Test fun legacySidebarKeepsTheBackdropVisibleAndLeavesSpaceToDismissInLandscape() {
        ui.runOnIdle { site.setBackgroundColor(Color.WHITE) }
        ui.onNodeWithContentDescription("打开侧边栏").performClick()
        val pane = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "侧边栏"))
        val bounds = pane.assertWidthIsEqualTo(360.dp).fetchSemanticsNode().boundsInRoot
        val image = ui.runOnIdle { host.drawToBitmap() }
        val y = bounds.center.y.toInt()
        val face = Color.red(image.getPixel(bounds.center.x.toInt(), y))
        val fade = Color.red(image.getPixel((bounds.width * .76f).toInt(), y))
        assertTrue("Light translucent fallback: $face", face in 201..236)
        assertTrue("Legacy tint also fades: $face, $fade", fade in (face + 5)..251)
        assertEquals(Color.WHITE, image.getPixel(image.width * 3 / 4, y))
        ui.onRoot().performTouchInput { click(Offset(width * .75f, centerY)) }
        pane.assertDoesNotExist()
    }

    @Test fun xSidebarShowsCurrentAvatarAndCountsWithoutLoadingAccountManagement() {
        val photo = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.MAGENTA)
        }.asImageBitmap()
        ui.runOnIdle {
            site.setBackgroundColor(Color.rgb(28, 42, 54))
            picker.x = AccountList("x1", listOf(LocalAccount("x1", "Lin", avatar = photo), LocalAccount("x2", "Mo")))
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
            browser.select(Network.X)
            host.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 96, 0, 0)).build())
        }
        val open = ui.onNodeWithContentDescription("打开侧边栏")
        val avatar = ui.onNodeWithContentDescription("当前 X 账号头像")
        val manage = ui.onNodeWithText("账号管理")
        open.performClick()
        val bounds = avatar.assertIsDisplayed().assertWidthIsEqualTo(48.dp).fetchSemanticsNode().boundsInRoot
        val row = manage.assertIsDisplayed().assertHeightIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.top >= 96 && bounds.left < bounds.width && bounds.bottom < row.top)
        ui.onNodeWithText("Lin").assertDoesNotExist()
        ui.onNodeWithText("— 正在关注").assertIsDisplayed()
        ui.onNodeWithText("— 关注者").assertIsDisplayed()
        ui.runOnIdle {
            assertTrue(covered)
            assertEquals(0, picker.reads)
            picker.sidebarReads.single()(SidebarProfile(photo, "20", "737"))
        }
        val following = ui.onNodeWithText("20 正在关注").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val followers = ui.onNodeWithText("737 关注者").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(bounds.left, following.left, 1f)
        assertEquals(following.top, followers.top, 1f)
        assertTrue(following.right < followers.left && bounds.bottom < following.top && followers.bottom < row.top)
        val snapshot = captureWindow()
        assertEquals(Color.MAGENTA, snapshot.getPixel(bounds.center.x.toInt(), bounds.center.y.toInt()))
        // An X post can switch from a dark image to white paper under the same glass.
        ui.runOnIdle { site.setBackgroundColor(Color.WHITE) }
        val paper = captureWindow()
        for (count in listOf(following, followers)) {
            val xs = count.left.toInt() until count.right.toInt()
            val ys = count.top.toInt() until count.bottom.toInt()
            assertTrue("Light ink over a dark photo", ys.any { y ->
                xs.any { x -> Color.red(snapshot.getPixel(x, y)) > 210 }
            })
            assertTrue("Dark ink over a white post", ys.any { y ->
                xs.any { x -> Color.red(paper.getPixel(x, y)) < 45 }
            })
        }
        // The padding between the row edge and the icon should look exactly like the glass beside it.
        val y = row.center.y.toInt()
        val outside = Color.red(snapshot.getPixel((row.left / 2).toInt(), y))
        val inside = Color.red(snapshot.getPixel((row.left + row.height / 6).toInt(), y))
        assertTrue("Unexpected button background: $outside -> $inside", abs(inside - outside) <= 4)
        manage.performTouchInput { click() }
        ui.onNodeWithText("Adam").assertDoesNotExist()
        ui.onNodeWithText("Lin").assertIsSelected()
        ui.onNodeWithText("添加账号").assertIsDisplayed()
        ui.runOnIdle { assertTrue(covered); assertEquals(1, picker.reads) }
        ui.onNodeWithText("Mo").performClick()
        ui.runOnIdle { assertFalse(covered); assertEquals("x2", picker.x.active) }
        open.performClick()
        ui.runOnIdle {
            picker.sidebarReads.first()(SidebarProfile(photo, "20", "737"))
            assertEquals(SidebarProfile(), (browser.panel as Panel.Sidebar).profile)
            picker.sidebarReads.last()(SidebarProfile(following = "0"))
        }
        avatar.assertIsDisplayed()
        ui.onNodeWithText("0 正在关注").assertIsDisplayed()
        ui.onNodeWithText("— 关注者").assertIsDisplayed()
        ui.onNodeWithText("737 关注者").assertDoesNotExist()
        manage.performClick()
        ui.onNodeWithText("Mo").assertIsSelected()
        ui.runOnIdle { assertTrue(browser.back()); assertFalse(covered); assertEquals(0, pageTaps) }
    }

    @Config(sdk = [35], qualifiers = "zh-rCN-w320dp-h640dp-port-xhdpi")
    @Test fun xSidebarWrapsLongCountsWithoutCoveringAccountManagement() {
        ui.runOnIdle {
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
            browser.select(Network.X)
        }
        ui.onNodeWithContentDescription("打开侧边栏").performClick()
        ui.runOnIdle {
            picker.sidebarReads.single()(SidebarProfile(following = "12,345,678", followers = "123,456,789"))
        }
        val first = ui.onNodeWithText("12,345,678 正在关注").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val second = ui.onNodeWithText("123,456,789 关注者").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val button = ui.onNodeWithText("账号管理").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(first.bottom <= second.top && second.bottom < button.top)
        assertEquals(first.left, second.left, 1f)
        assertEquals(first.height, second.height, 1f)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun sidebarDismissesWithoutOpeningTheAccountListOrTouchingThePage() {
        ui.runOnIdle {
            visits.clear()
            rendered = BrowserController(picker, null, ui.activity.lifecycleScope, { fail(it) })
            browser.start()
        }
        val open = ui.onNodeWithContentDescription("打开侧边栏")
        val pane = ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "侧边栏"))
        val siteBounds = ui.onNodeWithTag("website").fetchSemanticsNode().boundsInRoot
        val dock = ui.onNodeWithContentDescription("Instagram")
        dock.performTouchInput { swipe(center, Offset(centerX, -420f), durationMillis = 370) }
        val dockBounds = dock.fetchSemanticsNode().boundsInRoot
        val button = open.assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp).fetchSemanticsNode().boundsInRoot
        assertTrue(button.right < siteBounds.width / 4 && button.bottom < siteBounds.height / 4)
        open.performTouchInput { click() }
        pane.assertIsDisplayed().assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
        ui.onNodeWithText("账号管理").assertDoesNotExist()
        ui.onNodeWithContentDescription("当前 X 账号头像").assertDoesNotExist()
        ui.onNodeWithText("正在关注", substring = true).assertDoesNotExist()
        ui.onNodeWithText("关注者", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Adam").assertDoesNotExist()
        ui.onNodeWithText("@adam").assertDoesNotExist()
        ui.onNodeWithText("应用").assertDoesNotExist()
        ui.onNodeWithContentDescription("关闭侧边栏").assertDoesNotExist()
        ui.onNodeWithContentDescription("Instagram").assertDoesNotExist()
        ui.runOnIdle { assertTrue(covered) }
        ui.onRoot().performTouchInput { click(Offset(width * .90f, centerY)) }
        pane.assertDoesNotExist()
        ui.runOnIdle { assertFalse(covered); assertEquals(0, pageTaps) }
        assertEquals(siteBounds, ui.onNodeWithTag("website").fetchSemanticsNode().boundsInRoot)
        assertEquals(dockBounds, dock.fetchSemanticsNode().boundsInRoot)
        ui.onNodeWithContentDescription("X").performClick()
        open.performClick()
        pane.assertIsDisplayed()
        ui.onNodeWithText("x.com").assertDoesNotExist()
        pane.performKeyInput { pressKey(Key.Escape) }
        pane.assertDoesNotExist()
        open.performClick()
        pane.performSemanticsAction(SemanticsActions.Dismiss)
        pane.assertDoesNotExist()
        ui.onNodeWithContentDescription("X").assertIsSelected()
        ui.runOnIdle {
            assertEquals(0, picker.reads)
            assertEquals(listOf(Network.INSTAGRAM, Network.X), visits)
            assertTrue(actions.isEmpty())
            assertFalse(covered)
        }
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

    @Test fun verticalDragMovesOnlyTheBarAndKeepsTheNewPositionAcrossTabs() {
        val x = ui.onNodeWithContentDescription("X")
        val web = ui.onNodeWithTag("website")
        val original = web.fetchSemanticsNode().boundsInRoot
        val start = x.fetchSemanticsNode().boundsInRoot
        x.performTouchInput { swipe(center, center - Offset(0f, 3f * height), durationMillis = 360) }
        val moved = x.fetchSemanticsNode().boundsInRoot
        assertTrue(moved.bottom < start.top)
        assertEquals(start.center.x, moved.center.x, 1f)
        assertEquals(original, web.fetchSemanticsNode().boundsInRoot)
        ui.onNodeWithContentDescription("Instagram").assertIsSelected()
        ui.runOnIdle { assertEquals(listOf(Network.INSTAGRAM), visits) }
        x.performClick().assertIsSelected()
        assertEquals(moved, x.fetchSemanticsNode().boundsInRoot)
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
        val moved = red.fetchSemanticsNode().boundsInRoot
        val page = ui.onNodeWithTag("website").fetchSemanticsNode().boundsInRoot
        assertTrue(page.bottom - moved.bottom >= moved.height)
        assertTrue(moved.bottom < initial.bottom)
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
