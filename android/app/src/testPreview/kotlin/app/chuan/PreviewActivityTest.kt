package app.chuan

import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PreviewActivityTest {
    @Test fun startPageComesFromBundledAssetsAndCannotNavigateToTheLiveSites() {
        val controller = Robolectric.buildActivity(PreviewActivity::class.java).setup()
        try {
            val content = controller.get().findViewById<ViewGroup>(android.R.id.content)
            val viewer = (content.getChildAt(0) as ViewGroup).getChildAt(0) as WebView
            val url = shadowOf(viewer).lastLoadedUrl
            assertEquals("https://appassets.androidplatform.net/assets/Chuan-Brand.html", url)
            assertTrue(viewer.settings.javaScriptEnabled)
            assertTrue(viewer.settings.blockNetworkLoads)
            assertFalse(viewer.settings.allowFileAccess)
            assertFalse(viewer.settings.allowContentAccess)

            val client = viewer.webViewClient
            val page = requireNotNull(client.shouldInterceptRequest(viewer, request(url)))
            assertEquals("text/html", page.mimeType)
            page.data.bufferedReader().use { assertEquals("<!doctype html>", it.readLine()) }
            for (site in Network.entries) {
                val external = request(site.home)
                assertTrue(client.shouldOverrideUrlLoading(viewer, external))
                assertNull(client.shouldInterceptRequest(viewer, external))
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun request(address: String) = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(address)
        override fun isForMainFrame() = true
        override fun isRedirect() = false
        override fun hasGesture() = true
        override fun getMethod() = "GET"
        override fun getRequestHeaders() = mutableMapOf<String, String>()
    }
}
