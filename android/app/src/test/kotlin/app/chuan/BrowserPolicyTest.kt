package app.chuan

import org.junit.Assert.*
import org.junit.Test

class BrowserPolicyTest {
    private val ig = Network.INSTAGRAM
    private val x = Network.X

    @Test fun topLevelSiteIsExactAndHttpsOnly() {
        assertEquals("www.instagram.com", ig.site(ig.home)?.host)
        assertEquals("/home", x.site(x.home)?.encodedPath)
        assertNull(x.site(ig.home))
        assertNull(ig.site(x.home))
        listOf("http://x.com/", "https://x.com.evil.test/", "https://x.com@evil.test/",
            "https://session@x.com/", "https://x.com:8443/", "intent://x.com/home",
            "file:///x.com", "javascript:alert(0)", "https://x.com\\@example.org/",
            "https://appassets.androidplatform.net/assets/www/index.html").forEach {
            assertNull(it, x.site(it))
        }
    }

    @Test fun bookmarkRequiresSamePlatformAndSuccessfulLoad() {
        val path = "https://www.x.com/Test/status/12345/video/1?s=20"
        assertNull(ig.summary(path, false, false, 100, "").post)
        assertNull(x.summary(path, false, false, 100, "访问失败").post)
        assertEquals("https://x.com/test/status/12345", x.summary(path, false, false, 100, "").post?.url)
    }

    @Test fun interfaceReceivesNoLoginPathOrQuery() {
        val data = ig.summary("https://www.instagram.com/accounts/login/?next=private#secret",
            true, false, 135, "")
        assertEquals(PageState(ig, "www.instagram.com", canBack = true, progress = 100), data)
        assertEquals(0, x.summary("https://x.com/home", false, false, -10, "").progress)
    }
}
