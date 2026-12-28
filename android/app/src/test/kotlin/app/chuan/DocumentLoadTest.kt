package app.chuan

import org.junit.Assert.*
import org.junit.Test

class DocumentLoadTest {
    private val ig = Network.INSTAGRAM
    private val load = DocumentLoad(ig)
    private val login = "https://www.instagram.com/accounts/login/?next=%2Freels%2F"
    private val reel = "https://www.instagram.com/reel/Video_123/"

    @Test fun theLoginShadeBelongsOnlyToTheCurrentXhsReadingDocument() {
        val red = DocumentLoad(Network.XIAOHONGSHU)
        val feed = "https://www.rednote.com/explore"
        val detail = "$feed/6710a0b1000000001b123abc"
        fun dimmed(url: String) = red.state(url, false, false).loginVisible
        red.start(feed)
        red.loginVisible = true
        assertFalse(dimmed(feed))
        red.visible(feed, feed, finished = false)
        assertTrue(dimmed(feed))
        assertTrue(dimmed(detail))
        assertFalse(dimmed("https://www.rednote.com/login"))
        red.loginVisible = false
        assertFalse(dimmed(detail))
        red.loginVisible = true
        red.start(feed)
        red.visible(feed, feed, finished = true)
        assertFalse(dimmed(feed))
        red.loginVisible = true
        red.fail("offline")
        assertFalse(dimmed(feed))
        load.loginVisible = true
        assertFalse(load.state(reel, false, false).loginVisible)
    }

    @Test fun douyinStartsAtTheFinalViewportEvenWithAnEmptyOrStaleWebViewUrl() {
        val dy = Network.DOUYIN
        val document = DocumentLoad(dy)
        val auth = "https://www.douyin.com/login"
        document.start(dy.home)
        for (lastUrl in listOf("", "about:blank", auth, dy.home)) {
            val page = document.state(lastUrl, false, false)
            assertTrue(page.waitingForContent)
            assertEquals(PageLayout.VIDEO, page.layout)
            assertNull(page.post)
        }
        document.visible(dy.home, dy.home, finished = false)
        assertEquals(PageLayout.VIDEO, document.state(dy.home, false, false).layout)
        document.pageStarted(auth)
        assertEquals(PageLayout.SAFE, document.state(dy.home, false, false).layout)
        document.visible(auth, auth, finished = true)
        assertEquals(PageLayout.SAFE, document.state(auth, false, false).layout)
    }

    @Test fun loginRedirectMayCommitBeforeAllResourcesFinish() {
        load.start(ig.home)
        load.updateProgress(100)
        assertTrue(load.waitingForContent)
        load.visible(login, login, finished = false)
        assertFalse(load.waitingForContent)
        assertEquals(ig.home, load.destination)
        load.start(ig.home)
        load.visible(ig.home, ig.home, finished = true)
        assertEquals(100, load.progress)
        assertFalse(load.waitingForContent)
        assertNull(load.state(ig.home, true, false).post)
    }

    @Test fun staleCompletionCannotFinishTheNextRequestOrExposeThePreviousPost() {
        load.start(reel)
        load.start(ig.home)
        for (observed in listOf(ig.home, null, "")) {
            assertFalse(load.visible(reel, observed, finished = true))
            val page = load.state(reel, false, false)
            assertTrue(page.waitingForContent)
            assertNull(page.post)
            assertFalse(load.matches(reel, observed))
        }
        load.visible(ig.home, ig.home, finished = true)
        assertFalse(load.waitingForContent)
    }

    @Test fun retryClearsTheErrorButLateProgressDoesNot() {
        load.start(reel + "?igsh=private")
        load.fail("网络错误")
        load.updateProgress(87)
        load.visible(reel, reel, finished = true)
        assertEquals("网络错误", load.error)
        assertNull(load.state(reel, true, true).post)
        assertEquals(reel, load.destination)
        load.start(reel)
        assertEquals("", load.error)
        load.visible(reel, reel, finished = true)
        assertEquals(reel, load.state(reel, true, false).post?.url)
    }

    @Test fun thePreviousUrlCannotCompleteOrFailTheNewDocumentWhileWebViewStillShowsIt() {
        load.start(reel)
        load.visible(reel, reel, finished = true)
        load.start(ig.home)
        assertFalse(load.matches(reel, reel))
        load.pageStarted(reel)
        load.visible(reel, reel, finished = false)
        load.visible(reel, reel, finished = true)
        assertTrue(load.openingHome)
        assertEquals(1, load.progress)
        assertNull(load.state(reel, true, false).post)
        load.visible(ig.home, ig.home, finished = false)
        assertFalse(load.waitingForContent)
    }

    @Test fun supersededInFlightRequestCannotWinWithItsOwnCurrentUrl() {
        load.start(reel)
        load.start(ig.home)
        load.visible(reel, reel, finished = true)
        assertTrue(load.waitingForContent)
        assertFalse(load.matches(reel, reel))
    }

    @Test fun callbacksFromChromiumsErrorDocumentDoNotStartAnotherAttempt() {
        load.start(reel)
        load.fail("offline")
        load.visible(reel, reel, finished = true)
        load.pageStarted(reel)
        load.visible(reel, reel, finished = false)
        assertEquals("offline", load.error)
        load.start(reel)
        assertTrue(load.waitingForContent)
    }

    @Test fun committedLoginRedirectIgnoresItsOutOfOrderStartAndCannotBeReplayed() {
        load.start(ig.home)
        assertTrue(load.visible(login, login, finished = false))
        assertFalse(load.pageStarted(login))
        assertFalse(load.waitingForContent)
        assertEquals(1L, load.attempt)
        assertFalse(load.canReopen)
        assertEquals(ig.home, load.retryUrl)
    }

    @Test fun aRedirectChainHasOneAttemptAndOnlyItsLastTargetMayCommit() {
        load.start(ig.home)
        load.redirect(reel, get = true)
        load.redirect(login, get = true)
        assertEquals(1L, load.attempt)
        assertFalse(load.matches(reel, reel))
        assertFalse(load.visible(ig.home, ig.home, finished = false))
        assertFalse(load.visible(reel, reel, finished = false))
        assertTrue(load.visible(login, login, finished = true))
        assertFalse(load.canReopen)
        assertNull(load.confirmedPost)
    }

    @Test fun noAutoRecoveryForUnknownMethodChallengeOrErrorResponseWithABody() {
        load.start(reel, fromApp = false, get = false)
        load.visible(reel, reel, finished = true)
        assertFalse(load.canReopen)
        assertEquals(ig.home, load.retryUrl)
        load.start(reel)
        load.receivedHttpError()
        load.visible(reel, reel, finished = false)
        assertEquals("", load.error)
        assertFalse(load.canReopen)
        assertFalse(load.inspectContent)
        load.start(reel)
        load.visible(reel, reel, finished = false)
        assertTrue(load.canReopen)
        assertTrue(load.history("https://www.instagram.com/challenge/"))
        assertNull(load.confirmedPost)
        assertFalse(load.canReopen)
    }

    @Test fun publishedMetadataFollowsOnlyTheAcceptedAddressAndNeverKeepsAnOldPost() {
        val site = Network.XIAOHONGSHU
        val document = DocumentLoad(site)
        val post = "https://www.rednote.com/explore/6710a0b1000000001b123abc?ref=private"
        val login = "https://www.xiaohongshu.com/login?next=private"
        document.start(site.home)
        document.redirect(post, get = true)
        val pending = document.state(site.home, true, false)
        assertEquals("www.rednote.com", pending.host)
        assertEquals(PageLayout.DETAIL, pending.layout)
        assertNull(pending.post)
        assertTrue(document.visible(post, post, false))
        document.updateProgress(88)
        val updated = document.state(post, false, true)
        assertSame(document.confirmedPost, updated.post)
        assertEquals(site.summary(post, false, true, 88, ""), updated)
        assertTrue(document.history(login))
        assertEquals(site.summary(login, true, false, 88, ""), document.state(login, true, false))
        document.fail("offline")
        assertEquals(site.summary(login, false, false, 100, "offline"), document.state(login, false, false))
        document.discardAddresses()
        assertNull(document.address)
    }
}
