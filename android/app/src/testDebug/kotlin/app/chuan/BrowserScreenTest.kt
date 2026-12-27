package app.chuan

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
    private lateinit var browser: BrowserController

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
        ui.setContent { BrowserScreen(browser) { } }
        ui.waitForIdle()
    }

    @Test fun startupSwitchReselectAndDrag() {
        ui.onNodeWithText("全部").assertDoesNotExist()
        ui.onNodeWithText("首页").assertDoesNotExist()
        ui.onNodeWithText("Instagram").assertIsSelected()
        ui.onNodeWithText("X").performClick().assertIsSelected()
        ui.onNodeWithText("X").performClick()
        ui.onNodeWithText("X").performTouchInput {
            swipe(center, Offset(-width * .6f, centerY), durationMillis = 360)
        }
        ui.onNodeWithText("Instagram").assertIsSelected()
        ui.runOnIdle {
            assertEquals(listOf(Network.INSTAGRAM, Network.X, Network.INSTAGRAM), visits)
            assertEquals(listOf(Navigation.HOME), actions)
        }
    }

    @Test fun savedSheetAndLinkImport() {
        ui.onNodeWithContentDescription("功能菜单").performClick()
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
        ui.onNodeWithContentDescription("功能菜单").performClick()
        ui.onNodeWithText("重置本站登录").performClick()
        ui.onNodeWithText("取消").performClick()
        ui.runOnIdle {
            assertEquals(0, resets)
            browser.receive(PageState(Network.INSTAGRAM, progress = 100, error = "网页载入失败"))
        }
        ui.onNodeWithText("重试").assertIsDisplayed().performClick()
        ui.onNodeWithText("X").assertIsDisplayed().performClick()
        ui.runOnIdle {
            assertEquals(Navigation.RELOAD, actions.single())
            assertEquals(Network.X, visits.last())
        }
    }

    @Test fun emptyResponseOffersAnExplicitHandoffAndKeepsSiteSwitchingAvailable() {
        ui.runOnIdle { browser.receive(PageState(Network.X, error = "inactive")) }
        ui.onNodeWithText("inactive").assertDoesNotExist()
        ui.onNodeWithText("X").performClick()
        ui.runOnIdle { browser.receive(PageState(Network.X, progress = 100, error = "X 拒绝了本次访问（403）")) }
        ui.onNodeWithText("X 拒绝了本次访问（403）").assertIsDisplayed()
        ui.onNodeWithText("外部打开").performClick()
        ui.runOnIdle { assertEquals(listOf(Navigation.OPEN_EXTERNAL), actions) }
        ui.onNodeWithText("Instagram").performClick().assertIsSelected()
        ui.onNodeWithText("重试").assertDoesNotExist()
    }
}
