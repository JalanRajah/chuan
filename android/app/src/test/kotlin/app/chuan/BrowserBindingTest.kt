package app.chuan

import android.webkit.WebView
import android.widget.FrameLayout
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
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

/** Keep the actual account store, WebView factory, asset reader and tab configuration in the test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], instrumentedPackages = ["androidx.webkit"],
    shadows = [BrowserBindingTest.Features::class, BrowserBindingTest.Provider::class])
class BrowserBindingTest {
    @Implements(value = WebViewFeature::class, isInAndroidSdk = false)
    class Features {
        companion object {
            var profiles = true
            var nativeMute = false

            @JvmStatic @Implementation
            fun isFeatureSupported(feature: String) = when (feature) {
                WebViewFeature.MULTI_PROFILE -> profiles
                WebViewFeature.MUTE_AUDIO -> nativeMute
                WebViewFeature.DOCUMENT_START_SCRIPT -> true
                else -> false
            }
        }
    }

    @Implements(value = WebViewCompat::class, isInAndroidSdk = false)
    class Provider {
        companion object {
            val bindings = mutableMapOf<WebView, String>()
            val installed = mutableMapOf<WebView, String>()
            val muted = mutableMapOf<WebView, Boolean>()
            var rejectBinding = false
            var rejectScript = false
            var installations = 0

            @JvmStatic @Implementation
            fun setAudioMuted(view: WebView, value: Boolean) {
                check(view in bindings && Features.nativeMute)
                muted[view] = value
            }

            @JvmStatic @Implementation
            fun setProfile(view: WebView, name: String) {
                check(!rejectBinding)
                check(bindings.put(view, name) == null)
            }

            @JvmStatic @Implementation
            fun addDocumentStartJavaScript(view: WebView, script: String, origins: Set<String>): ScriptHandler {
                check(view in bindings && script.isNotEmpty() && origins.isNotEmpty())
                installations++
                check(!rejectScript)
                installed[view] = script
                return ScriptHandler { }
            }
        }
    }

    private val host = Robolectric.buildActivity(BrowserActivity::class.java).get()
    private val pane = FrameLayout(host)
    private val created = mutableListOf<WebView>()
    private val released = mutableListOf<WebView>()
    private val requested = mutableListOf<String>()
    private val states = mutableListOf<PageState>()
    private val factory = AndroidSiteWebViews(host) { context ->
        object : WebView(context) {
            override fun loadUrl(url: String) {
                check(this in Provider.bindings)
                requested += url
                super.loadUrl(url)
            }

            override fun destroy() {
                released += this
                super.destroy()
            }
        }.also { created += it }
    }
    private val x = Network.X
    private val tabs = BrowserTabs(host, pane, factory, WebExperiments(disableScriptPause = setOf(x.id))) {
        states += it
    }

    @Before fun before() {
        Features.profiles = true
        Features.nativeMute = false
        Provider.rejectBinding = false
        Provider.rejectScript = false
        Provider.installations = 0
    }

    @After fun after() {
        tabs.destroy()
        Provider.bindings.clear()
        Provider.installed.clear()
        Provider.muted.clear()
    }

    @Test fun scriptRollbackOnlyAffectsTheRequestedSiteAndNeverDisablesNativeMute() {
        Features.nativeMute = true
        tabs.show(x)
        val first = created.single()
        assertTrue(Provider.installed.getValue(first).endsWith(",false);"))
        assertFalse(Provider.muted.getValue(first))
        tabs.show(Network.INSTAGRAM)
        val other = created.last()
        assertTrue(Provider.installed.getValue(other).endsWith(",true);"))
        assertTrue(Provider.muted.getValue(first))
        assertFalse(Provider.muted.getValue(other))
        tabs.cover(true)
        assertTrue(Provider.muted.getValue(other))
    }

    @Test fun rollbackCannotBypassScriptOrGestureProtectionWithoutNativeMute() {
        tabs.show(x)
        val view = created.single()
        assertTrue(Provider.installed.getValue(view).endsWith(",true);"))
        assertTrue(view.settings.mediaPlaybackRequiresUserGesture)
        assertTrue(Provider.muted.isEmpty())
    }

    @Test fun missingIsolationRefusesInitialSelectionAndRetryWithoutAllocating() {
        Features.profiles = false
        tabs.show(x)
        tabs.navigate(Navigation.RELOAD)
        assertTrue(states.last().error.orEmpty().contains("独立浏览会话"))
        assertTrue(created.isEmpty() && requested.isEmpty() && Provider.bindings.isEmpty())
        assertTrue(factory.accounts.retained(x).isEmpty())
    }

    @Test fun scriptFailureDestroysTheBoundViewAndRetryInstallsOnAFreshView() {
        Provider.rejectScript = true
        tabs.show(x)
        val failed = created.single()
        assertSame(failed, released.single())
        assertEquals(1, Provider.installations)
        assertTrue(requested.isEmpty())
        assertEquals(0, pane.childCount)
        assertNotNull(states.last().error)

        Provider.rejectScript = false
        tabs.navigate(Navigation.RELOAD)
        val next = created.last()
        assertNotSame(failed, next)
        assertSame(next, pane.getChildAt(0))
        assertEquals(Provider.bindings.getValue(failed), Provider.bindings.getValue(next))
        assertEquals(listOf(x.home), requested)
        assertEquals(2, Provider.installations)
        assertNull(states.last().error)
        tabs.destroy()
        assertEquals(listOf(failed, next), released)
    }

    @Test fun failedSetProfileReleasesOnlyTheCandidateAndKeepsTheOriginalAccount() {
        tabs.show(x)
        val first = created.single()
        val original = tabs.saveCurrent(x, "First").active
        tabs.cover(true)
        Provider.rejectBinding = true
        assertThrows(IllegalStateException::class.java) { tabs.switchAccount(x, null) }
        tabs.cover(false)
        assertEquals(2, created.size)
        assertSame(created.last(), released.single())
        assertEquals(1, pane.childCount)
        assertSame(first, pane.getChildAt(0))
        assertEquals(original, factory.accounts.active(x))
        assertEquals(original, Provider.bindings.getValue(first))
        assertEquals(listOf(x.home), requested)
    }
}
