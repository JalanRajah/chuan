package app.chuan

import org.junit.Assert.*
import org.junit.Test

class DocumentLoadTest {
    private val ig = Network.INSTAGRAM
    private val load = DocumentLoad(ig)
    private val login = "https://www.instagram.com/accounts/login/?next=%2Freels%2F"
    private val reel = "https://www.instagram.com/reel/Video_123/"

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
        load.visible(reel, ig.home, finished = true)
        val page = load.state(reel, false, false)
        assertTrue(page.waitingForContent)
        assertNull(page.post)
        assertFalse(load.matches(reel, ig.home))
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
}
