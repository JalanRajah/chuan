package app.chuan

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import android.util.Base64
import android.view.View
import android.webkit.DownloadListener
import android.webkit.RenderProcessGoneDetail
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowWebView
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/** Drive callbacks explicitly to reproduce orderings a normal successful navigation misses. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], manifest = Config.NONE)
@Suppress("DEPRECATION")
class BrowserEngineTest {
    private val activity = Robolectric.buildActivity(BrowserActivity::class.java).get()
    private var peak = 0
    private var failAttach = false
    private var failRevocation = false
    private var supportMute = true
    private var failMuteQuery = false
    private var failRetentionQuery = false
    private var lowRamDevice = false
    private val pane = object : FrameLayout(activity) {
        override fun onViewAdded(child: View) {
            super.onViewAdded(child)
            peak = maxOf(peak, childCount)
            check(!failAttach)
        }
    }
    private val muted = mutableMapOf<WebView, Boolean>()
    private val states = mutableListOf<PageState>()
    private var failLoad = false
    private var failConfiguration = false
    private var loads = 0
    private var destroyed = 0
    private var mutedAtCreation: Boolean? = null
    private var focusedEditor: WebView? = null
    private val gone = mutableSetOf<WebView>()
    private var callsAfterDeath = 0
    private val bound = mutableMapOf<WebView, String>()
    private val views = object : SiteWebViews {
        override val accounts = BrowserProfiles(activity.getSharedPreferences("engine", Context.MODE_PRIVATE))
        override fun create(network: Network, profile: String?): WebView {
            if (pane.childCount > 0) mutedAtCreation = muted[pane.getChildAt(0)]
            return object : WebView(activity) {
                // The detached test pane has no Android window to dispatch real input focus.
                override fun hasFocus() = this === focusedEditor || super.hasFocus()
                override fun clearFocus() {
                    if (this === focusedEditor) focusedEditor = null
                    super.clearFocus()
                }
                override fun getUrl(): String? {
                    if (this in gone) callsAfterDeath++
                    return super.getUrl()
                }
                override fun stopLoading() {
                    if (this in gone) callsAfterDeath++
                    super.stopLoading()
                }
                override fun onPause() {
                    if (this in gone) callsAfterDeath++
                    super.onPause()
                }
                override fun loadUrl(url: String) {
                    loads++
                    check(!failLoad)
                    super.loadUrl(url)
                }
                override fun setDownloadListener(listener: DownloadListener?) {
                    check(!failConfiguration)
                    super.setDownloadListener(listener)
                }
                override fun destroy() {
                    destroyed++
                    super.destroy()
                }
            }.also { bound[it] = profile ?: accounts.active(network) }
        }
        override fun reset(network: Network) = accounts.forgetActive(network)
        override val canMute get() = supportMute.also { check(!failMuteQuery) }
        override val canRetainAccount get() = super.canRetainAccount.also { check(!failRetentionQuery) }
        override val lowRam get() = lowRamDevice
        override fun mute(view: WebView, muted: Boolean) {
            if (view in gone) callsAfterDeath++
            check(!failRevocation || !muted || this@BrowserEngineTest.muted[view] != false)
            this@BrowserEngineTest.muted[view] = muted
        }
    }
    private var tabs = BrowserTabs(activity, pane, views) { states += it }
    private val x = Network.X
    private val ig = Network.INSTAGRAM
    private val post = PostLink.parse("https://x.com/test/status/123")!!
    private fun active() = (0 until pane.childCount).map { pane.getChildAt(it) as WebView }
        .single { it.visibility == View.VISIBLE }

    private fun commit(): WebView = active().apply {
        val address = shadowOf(this).lastLoadedUrl
        webViewClient.onPageStarted(this, address, null)
        webViewClient.onPageFinished(this, address)
    }

    @Test fun selectingASavedBackgroundProfileDoesNotLoadItOrReplaceTheReadingPage() {
        tabs.show(ig)
        commit()
        val first = tabs.saveCurrent(ig, "One").active
        tabs.cover(true)
        tabs.switchAccount(ig, null)
        tabs.cover(false)
        val oldPage = commit()
        val second = tabs.saveCurrent(ig, "Two").active
        tabs.show(x)
        val visible = commit()
        val current = tabs.saveCurrent(x, "X").active
        val profiles = views.accounts
        val before = loads
        assertTrue(runCatching { tabs.selectSavedAccount(ig, first) }.isFailure)
        tabs.cover(true)
        assertTrue(runCatching { tabs.selectSavedAccount(ig, current) }.isFailure)
        assertEquals(second, profiles.snapshot(ig).active)
        tabs.selectSavedAccount(ig, first)
        assertNull(oldPage.parent)
        assertEquals(first, profiles.snapshot(ig).active)
        assertEquals(current, profiles.snapshot(x).active)
        assertEquals(before, loads)
        tabs.cover(false)
        assertSame(visible, active())
        tabs.show(ig)
        assertEquals(first, bound[commit()])
    }

    private fun nextAccount() {
        tabs.cover(true)
        tabs.switchAccount(x, null)
        tabs.cover(false)
        commit()
    }

    private fun options(limit: Boolean = false, recover: Boolean = false) {
        tabs.destroy()
        tabs = BrowserTabs(activity, pane, views, WebExperiments(limit, recover)) { states += it }
    }

    private fun advance(seconds: Long = 0) {
        shadowOf(Looper.getMainLooper()).idleFor(seconds, TimeUnit.SECONDS)
    }

    private fun exit(view: WebView, crash: Boolean = false) {
        val client = view.webViewClient
        gone += view
        val detail = object : RenderProcessGoneDetail() {
            override fun didCrash() = crash
            override fun rendererPriorityAtExit() = 0
        }
        assertTrue(client.onRenderProcessGone(view, detail))
        assertEquals(0, callsAfterDeath)
    }

    @After fun close() = tabs.destroy()

    @Test fun viewingPlatformAccountsDoesNotLoadAnotherPageOrAlterProfiles() {
        tabs.show(x)
        val visible = commit()
        tabs.saveCurrent(x, "X account")
        views.accounts.save(ig, "IG account")
        val settings = activity.getSharedPreferences("engine", Context.MODE_PRIVATE)
        val original = settings.all.toMap()
        val pageLoads = loads
        val directory = mutableMapOf<Network, AccountList>()
        tabs.cover(true)
        val stop = tabs.observePlatformAccounts(Network.entries) { site, list -> directory[site] = list }
        assertEquals(setOf(ig, x, Network.DOUYIN, Network.XIAOHONGSHU), directory.keys)
        assertEquals("IG account", directory.getValue(ig).saved.single().nickname)
        assertEquals("X account", directory.getValue(x).saved.single().nickname)
        assertTrue(directory.getValue(Network.DOUYIN).saved.isEmpty())
        assertTrue(directory.getValue(Network.XIAOHONGSHU).saved.isEmpty())
        stop()
        directory.clear()
        advance(1)
        assertTrue(directory.isEmpty())
        assertEquals(original, settings.all)
        assertEquals(pageLoads, loads)
        assertSame(visible, active())
    }

    @Test fun newAccountReleasesAnUnusableSpareBeforeCreatingItsReplacement() {
        listOf(ig, Network.DOUYIN, Network.XIAOHONGSHU, x).forEach { tabs.show(it); commit() }
        tabs.saveCurrent(x, "one")
        nextAccount()
        tabs.saveCurrent(x, "two")
        nextAccount()
        assertEquals(5, peak)
        assertEquals(5, pane.childCount)
        tabs.trimMemory()
        assertEquals(4, pane.childCount)
        assertEquals(views.accounts.active(x), bound[active()])
    }

    @Test fun oldPageIsMutedBeforeANewPlatformIsCreated() {
        tabs.show(ig)
        val old = commit()
        tabs.show(x)
        assertEquals(true, mutedAtCreation)
        assertEquals(true, muted[old])
    }

    @Test fun synchronousLoadFailureIsRetryableAndDoesNotLeakAView() {
        failLoad = true
        tabs.show(x, post)
        assertNotNull(states.last().error)
        assertEquals(0, pane.childCount)
        assertEquals(1, destroyed)
        failLoad = false
        tabs.navigate(Navigation.RELOAD)
        assertEquals(2, loads)
        assertEquals(post.url, shadowOf(active()).lastLoadedUrl)
        commit()
        assertEquals(post, states.last().post)
    }

    @Test fun failureAfterBindingBeforeAttachmentReleasesTheUnpublishedView() {
        failConfiguration = true
        tabs.show(x)
        tabs.destroy()
        assertNotNull(states.last().error)
        assertEquals(0, pane.childCount)
        assertEquals(1, destroyed)
    }

    @Test fun aFailingFeatureQueryDoesNotPreventCleanupOrAnExplicitRetry() {
        failMuteQuery = true
        tabs.show(x)
        assertNotNull(states.last().error)
        assertEquals(0, pane.childCount)
        assertEquals(1, destroyed)
        failMuteQuery = false
        tabs.navigate(Navigation.RELOAD)
        commit()
        assertNull(states.last().error)
        assertEquals(1, pane.childCount)
    }

    @Test fun optionalSpareFailureAfterActivationStillFinishesTheAccountSwitch() {
        tabs.show(x)
        val old = commit()
        val first = tabs.saveCurrent(x, "one").active
        failRetentionQuery = true
        nextAccount()
        assertNull(old.parent)
        assertEquals(1, pane.childCount)
        assertEquals(1, destroyed)
        assertNotEquals(first, bound[active()])
        assertEquals(views.accounts.active(x), bound[active()])
    }

    @Test fun spaHistorySuppliesOnlyTheCanonicalPostWhenTheRendererExits() {
        tabs.show(x)
        val view = commit()
        val path = post.url + "?s=private#fragment"
        view.loadUrl(path)
        view.webViewClient.doUpdateVisitedHistory(view, path, false)
        assertEquals(post, states.last().post)
        tabs.pause(true)
        exit(view)
        tabs.pause(false)
        tabs.navigate(Navigation.RELOAD)
        assertEquals(post.url, shadowOf(active()).lastLoadedUrl)
        assertEquals(bound[view], bound[active()])
        assertEquals(1, destroyed)
    }

    @Test fun resumingWhileCoveredKeepsAudioMuted() {
        tabs.show(ig)
        val view = commit()
        tabs.cover(true)
        tabs.pause(true)
        tabs.pause(false)
        assertEquals(true, muted[view])
        tabs.cover(false)
        assertEquals(false, muted[view])
    }

    @Test fun oldFinishCannotPublishAStalePostEvenWhileViewUrlIsBehind() {
        tabs.show(x, post)
        val view = commit()
        view.webViewClient.onPageStarted(view, x.home, null)
        view.webViewClient.onPageFinished(view, post.url)
        assertTrue(states.last().waitingForContent)
        assertNull(states.last().post)
    }

    @Test fun allTwelveDirectedWarmRoutesReuseTheirOriginalViewAndDocument() {
        val original = Network.entries.associateWith { tabs.show(it); commit() }
        for (from in Network.entries) for (to in Network.entries) {
            if (from == to) continue
            tabs.show(from)
            tabs.show(to)
            assertSame(original[to], active())
            assertEquals(listOf(active()), muted.filterValues { !it }.keys.toList())
        }
        assertEquals(4, loads)
        assertEquals(0, destroyed)
    }

    @Test fun partialAttachmentIsRolledBackAndDestroyIgnoresAllLateCallbacks() {
        failAttach = true
        tabs.show(x)
        assertEquals(1, destroyed)
        assertEquals(0, pane.childCount)
        failAttach = false
        tabs.navigate(Navigation.RELOAD)
        val view = commit()
        val client = view.webViewClient
        val chrome = view.webChromeClient!!
        val count = states.size
        tabs.destroy()
        tabs.destroy()
        gone += view
        client.onPageStarted(view, post.url, null)
        client.onPageCommitVisible(view, post.url)
        client.onPageFinished(view, post.url)
        client.doUpdateVisitedHistory(view, post.url, false)
        chrome.onProgressChanged(view, 100)
        advance(35)
        assertEquals(0, callsAfterDeath)
        assertEquals(count, states.size)
        assertEquals(2, destroyed)
        assertEquals(0, pane.childCount)
    }

    @Test fun newIdentitySurvivesAnInitialLoadExceptionAfterActivation() {
        tabs.show(x)
        val old = commit()
        val original = tabs.saveCurrent(x, "one").active
        tabs.cover(true)
        failLoad = true
        tabs.switchAccount(x, null)
        val replacement = views.accounts.active(x)
        assertNotEquals(original, replacement)
        assertNotNull(states.last().error)
        assertTrue(muted.getValue(old))
        // A navigation badge already read from the outgoing document can arrive after activation.
        val expected = views.accounts.list(x)
        views.accounts.refresh(x, original, BrowserProfiles.Badge("Late", "@late", "stale", 8))
        assertEquals(expected, views.accounts.list(x))
        assertEquals(replacement, expected.active)
        assertNull(expected.saved.single().unread)
        tabs.cover(false)
        failLoad = false
        tabs.navigate(Navigation.RELOAD)
        assertEquals(replacement, bound[commit()])
        assertEquals(original, bound[old])
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun aLateAvatarDecodeCannotRepopulateTheCacheAfterSwitchCloseAndTrim() {
        tabs.show(x)
        commit()
        val id = tabs.saveCurrent(x, "one").active
        val bytes = ByteArrayOutputStream()
        Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, bytes)
        val thumb = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
        activity.getSharedPreferences("engine", Context.MODE_PRIVATE).edit()
            .putString("avatar:$id", thumb).commit()
        tabs.cover(true)
        val before = views.accounts.list(x)
        val working = views.accounts.avatars
        tabs.switchAccount(x, null)
        tabs.cover(false)
        tabs.trimMemory()
        // Finish the captured worker step even though the original Job has been cancelled.
        assertNotNull(views.accounts.withAvatars(before, working).saved.single().avatar)
        assertNotSame(working, views.accounts.avatars)
        assertEquals(0, views.accounts.avatars.size())
        val after = views.accounts.list(x)
        assertNotEquals(id, after.active)
        assertNull(after.saved.single().avatar)
    }

    @Test fun noNativeMuteRequiresGesturesAndForbidsAnAccountSpare() {
        supportMute = false
        tabs.show(x)
        val old = commit()
        assertTrue(old.settings.mediaPlaybackRequiresUserGesture)
        tabs.saveCurrent(x, "one")
        nextAccount()
        assertNull(old.parent)
        assertEquals(1, pane.childCount)
        assertTrue(muted.isEmpty())
    }

    @Test fun providerFailureWhenRevokingAudioCannotLeaveALiveHiddenPlayer() {
        tabs.show(x, post)
        val old = commit()
        failRevocation = true
        tabs.show(ig)
        assertNull(old.parent)
        assertEquals(1, destroyed)
        assertEquals(ig, states.last().network)
        assertEquals(1, pane.childCount)
        failRevocation = false
        tabs.show(x)
        assertEquals(post.url, shadowOf(active()).lastLoadedUrl)
    }

    @Test fun aSpareRedirectingToLoginIsEvictedInsteadOfBeingReused() {
        tabs.show(x)
        val old = commit()
        val first = tabs.saveCurrent(x, "one").active
        nextAccount()
        val current = active()
        old.webViewClient.onPageStarted(old, "https://x.com/i/flow/login", null)
        advance()
        assertNull(old.parent)
        assertSame(current, active())
        tabs.cover(true)
        tabs.switchAccount(x, first)
        tabs.cover(false)
        assertNotSame(old, active())
        assertEquals(first, bound[active()])
    }

    @Test fun briefBackgroundAndRepeatedTrimSignalsDoNotEvictOnReturn() {
        Network.entries.forEach { tabs.show(it); commit() }
        tabs.stopped(true)
        tabs.trimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        advance(29)
        tabs.stopped(false)
        advance(10)
        tabs.pause(false)
        assertEquals(4, pane.childCount)
        assertEquals(0, destroyed)
        tabs.stopped(true)
        advance(20)
        tabs.stopped(true)
        advance(10)
        assertEquals(1, pane.childCount)
        tabs.pause(false)
        assertEquals(4, loads)
    }

    @Test fun softTrimProtectsLoginUntilStrongPressureAndNeverReplaysTheChallenge() {
        tabs.show(x)
        val first = commit()
        val login = "https://x.com/i/flow/challenge?token=private"
        first.loadUrl(login)
        first.webViewClient.onPageStarted(first, login, null)
        first.webViewClient.onPageFinished(first, login)
        tabs.show(ig)
        commit()
        tabs.show(Network.DOUYIN)
        val player = commit()
        tabs.stopped(true)
        advance(31)
        assertEquals(2, pane.childCount)
        assertNotNull(first.parent)
        tabs.trimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        assertEquals(1, pane.childCount)
        assertNotNull(player.parent)
        tabs.pause(false)
        tabs.show(x)
        assertEquals(x.home, shadowOf(active()).lastLoadedUrl)
        assertEquals(bound[first], bound[active()])
    }

    @Test fun anEditorSurvivesTimedBackgroundTrimWithoutStealingFocus() {
        tabs.show(x)
        val editor = commit()
        shadowOf(editor).setHitTestResult(ShadowWebView.createHitTestResult(WebView.HitTestResult.EDIT_TEXT_TYPE, ""))
        focusedEditor = editor
        assertTrue(editor.hasFocus())
        tabs.show(ig)
        val visible = commit()
        assertFalse(editor.hasFocus())
        tabs.stopped(true)
        advance(31)
        assertNotNull(editor.parent)
        assertNotNull(visible.parent)
        assertTrue(muted.getValue(editor))
        tabs.pause(false)
        tabs.show(x)
        assertSame(editor, active())
        assertEquals(2, loads)
    }

    @Test fun runningLowUsesSelectionOrderNotBackgroundCallbacksAndCriticalKeepsCurrent() {
        tabs.show(x, post)
        val first = commit()
        tabs.show(ig)
        val second = commit()
        tabs.show(Network.XIAOHONGSHU)
        val third = commit()
        first.webViewClient.onPageFinished(first, post.url)
        tabs.trimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertNull(first.parent)
        assertNotNull(second.parent)
        tabs.trimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        assertSame(third, active())
        assertEquals(1, pane.childCount)
        tabs.show(x)
        assertEquals(post.url, shadowOf(active()).lastLoadedUrl)
    }

    @Test fun strongestPressureRebuildsTheCurrentPostOnlyAfterReturn() {
        tabs.show(x, post)
        val view = commit()
        tabs.stopped(true)
        tabs.trimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        assertEquals(0, pane.childCount)
        advance(60)
        assertEquals(1, loads)
        tabs.pause(false)
        assertEquals(2, loads)
        assertEquals(post.url, shadowOf(active()).lastLoadedUrl)
        assertEquals(bound[view], bound[active()])
    }

    @Test fun lowRamBudgetIsOptionalAndIndependentOfTheSpareRule() {
        lowRamDevice = true
        options(limit = false)
        Network.entries.forEach { tabs.show(it); commit() }
        assertEquals(4, pane.childCount)
        options(limit = true)
        peak = 0
        Network.entries.forEach { tabs.show(it); commit() }
        assertEquals(2, pane.childCount)
        assertEquals(2, peak)
        val requests = loads
        tabs.show(Network.XIAOHONGSHU)
        assertEquals(requests, loads)
    }

    @Test fun eachRendererCallbackCleansOnlyItsOwnerAndHiddenPagesWaitForSelection() {
        options(recover = true)
        tabs.show(x, post)
        val first = commit()
        tabs.show(ig)
        val second = commit()
        tabs.show(Network.DOUYIN)
        val player = commit()
        val count = states.size
        exit(first)
        assertSame(player, active())
        assertNotNull(second.parent)
        exit(second)
        advance()
        assertEquals(1, pane.childCount)
        assertEquals(2, destroyed)
        assertEquals(count, states.size)
        tabs.show(x)
        assertEquals(post.url, shadowOf(active()).lastLoadedUrl)
        assertEquals(bound[first], bound[active()])
    }

    @Test fun automaticRecoveryHasOneBudgetAcrossReplacementViewsAndRequiresTheSameIdentity() {
        options(recover = true)
        tabs.show(x, post)
        val first = commit()
        exit(first)
        assertEquals(0, pane.childCount)
        advance()
        val replacement = commit()
        assertNotSame(first, replacement)
        assertEquals(bound[first], bound[replacement])
        assertEquals(post.url, shadowOf(replacement).lastLoadedUrl)
        exit(replacement)
        advance()
        assertEquals(2, loads)
        assertEquals(0, pane.childCount)
        assertNotNull(states.last().error)
        tabs.navigate(Navigation.RELOAD)
        advance(60)
        exit(commit())
        advance()
        assertEquals(4, loads)
    }

    @Test fun crashesBackgroundLoginAndUncommittedLoadsNeverScheduleAutomaticRecovery() {
        options(recover = true)
        tabs.show(x)
        exit(commit(), crash = true)
        advance()
        assertEquals(0, pane.childCount)
        tabs.navigate(Navigation.RELOAD)
        val view = commit()
        tabs.pause(true)
        exit(view)
        tabs.pause(false)
        advance()
        assertEquals(0, pane.childCount)
        tabs.navigate(Navigation.RELOAD)
        val login = active()
        val path = "https://x.com/i/flow/login?from=challenge"
        login.loadUrl(path)
        login.webViewClient.onPageStarted(login, path, null)
        login.webViewClient.onPageCommitVisible(login, path)
        exit(login)
        advance()
        assertEquals(0, pane.childCount)
        tabs.navigate(Navigation.RELOAD)
        assertEquals(x.home, shadowOf(active()).lastLoadedUrl)
        exit(active())
        advance()
        assertEquals(0, pane.childCount)
    }

    @Test fun losingTheSpareDoesNotRecreateItOrChangeTheActiveAccount() {
        options(recover = true)
        tabs.show(x)
        val spare = commit()
        val previous = tabs.saveCurrent(x, "one").active
        nextAccount()
        val visible = active()
        val id = views.accounts.active(x)
        val published = states.size
        exit(spare)
        advance(61)
        assertEquals(1, destroyed)
        assertSame(visible, active())
        assertEquals(2, loads)
        assertEquals(published, states.size)
        assertEquals(id, views.accounts.active(x))
        tabs.cover(true)
        tabs.switchAccount(x, previous)
        tabs.cover(false)
        assertNotSame(spare, active())
        assertEquals(previous, bound[active()])
    }

    @Test fun aRendererWithoutAKnownProfileRequiresManualRetry() {
        tabs.destroy()
        val unknown = object : SiteWebViews by views {
            override fun activeProfile(network: Network): String? = null
        }
        tabs = BrowserTabs(activity, pane, unknown, WebExperiments(recoverRenderer = true)) { states += it }
        tabs.show(x, post)
        exit(commit())
        advance(61)
        assertEquals(0, pane.childCount)
        assertEquals(1, loads)
        assertNotNull(states.last().error)
    }

    @Test fun queuedRecoveryIsCancelledByNewIntentOrLifecycleEvenOnImmediateReturn() {
        options(recover = true)
        tabs.show(x)
        exit(commit())
        tabs.show(ig)
        advance()
        assertEquals(1, pane.childCount)
        assertEquals(ig, states.last().network)
        exit(commit())
        tabs.cover(true)
        tabs.cover(false)
        advance()
        assertEquals(0, pane.childCount)
        tabs.show(x)
        exit(commit())
        tabs.pause(true)
        tabs.pause(false)
        advance()
        assertEquals(0, pane.childCount)
        tabs.show(x)
        exit(commit())
        tabs.reset(x)
        advance()
        assertEquals(0, pane.childCount)
        tabs.show(x)
        exit(commit())
        tabs.destroy()
        advance()
        assertEquals(0, pane.childCount)
    }

    @Test fun anAccountChangeDiscardsTheRetiredPostAndCancelsPendingAutoRestore() {
        options(recover = true)
        tabs.show(x, post)
        val first = commit()
        tabs.saveCurrent(x, "first")
        exit(first)
        val newProfile = views.accounts.target(x, null)
        views.accounts.activate(x, newProfile)
        advance()
        assertEquals(0, pane.childCount)
        tabs.navigate(Navigation.RELOAD)
        assertEquals(newProfile, bound[active()])
        assertEquals(x.home, shadowOf(active()).lastLoadedUrl)
    }

    @Test fun aCoveredOrHiddenPageDoesNotConsumeItsSlowLoadingBudget() {
        tabs.show(x)
        val first = active()
        advance(6)
        tabs.show(ig)
        commit()
        advance(20)
        tabs.show(x)
        tabs.cover(true)
        advance(30)
        tabs.cover(false)
        advance(5)
        assertFalse(states.last().slowLoading)
        advance(1)
        assertTrue(states.last().slowLoading)
        assertEquals(2, loads)
        tabs.navigate(Navigation.RELOAD)
        assertSame(first, active())
        assertEquals(3, loads)
        assertFalse(states.last().slowLoading)
        advance(11)
        assertFalse(states.last().slowLoading)
        commit()
        advance(12)
        assertFalse(states.last().slowLoading)
    }

    @Test fun onlyTheSelectedPageReceivesInsetsAndQueuedProgressCannotPublishAfterHiding() {
        tabs.show(Network.DOUYIN)
        val player = commit()
        val chrome = player.webChromeClient!!
        chrome.onProgressChanged(player, 30)
        chrome.onProgressChanged(player, 51)
        tabs.show(x)
        commit()
        val count = states.size
        tabs.setInsets(ReaderInsets(33, 14))
        assertNull(shadowOf(player).lastEvaluatedJavascript)
        advance(1)
        assertEquals(count, states.size)
        tabs.show(Network.DOUYIN)
        assertTrue(shadowOf(player).lastEvaluatedJavascript.contains("33px"))
        assertEquals(2, loads)
    }

    @Test fun severePressureOnAChallengeRequiresAnExplicitReturnToTheSite() {
        tabs.show(x)
        val login = "https://x.com/i/flow/challenge?token=private"
        val view = active()
        view.loadUrl(login)
        view.webViewClient.onPageStarted(view, login, null)
        view.webViewClient.onPageFinished(view, login)
        tabs.stopped(true)
        tabs.trimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        tabs.pause(false)
        advance()
        assertEquals(0, pane.childCount)
        assertNotNull(states.last().error)
        tabs.navigate(Navigation.RELOAD)
        assertEquals(x.home, shadowOf(active()).lastLoadedUrl)
    }

    @Test fun onlyTheOwningTabCanCloseFullscreenAndDeathSendsNoCallbackToTheRenderer() {
        tabs.destroy()
        val host = Robolectric.buildActivity(BrowserActivity::class.java).create()
        tabs = BrowserTabs(host.get(), pane, views) { states += it }
        try {
            tabs.show(ig)
            val first = commit()
            val video = View(host.get())
            var calls = 0
            first.webChromeClient!!.onShowCustomView(video) { calls++ }
            assertNotNull(video.parent)
            tabs.show(x)
            assertEquals(1, calls)
            assertNull(video.parent)
            val next = commit()
            next.webChromeClient!!.onShowCustomView(video) { calls++ }
            first.webChromeClient!!.onHideCustomView()
            assertNotNull(video.parent)
            exit(next)
            assertNull(video.parent)
            assertEquals(1, calls)
        } finally {
            tabs.destroy()
            host.destroy()
        }
    }
}
