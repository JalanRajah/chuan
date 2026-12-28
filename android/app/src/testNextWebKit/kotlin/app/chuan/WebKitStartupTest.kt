package app.chuan

import android.content.Context
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import androidx.webkit.WebViewStartUpResult
import androidx.webkit.WebViewStartupException
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.atomic.AtomicBoolean

/** Compiled only in the WebKit 1.16 experiment. Do not initialize a real provider. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], manifest = Config.NONE, instrumentedPackages = ["androidx.webkit"],
    shadows = [WebKitStartupTest.Startup::class])
class WebKitStartupTest {
    @Implements(value = WebViewCompat::class, isInAndroidSdk = false)
    class Startup {
        companion object {
            var reject = false
            var count = 0
            var outcome: WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException>? = null

            @JvmStatic @Implementation
            fun startUpWebView(
                context: Context,
                config: WebViewStartUpConfig,
                receiver: WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException>
            ) {
                count++
                assertSame(context.applicationContext, context)
                assertFalse(config.shouldRunUiThreadStartUpTasks())
                assertTrue(config.profilesToLoadDuringStartup.isNullOrEmpty())
                check(!reject)
                outcome = receiver
            }
        }
    }

    private val initiated = ReflectionHelpers.getStaticField<AtomicBoolean>(WebKitHooks::class.java, "initiated")
    private val previouslyStarted = initiated.get()

    @Before fun freshProcess() {
        initiated.set(false)
        Startup.count = 0
        Startup.outcome = null
        Startup.reject = false
    }

    @After fun clear() {
        initiated.set(previouslyStarted)
        Startup.outcome = null
        Startup.reject = false
    }

    @Test fun immediateFailureDoesNotBlockEarlySelection() = exercise(reject = true)
    @Test fun lateFailureDoesNotOpenTheDefaultSiteOrOverrideSelection() = exercise(reject = false)

    private fun exercise(reject: Boolean) {
        Startup.reject = reject
        val host = Robolectric.buildActivity(BrowserActivity::class.java).create()
        val activity = host.get()
        val context = activity.applicationContext
        assertEquals(if (BuildConfig.WARM_UP) 1 else 0, Startup.count)
        WebKitHooks.prepare(context)
        assertEquals(1, Startup.count)
        val visits = mutableListOf<Network>()
        val session = object : WebSession {
            override fun show(network: Network, post: PostLink?) { visits += network }
            override fun back() = false
            override fun cover(covered: Boolean) = Unit
            override fun navigate(action: Navigation) = fail("Unexpected navigation")
            override fun reset(network: Network) = fail("Unexpected reset")
        }
        val controller = BrowserController(session, null, activity.lifecycleScope, { fail(it) })
        ReflectionHelpers.setField(activity, "controller", controller)
        host.start().resume()
        try {
            controller.select(Network.X)
            ReflectionHelpers.getField<Runnable>(activity, "firstDraw").run()
            if (reject) assertNull(Startup.outcome)
            else requireNotNull(Startup.outcome).onError(WebViewStartupException("Offline test"))
            WebKitHooks.prepare(context)
            assertEquals(1, Startup.count)
            assertEquals(listOf(Network.X), visits)
            assertEquals(Network.X, controller.page.network)
            assertNull(controller.page.error)
        } finally {
            host.pause().stop().destroy()
        }
    }
}
