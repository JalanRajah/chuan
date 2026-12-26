package app.chuan

import org.junit.Assert.*
import org.junit.Test

class BrowserPolicyTest {
    private val ig = Network.INSTAGRAM
    private val x = Network.X

    @Test fun topLevelSiteIsExactAndHttpsOnly() {
        assertEquals("www.instagram.com", ig.site(ig.startPage())?.host)
        assertEquals("/home", x.site(x.startPage())?.encodedPath)
        assertNull(x.site(ig.startPage()))
        assertNull(ig.site(x.startPage()))
        listOf("http://x.com/", "https://x.com.evil.test/", "https://x.com@evil.test/",
            "https://session@x.com/", "https://x.com:8443/", "intent://x.com/home",
            "file:///x.com", "javascript:alert(0)", "https://x.com\\@example.org/",
            "https://appassets.androidplatform.net/assets/www/index.html").forEach {
            assertNull(it, x.site(it))
        }
    }

    @Test fun onlyDirectPermalinksCanBeSentToTheLibrary() {
        assertEquals("https://www.instagram.com/reel/AB-c_1/",
            ig.bookmark("https://instagram.com/reel/AB-c_1?igsh=private#view"))
        assertEquals("https://x.com/test/status/12345",
            x.bookmark("https://www.x.com/Test/status/12345/video/1?s=20"))
        assertEquals("https://x.com/i/web/status/12", x.bookmark("https://x.com/i/web/status/12"))
        assertNull(ig.bookmark("https://www.instagram.com/direct/inbox/"))
        assertNull(x.bookmark("https://x.com/NAME/status/123/quotes"))
        assertNull(ig.bookmark("https://www.instagram.com/p/invalid%20id/"))
        assertNull(x.bookmark("https://x.com/home"))
    }

    @Test fun shellReceivesNoLoginPathQueryOrTitle() {
        val data = ig.summary("https://www.instagram.com/accounts/login/?next=private#secret",
            true, false, 135, "")
        assertEquals(setOf("platform","host","canBack","canForward","progress","error","post"), data.keys().asSequence().toSet())
        assertFalse(data.toString().contains("private"))
        assertFalse(data.toString().contains("secret"))
        assertFalse(data.toString().contains("login"))
        assertEquals("", data.getString("post"))
        assertEquals(100, data.getInt("progress"))
        assertTrue(data.getBoolean("canBack"))
        assertFalse(data.getBoolean("canForward"))
        val error = x.summary("https://x.com/u/status/1", false, false, -10, "网页已关闭")
        assertEquals("", error.getString("post"))
        assertEquals(0, error.getInt("progress"))
    }

    @Test fun viewportStartsBelowSystemInsetsAndProtectsTabs() {
        assertEquals(100 to 200, PageBounds(0.125, 0.75).margins(800, 44))
        assertEquals(0 to 88, PageBounds(0.0, 1.0).margins(800, 88))
        for ((a, b) in listOf(-0.1 to 0.5, 0.8 to 0.1, 0.0 to 1.1, 0.5 to 0.5, Double.NaN to 0.9))
            assertThrows(IllegalArgumentException::class.java) { PageBounds(a, b) }
    }
}
