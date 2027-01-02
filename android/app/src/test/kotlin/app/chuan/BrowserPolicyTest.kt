package app.chuan

import org.junit.Assert.*
import org.junit.Test

class BrowserPolicyTest {
    private val ig = Network.INSTAGRAM
    private val x = Network.X

    @Test fun readerAllowsPostsMediaAndOfficialAuthenticationButNoOtherSections() {
        val red = Network.XIAOHONGSHU
        Network.entries.forEach { assertTrue(it.isReadingPage(it.home)) }
        for ((site, paths) in listOf(
            ig to listOf("/", "/p/a_B/", "/reel/Abcd/?x=1", "/reels/Abcd/"),
            x to listOf("/home", "/i/web/status/123", "/name/status/123/video/2", "/name/status/123/photo/1"),
            red to listOf("/", "/explore/6710a0b1000000001b123abc", "/discovery/item/6710a0b1000000001b123abc")
        )) paths.forEach { assertTrue(it, site.isReadingPage("https://www.${site.domain}$it")) }
        for ((site, url) in listOf(
            ig to "https://www.instagram.com/accounts/login/?next=%2Freels%2F",
            ig to "https://www.instagram.com/challenge/",
            x to "https://x.com/i/flow/login", x to "https://x.com/account/access",
            x to "https://x.com/i/jf/onboarding/web",
            red to "https://www.rednote.com/login?source=official",
            red to "https://www.rednote.com/website-login/error"
        )) {
            assertNotNull(site.readerSite(url))
            assertFalse(site.isReadingPage(url))
        }
        for ((site, paths) in listOf(
            ig to listOf("/direct/inbox/", "/accounts/edit/", "/create/style/", "/explore/"),
            x to listOf("/notifications", "/messages", "/settings", "/compose/post", "/search?q=hi", "/intent/like",
                "/i/jf/compose", "/i/jf/onboarding/other"),
            red to listOf("/user/profile/6710a0b1000000001b123abc", "/publish", "/notification", "/search_result")
        )) paths.forEach { assertNull(it, site.readerSite("https://www.${site.domain}$it")) }
        assertNull(red.readerSite("https://www.rednote.com.evil.test/explore"))
    }

    @Test fun safeInsetsAreIndependentOfWhichPagesCanBeVisited() {
        Network.entries.forEach { network ->
            assertEquals(PageLayout.SAFE, network.summary("https://example.org/", false, false, 100, "").layout)
        }
        listOf(
            ig to INSTAGRAM_LANDING,
            x to "https://x.com/?mx=2",
            ig to "https://www.instagram.com/accounts/login/",
            x to "https://x.com/i/flow/login",
            x to "https://x.com/i/jf/onboarding/web?flow=login",
            Network.XIAOHONGSHU to "https://www.rednote.com/website-login/login",
            Network.DOUYIN to "https://www.douyin.com/verify"
        ).forEach { (network, url) ->
            assertNotNull(network.readerSite(url))
            assertEquals(url, PageLayout.SAFE, network.summary(url, false, false, 100, "").layout)
        }
    }

    @Test fun pageLayoutsUseOnlyApprovedPlatformPathsIgnoringQueriesAndFragments() {
        val red = Network.XIAOHONGSHU
        val dy = Network.DOUYIN
        listOf(
            Triple(ig, ig.home, PageLayout.VIDEO),
            Triple(ig, "https://www.instagram.com/reel/Test/?next=/accounts/login/", PageLayout.VIDEO),
            Triple(ig, "https://m.instagram.com/p/Example/", PageLayout.DETAIL),
            Triple(x, x.home, PageLayout.FEED),
            Triple(x, "https://x.com/name/status/123/video/1", PageLayout.DETAIL),
            Triple(x, "https://x.com/i/article/123", PageLayout.DETAIL),
            Triple(red, red.home, PageLayout.FEED),
            Triple(red, "https://www.rednote.com/", PageLayout.FEED),
            Triple(red, "https://www.rednote.com/explore/6710a0b1000000001b123abc", PageLayout.DETAIL),
            Triple(dy, dy.home, PageLayout.VIDEO),
            Triple(dy, "https://www.douyin.com/video/17#x", PageLayout.VIDEO),
            Triple(dy, "https://www.douyin.com/note/17", PageLayout.DETAIL)
        ).forEach { (site, url, expected) ->
            assertNotNull(url, site.readerSite(url))
            assertEquals(url, expected, site.summary(url, false, false, 100, "").layout)
        }
    }

    @Test fun douyinAllowsVideosNotesAndLoginWithoutOpeningExternalFeatures() {
        val dy = Network.DOUYIN
        assertEquals("https://www.douyin.com/?recommend=1", dy.home)
        assertTrue(dy.isReadingPage(dy.home))
        for (path in listOf("video/7345678912345678901", "note/7245678912345678901")) {
            val link = "https://www.douyin.com/$path"
            assertTrue(dy.isReadingPage("$link?from=app"))
            assertEquals(link, dy.publicDestination("$link?from=app"))
            assertEquals(dy, dy.summary(link, false, false, 100, "").post?.network)
        }
        val auth = "https://www.douyin.com/login?redirect=private"
        assertNotNull(dy.readerSite(auth))
        assertFalse(dy.isReadingPage(auth))
        assertEquals(dy.home, dy.publicDestination(auth))
        listOf("https://www.douyin.com/search/food", "https://www.douyin.com/user/abc",
            "https://www.douyin.com/user/self/edit", "https://www.douyin.com/user/selfish",
            "https://www.douyin.com/follow/people", "https://www.douyin.com/following",
            "https://www.douyin.com/message", "https://www.douyin.com/video/not-a-post",
            "https://www.douyin.com/video/123/comments", "https://live.douyin.com/",
            "https://creator.douyin.com/", "https://douyin.com.evil.test/", "snssdk1128://feed",
            "https://www.tiktok.com/", "https://www.douyin.com@other.test/").forEach {
            assertNull(it, dy.readerSite(it))
        }
    }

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

    @Test fun reelsSignInOnlyMatchesAnUnambiguousReturnToTheOfficialReelsPage() {
        val login = "https://www.instagram.com/accounts/login/"
        assertTrue(ig.site(login + "?next=%2Freels%2F")!!.isReelsLogin())
        assertTrue(ig.site(login + "?next=https%3A%2F%2Fwww.instagram.com%2Freels%2F")!!.isReelsLogin())
        listOf("", "?next=%2Fp%2FImage%2F", "?next=https%3A%2F%2Fexample.org%2Freels%2F",
            "?next=%2Freels%2F&next=%2Fother", "?next=%2Freels%2F&challenge=1",
            "?next=%2Freels%2F%3Fstate%3D123", "?next=%2Freels%2F#fragment").forEach {
            assertFalse(it, ig.site(login + it)!!.isReelsLogin())
        }
    }

    @Test fun desktopLayoutKeepsTheWebViewEngineAndDoesNotHardcodeItsVersion() {
        val device = "Mozilla/5.0 (Linux; Android 15; Device Build/ABC; wv) AppleWebKit/537.36 " +
            "Version/4.0 Chrome/124.0.6367.219 Mobile Safari/537.36"
        val desktop = device.forDesktopLayout()
        assertEquals("Mozilla/5.0 (Linux; wv) AppleWebKit/537.36 Version/4.0 Chrome/124.0.6367.219 Safari/537.36",
            desktop)
        assertEquals(desktop, desktop.forDesktopLayout())
    }

    @Test fun rednoteUsesOnlyExactFirstPartyHostsAndDoesNotExposeLoginOrShareParameters() {
        val red = Network.XIAOHONGSHU
        val id = "6710a0b1000000001b123abc"
        val url = "https://www.rednote.com/explore/$id"
        assertNotNull(red.site(red.home))
        assertNotNull(red.site(url))
        assertEquals(url, red.publicDestination("$url?xsec_token=drop"))
        val login = "https://www.rednote.com/website-login/login?redirectPath=private"
        assertEquals(red.home, red.publicDestination(login))
        assertEquals(PageState(red, "www.rednote.com", progress = 100), red.summary(login, false, false, 100, ""))
        assertNull(red.site("https://www.rednote.com.example.org/explore"))
        assertNull(red.site("https://www.xiaohongshu.com@evil.test/explore"))
        assertNull(red.site("https://www.rednote.com:8080/explore"))
        assertNull(red.site("http://www.xiaohongshu.com/explore"))
        assertNull(red.site(x.home))
        assertNull(x.site(url))
        assertNull(ig.site(red.home))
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
