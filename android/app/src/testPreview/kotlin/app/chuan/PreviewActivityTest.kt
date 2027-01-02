package app.chuan

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PreviewActivityTest {
    @Test fun statusIconsFollowTheBackgroundAtBothEndsAndIgnoreTheCenter() {
        val light = intArrayOf(Color.WHITE, Color.BLACK, Color.BLACK, Color.WHITE)
        val dark = intArrayOf(Color.BLACK, Color.WHITE, Color.WHITE, Color.BLACK)
        assertTrue(darkStatusIcons(light + light, 4, previous = false))
        assertFalse(darkStatusIcons(dark + dark, 4, previous = true))
        // On mid-gray frames, keep the last choice instead of flashing back and forth.
        val gray = IntArray(8) { Color.rgb(118, 118, 118) }
        assertTrue(darkStatusIcons(gray, 4, previous = true))
        assertFalse(darkStatusIcons(gray, 4, previous = false))
    }

    @Test fun onlyX86EmulatorsRequestCssGlass() {
        val page = "https://appassets.androidplatform.net/assets/Chuan-Brand.html"
        assertEquals("$page?glass=css", previewPageUrl("ranchu", "x86_64"))
        assertEquals("$page?glass=css", previewPageUrl("goldfish", "x86"))
        assertEquals(page, previewPageUrl("ranchu", "arm64-v8a"))
        assertEquals(page, previewPageUrl("other", "x86_64"))
        assertEquals(page, previewPageUrl("other", null))
    }

    @Test fun startPageComesFromBundledAssetsAndCannotNavigateToTheLiveSites() {
        val controller = Robolectric.buildActivity(PreviewActivity::class.java).setup()
        try {
            val content = controller.get().findViewById<ViewGroup>(android.R.id.content)
            val viewer = (content.getChildAt(0) as ViewGroup).getChildAt(0) as WebView
            val url = shadowOf(viewer).lastLoadedUrl
            assertEquals("https://appassets.androidplatform.net/assets/Chuan-Brand.html", url)
            assertTrue(viewer.settings.javaScriptEnabled)
            assertTrue(viewer.settings.domStorageEnabled)
            assertTrue(viewer.settings.blockNetworkLoads)
            assertFalse(viewer.settings.allowFileAccess)
            assertFalse(viewer.settings.allowContentAccess)

            val client = viewer.webViewClient
            val page = requireNotNull(client.shouldInterceptRequest(viewer, request(url)))
            assertEquals("text/html", page.mimeType)
            page.data.bufferedReader().use { assertEquals("<!doctype html>", it.readLine()) }
            val emulated = request(previewPageUrl("ranchu", "x86_64"))
            val local = requireNotNull(client.shouldInterceptRequest(viewer, emulated))
            local.data.bufferedReader().use { assertEquals("<!doctype html>", it.readLine()) }
            for (site in Network.entries) {
                val external = request(site.home)
                assertTrue(client.shouldOverrideUrlLoading(viewer, external))
                assertNull(client.shouldInterceptRequest(viewer, external))
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun bundledPreviewShowsPlatformAccountsInAFloatingReadOnlyList() {
        val controller = Robolectric.buildActivity(PreviewActivity::class.java).setup()
        try {
            val page = controller.get().assets.open("Chuan-Brand.html").bufferedReader().use { it.readText() }
            assertFalse(page.contains("html[data-android-preview].daylight #viewer:after"))
            assertFalse(page.contains("dock-settings"))
            assertTrue(page.contains("settings-open"))
            assertTrue(page.contains("打开设置"))
            assertFalse(page.contains("打开侧边栏"))
            assertFalse(page.contains("sidebar-menu"))
            assertFalse(page.contains("sidebar-settings"))
            assertTrue(page.contains("Chuan 设置"))
            assertTrue(page.contains("settings-sheet"))
            assertTrue(page.contains("settings-scrim"))
            assertTrue(page.contains("关闭设置"))
            assertTrue(page.contains("设置起始页"))
            assertTrue(page.contains("start-page-menu"))
            assertTrue(page.contains("chuan.startPage"))
            assertTrue(page.contains("平台管理"))
            assertTrue(page.contains("搜索平台"))
            assertTrue(page.contains("platform-search-field"))
            assertTrue(page.contains("未找到匹配的平台"))
            assertTrue(page.contains("platform-dock-preview"))
            assertTrue(page.contains("底栏预览"))
            assertTrue(page.contains("chuan.dockPlatforms.v1"))
            assertTrue(page.contains("shortcut-remove"))
            assertTrue(page.contains("松手移除"))
            assertTrue(page.contains("拖到这里添加"))
            assertTrue(page.contains("platform-carousel"))
            assertTrue(page.contains("平台图标预览"))
            assertTrue(page.contains("平台账号"))
            assertTrue(page.contains("platform-accounts-popup"))
            assertTrue(page.contains("收起账号列表"))
            assertTrue(page.contains("Bluesky"))
            assertTrue(page.contains("Simple Icons"))
            assertTrue(page.contains("React Bits Circular Carousel"))
            // The attribution block below the executable HTML credits existing local photos.
            assertFalse(page.substringBefore("<script id=\"licenses\"").contains("images.unsplash.com"))
            assertFalse(page.contains("侧边栏不透明度"))
            assertFalse(page.contains("允许上下拖动底栏"))
            assertFalse(page.contains("movableDock"))
            assertFalse(page.contains("chuan.appearance"))
            assertFalse(page.contains("侧边栏和底栏设置对所有平台生效"))
            assertFalse(page.contains("settings-opacity"))
            assertFalse(page.contains("settings-switch"))
            assertFalse(page.contains("平台与账号"))
            assertFalse(page.contains("添加账号"))
            assertFalse(page.contains("https://appassets.androidplatform.net/sign-in/"))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun eachLocalSignInLinkLaunchesOnlyItsOwnOfficialPageAndLeavesTheWebViewInPlace() {
        val controller = Robolectric.buildActivity(PreviewActivity::class.java).setup()
        try {
            val activity = controller.get()
            val content = activity.findViewById<ViewGroup>(android.R.id.content)
            val viewer = (content.getChildAt(0) as ViewGroup).getChildAt(0) as WebView
            val source = viewer.url
            val targets = mapOf(
                "ig" to "https://www.instagram.com/accounts/login/",
                "x" to "https://x.com/i/flow/login",
                "xhs" to "https://www.xiaohongshu.com/website-login/login",
                "dy" to "https://www.douyin.com/user/self"
            )
            assertEquals(Network.entries.map { it.id }.toSet(), targets.keys)
            val html = activity.assets.open("Chuan-Brand.html").bufferedReader().use { it.readText() }
            assertFalse(html.contains("添加并切换"))
            for ((id, signIn) in targets) {
                assertTrue("HTML and Android must agree on $id", html.contains(signIn))
                val link = request("https://appassets.androidplatform.net/sign-in/$id")
                assertTrue(viewer.webViewClient.shouldOverrideUrlLoading(viewer, link))
                val intent = requireNotNull(shadowOf(activity).nextStartedActivity)
                assertEquals(Intent.ACTION_VIEW, intent.action)
                assertEquals(signIn, intent.dataString)
                assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
                assertTrue(intent.selector?.hasCategory(Intent.CATEGORY_APP_BROWSER) == true)
                assertNull(intent.extras)
                assertNull(shadowOf(activity).nextStartedActivity)
                assertEquals(source, viewer.url)
                assertTrue(viewer.settings.blockNetworkLoads)
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun lookalikesRedirectsBackgroundRequestsAndUntrustedDocumentsCannotOpenTheBrowser() {
        val controller = Robolectric.buildActivity(PreviewActivity::class.java).setup()
        try {
            val activity = controller.get()
            val content = activity.findViewById<ViewGroup>(android.R.id.content)
            val viewer = (content.getChildAt(0) as ViewGroup).getChildAt(0) as WebView
            val target = "https://appassets.androidplatform.net/sign-in/x"
            val client = viewer.webViewClient
            val denied = listOf(
                request(target, main = false), request(target, redirect = true),
                request(target, gesture = false), request(target, method = "POST"),
                request("$target?next=https://example.org"), request("$target#x"), request("$target/"),
                request(target.replace("https:", "http:")), request(target.replace(".net/", ".net.bad/")),
                request(target.replace("/x", "/%78")), request(target.replace("/x", "/unknown")),
                request("https://x.com/i/flow/login"), request("intent://example.org"), request("about:blank")
            )
            for (attempt in denied) {
                assertTrue(client.shouldOverrideUrlLoading(viewer, attempt))
                assertNull(shadowOf(activity).nextStartedActivity)
            }
            viewer.loadUrl("https://appassets.androidplatform.net/assets/other.html")
            assertTrue(client.shouldOverrideUrlLoading(viewer, request(target)))
            assertNull(shadowOf(activity).nextStartedActivity)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun noBrowserKeepsThePreviewAndShowsAnActionableMessage() {
        val controller = Robolectric.buildActivity(PreviewActivity::class.java).setup()
        val activity = controller.get()
        val app = shadowOf(activity.application)
        try {
            val content = activity.findViewById<ViewGroup>(android.R.id.content)
            val viewer = (content.getChildAt(0) as ViewGroup).getChildAt(0) as WebView
            val before = viewer.url
            app.checkActivities(true)
            val request = request("https://appassets.androidplatform.net/sign-in/ig")
            assertTrue(viewer.webViewClient.shouldOverrideUrlLoading(viewer, request))
            assertEquals(activity.getString(R.string.preview_browser_missing), ShadowToast.getTextOfLatestToast())
            assertEquals(before, viewer.url)
        } finally {
            app.checkActivities(false)
            controller.pause().stop().destroy()
        }
    }

    class BrowserProbe : ComponentActivity() {
        val attempts = mutableListOf<Intent>()
        var blocked = false

        override fun startActivity(intent: Intent) {
            attempts += Intent(intent)
            if (blocked) throw SecurityException()
            if (intent.selector != null) throw ActivityNotFoundException()
        }
    }

    @Test fun aBrowserWithOnlyAnHttpsHandlerReceivesTheSameOfficialUrlOnce() {
        val controller = Robolectric.buildActivity(BrowserProbe::class.java).setup()
        try {
            val activity = controller.get()
            activity.openPreviewLogin(Network.INSTAGRAM)
            assertEquals(2, activity.attempts.size)
            val (first, fallback) = activity.attempts
            assertTrue(first.selector?.hasCategory(Intent.CATEGORY_APP_BROWSER) == true)
            assertNull(fallback.selector)
            assertEquals(Intent.ACTION_VIEW, fallback.action)
            assertTrue(fallback.hasCategory(Intent.CATEGORY_BROWSABLE))
            assertEquals("https://www.instagram.com/accounts/login/", fallback.dataString)
            assertEquals(first.data, fallback.data)
            assertNull(fallback.extras)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun aSystemPolicyBlockShowsAnExplanationWithoutTryingADifferentHandler() {
        val controller = Robolectric.buildActivity(BrowserProbe::class.java).setup()
        try {
            val activity = controller.get()
            activity.blocked = true
            activity.openPreviewLogin(Network.X)
            assertEquals(1, activity.attempts.size)
            assertEquals(activity.getString(R.string.preview_login_blocked), ShadowToast.getTextOfLatestToast())
            assertFalse(activity.isFinishing)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun systemBarsOnlyInsetTheFloatingControls() {
        val controller = Robolectric.buildActivity(PreviewActivity::class.java).setup()
        try {
            val content = controller.get().findViewById<ViewGroup>(android.R.id.content)
            val frame = content.getChildAt(0) as ViewGroup
            val viewer = frame.getChildAt(0) as WebView
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 72, 0, 48))
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(80, 96, 24, 0))
                .build()

            ViewCompat.dispatchApplyWindowInsets(frame, insets)
            viewer.webViewClient.onPageFinished(viewer, shadowOf(viewer).lastLoadedUrl)

            assertEquals(0, frame.paddingTop)
            assertEquals(0, frame.paddingBottom)
            val script = requireNotNull(shadowOf(viewer).lastEvaluatedJavascript)
            assertTrue(script.contains("--android-top") && script.contains("96 / devicePixelRatio"))
            assertTrue(script.contains("--android-bottom") && script.contains("48 / devicePixelRatio"))
            assertTrue(script.contains("--android-left") && script.contains("80 / devicePixelRatio"))
            assertTrue(script.contains("--android-right") && script.contains("24 / devicePixelRatio"))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun request(
        address: String,
        main: Boolean = true,
        redirect: Boolean = false,
        gesture: Boolean = true,
        method: String = "GET"
    ) = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(address)
        override fun isForMainFrame() = main
        override fun isRedirect() = redirect
        override fun hasGesture() = gesture
        override fun getMethod() = method
        override fun getRequestHeaders() = mutableMapOf<String, String>()
    }
}
