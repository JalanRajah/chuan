package app.chuan

import androidx.lifecycle.lifecycleScope
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Deliver the posted first-draw callback at controlled points in the real Activity lifecycle. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], manifest = Config.NONE)
class BrowserStartupTest {
    private val host = Robolectric.buildActivity(BrowserActivity::class.java).create()
    private val activity = host.get()
    private val visits = mutableListOf<Network>()
    private val session = object : WebSession {
        override fun show(network: Network, post: PostLink?) { visits += network }
        override fun back() = false
        override fun reset(network: Network) = Unit
        override fun cover(covered: Boolean) = Unit
        override fun navigate(action: Navigation) = fail("Unexpected navigation")
    }
    private val controller = BrowserController(session, null, activity.lifecycleScope, { fail(it) })
    private val firstDraw = ReflectionHelpers.getField<Runnable>(activity, "firstDraw")

    init {
        // Only swap the controller. Never depend on an installed provider or an online site.
        ReflectionHelpers.setField(activity, "controller", controller)
        host.start().resume()
    }

    @Test fun firstFrameDeliveredWhileStoppedWaitsForResumeAndOpensExactlyOnePage() {
        host.pause().stop()
        firstDraw.run()
        assertTrue(visits.isEmpty())
        host.restart().start().resume()
        assertEquals(listOf(Network.entries.first()), visits)
        host.pause().resume()
        assertEquals(1, visits.size)
        host.pause().stop().destroy()
    }

    @Test fun aLateDrawCannotCreateAfterFinishOrDestruction() {
        activity.finish()
        firstDraw.run()
        assertTrue(visits.isEmpty())
        host.pause().stop().destroy()
        firstDraw.run()
        assertTrue(visits.isEmpty())
    }

    @Test fun aTabTapTakesPrecedenceOverTheDeferredCallback() {
        controller.select(Network.X)
        firstDraw.run()
        assertEquals(listOf(Network.X), visits)
        host.pause().stop().destroy()
    }
}
