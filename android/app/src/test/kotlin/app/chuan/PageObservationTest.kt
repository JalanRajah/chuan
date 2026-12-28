package app.chuan

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.widget.FrameLayout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], manifest = Config.NONE)
class PageObservationTest {
    private val host = Robolectric.buildActivity(Activity::class.java).setup()
    private val pane = FrameLayout(host.get())
    private val visual = mutableListOf<() -> Unit>()
    private val view = object : WebView(host.get()) {
        override fun postVisualStateCallback(requestId: Long, callback: VisualStateCallback) {
            visual += { callback.onComplete(requestId) }
        }
    }
    private val home = Network.X.home
    private val document = DocumentLoad(Network.X)
    private val probes = mutableListOf<(Boolean?) -> Unit>()
    private var rejectProbe = false
    private val displays = mutableListOf<String>()
    private var changes = 0
    private val watch = PageObservation(pane, view, document, Handler(Looper.getMainLooper()),
        { check(!rejectProbe); probes += it }, { displays += it }) { changes++ }

    private fun advance(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(seconds, TimeUnit.SECONDS)

    private fun start() {
        document.start(home)
        watch.update(true)
    }

    private fun attach() {
        host.get().setContentView(pane)
        pane.addView(view)
        shadowOf(Looper.getMainLooper()).idle()
        pane.layout(0, 0, 400, 800)
        // Robolectric's WebView shadow omits the provider's setFrame implementation.
        view.right = 400
        view.bottom = 800
        assertTrue("attached", view.isAttachedToWindow)
        assertTrue("shown", view.isShown)
        assertTrue("measured", view.width > 0 && view.height > 0)
    }

    private fun commit(url: String = home) {
        assertTrue(document.visible(url, url, false))
        watch.update(true)
    }

    @After fun close() {
        watch.deactivate()
        pane.removeView(view)
        view.destroy()
        host.pause().stop().destroy()
    }

    @Test fun onlyForegroundTimeCountsAndAnExplicitRetryResetsEvenAtTheSameAddress() {
        start()
        document.updateProgress(100)
        advance(6)
        watch.update(false)
        advance(60)
        assertFalse(watch.slow)
        watch.update(true)
        advance(5)
        assertFalse(watch.slow)
        advance(1)
        assertTrue(watch.slow)
        assertEquals(1, changes)
        start()
        assertFalse(watch.slow)
        advance(11)
        assertFalse(watch.slow)
        advance(1)
        assertTrue(watch.slow)
        assertEquals(2, changes)
        assertTrue(probes.isEmpty())
    }

    @Test fun redirectDoesNotRestartTimeAndSignInNeverUsesTheReaderProbe() {
        start()
        advance(9)
        val login = "https://x.com/i/flow/login"
        document.redirect(login, get = true)
        watch.update(true)
        advance(3)
        assertTrue(watch.slow)
        commit(login)
        assertFalse(watch.slow)
        advance(20)
        assertTrue(probes.isEmpty())
        assertTrue(visual.isEmpty())
    }

    @Test fun emptyDocumentGetsANonBlockingWarningAndLateEvidenceClearsIt() {
        start()
        commit()
        advance(4)
        assertEquals(1, probes.size)
        probes.single()(false)
        assertFalse(watch.slow)
        advance(8)
        assertTrue(watch.slow)
        assertEquals(2, probes.size)
        assertEquals("", document.error)
        probes.last()(true)
        assertFalse(watch.slow)
        assertEquals(2, changes)
        assertEquals(1, document.attempt)
    }

    @Test fun rejectedScriptDoesNotEndThePageOrPreventManualRecovery() {
        rejectProbe = true
        start()
        commit()
        advance(12)
        assertTrue(watch.slow)
        assertTrue(probes.isEmpty())
        assertEquals("", document.error)
        assertEquals(1L, document.attempt)
        rejectProbe = false
        watch.checkLateContent()
        probes.single()(true)
        assertFalse(watch.slow)
    }

    @Test fun aLateVisualOrProbeCannotMarkAnotherActivationOrSameUrlRetryReady() {
        attach()
        start()
        commit()
        assertEquals(1, visual.size)
        watch.update(false)
        watch.update(true)
        visual.first()()
        assertTrue(probes.isEmpty())
        visual.last()()
        assertEquals(1, probes.size)
        val stale = probes.single()
        start()
        commit()
        stale(true)
        advance(12)
        assertTrue(watch.slow)
        assertTrue(displays.isEmpty())
        watch.deactivate()
        visual.last()()
        probes.last()(true)
        assertTrue(watch.slow)
        assertTrue(displays.isEmpty())
    }

    @Test fun visualCallbackIsNotContentAndReadyContentWaitsForADrawMarker() {
        attach()
        start()
        commit()
        visual.single()()
        assertTrue(displays.isEmpty())
        probes.single()(true)
        assertTrue(displays.isEmpty())
        pane.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(listOf("readerCandidate"), displays)
        advance(16)
        assertFalse(watch.slow)
        assertEquals(1, probes.size)
    }
}
