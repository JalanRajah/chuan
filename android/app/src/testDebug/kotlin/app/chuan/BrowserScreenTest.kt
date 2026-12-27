package app.chuan

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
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
    private lateinit var browser: BrowserController
    private lateinit var inputMode: InputModeManager

    @Before fun render() {
        val session = object : WebSession {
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
        browser = BrowserController(session, store, ui.activity.lifecycleScope, {})
        ui.runOnUiThread { browser.start() }
        ui.setContent {
            inputMode = LocalInputModeManager.current
            BrowserScreen(browser) { size ->
                AndroidView(
                    factory = { View(it).apply { setOnClickListener { pageTaps++ } } },
                    modifier = size.testTag("website")
                )
            }
        }
        ui.waitForIdle()
    }

    private fun openMenu() {
        ui.onNode(isSelected()).performTouchInput { longClick() }
    }

    @Test fun floatingBarLeavesTheFullViewportTappableOutsideItsBounds() {
        val web = ui.onNodeWithTag("website")
        val page = web.fetchSemanticsNode().boundsInRoot
        assertEquals(ui.onRoot().fetchSemanticsNode().boundsInRoot, page)
        val ig = ui.onNodeWithContentDescription("Instagram")
        val x = ui.onNodeWithContentDescription("X")
        ui.onNodeWithContentDescription("功能菜单").assertDoesNotExist()
        ui.onNodeWithText("本机收藏").assertDoesNotExist()
        ui.onAllNodes(hasClickAction()).assertCountEquals(2)
        val first = ig.fetchSemanticsNode().boundsInRoot
        val last = x.fetchSemanticsNode().boundsInRoot
        assertEquals(page.center.x, (first.left + last.right) / 2, 1f)
        assertTrue(last.right - first.left < page.width / 2)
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
        x.performKeyInput { pressKey(Key.MoveHome) }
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
