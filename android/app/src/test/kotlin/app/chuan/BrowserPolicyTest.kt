package app.chuan

import org.junit.Assert.*
import org.junit.Test

class BrowserPolicyTest {
    private val ig = Network.INSTAGRAM
    private val x = Network.X

    @Test fun topLevelSiteIsExactAndHttpsOnly() {
        assertEquals("www.instagram.com", ig.site(ig.home)?.host)
        assertEquals("/reels/", ig.site(ig.home)?.encodedPath)
        assertEquals("/home", x.site(x.home)?.encodedPath)
        assertNotNull(ig.site("https://m.instagram.com/reels/"))
        assertNotNull(ig.site("https://www.instagram.com/accounts/login/?next=%2Freels%2F"))
        assertNotNull(x.site("https://mobile.x.com/home"))
        assertNull(ig.site("https://m.instagram.com.example.org/reels/"))
        assertNull(x.site("https://mobile.x.com.example.org/home"))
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

    @Test fun emptyAccessDenialDoesNotMaskAnOfficialChallengeOrLogin() {
        assertEquals("X 拒绝了本次访问（403）", x.emptyResponseError(403, mapOf("content-length" to "0")))
        assertNotNull(ig.emptyResponseError(503, mapOf("Content-Length" to "0")))
        assertNotNull(x.emptyResponseError(429, emptyMap()))
        assertNull(ig.emptyResponseError(302, mapOf("Content-Length" to "0")))
        assertNull(ig.emptyResponseError(403, mapOf("Content-Length" to "1749")))
        assertNull(ig.emptyResponseError(401, null))
    }

    @Test fun browserHandoffOnlyUsesTheEntryOrAPublicPermalink() {
        assertEquals(ig.home, ig.publicDestination("https://www.instagram.com/accounts/login/?next=%2Fprivate%2F"))
        assertEquals("https://www.instagram.com/reel/Test-1/",
            ig.publicDestination("https://www.instagram.com/reel/Test-1/?igsh=private"))
        assertEquals("https://x.com/name/status/12", x.publicDestination("https://x.com/NAME/status/12?s=private"))
        assertEquals(x.home, x.publicDestination("https://www.instagram.com/p/Test/"))
        assertEquals(x.home, x.publicDestination("javascript:invalid"))
    }
}
