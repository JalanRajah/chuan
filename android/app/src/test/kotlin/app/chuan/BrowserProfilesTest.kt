package app.chuan

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.util.Base64
import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrowserProfilesTest {
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("profiles-test", Context.MODE_PRIVATE)
    private val profiles = BrowserProfiles(prefs)
    private val ig = Network.INSTAGRAM
    private val x = Network.X

    // Android mutates the in-memory map before reporting a disk error.
    private var failures = 0
    private val faultyStore = object : SharedPreferences by prefs {
        override fun edit(): SharedPreferences.Editor {
            val editor = prefs.edit()
            return object : SharedPreferences.Editor by editor {
                override fun commit(): Boolean {
                    val result = editor.commit()
                    if (failures <= 0) return result
                    failures--
                    return false
                }
            }
        }
    }

    @Test fun platformDirectoryDoesNotCreateProfilesOrTrustAnotherSitesIds() {
        assertTrue(profiles.snapshot(ig).saved.isEmpty())
        assertTrue(prefs.all.isEmpty())
        val id = profiles.active(x)
        profiles.save(x, "已保存")
        prefs.edit().putString(ig.id, id).putString("saved:" + ig.id, id).commit()
        val before = prefs.all
        assertEquals(AccountList("", emptyList()), profiles.snapshot(ig))
        assertEquals("已保存", profiles.snapshot(x).saved.single().nickname)
        assertEquals(before, prefs.all)
    }

    @Test fun platformDirectoryUsesTheCurrentIdentityWithoutChangingSavedAccounts() {
        val id = profiles.active(x)
        val original = profiles.snapshot(x)
        val before = prefs.all
        val badge = BrowserProfiles.Badge("Nora", "@nora", null, 1)
        val visible = profiles.withVisibleAccount(original, badge, profiles.avatars)
        assertEquals(listOf(LocalAccount(id, "Nora", "@nora")), visible.saved)
        assertEquals(before, prefs.all)
        assertEquals(original, profiles.snapshot(x))
        assertTrue(profiles.snapshot(ig).saved.isEmpty())
    }

    @Test fun listingExistingProfilesKeepsSavedAccountsOnTheirOwnPlatform() {
        val first = profiles.active(ig)
        profiles.active(x)
        assertTrue(profiles.list(ig).saved.isEmpty())
        profiles.save(ig, "海边")
        val saved = prefs.all
        assertEquals("海边", profiles.list(ig).saved.single().nickname)
        assertTrue(profiles.list(x).saved.isEmpty())
        assertEquals(saved, prefs.all)
        profiles.activate(ig, profiles.target(ig, null))
        assertNotEquals(first, profiles.list(ig).active)
        assertEquals(first, profiles.list(ig).saved.single().id)
    }

    @Test fun failedActivationRestoresBothActiveAndPendingAndLeavesTheOldViewInPlace() {
        val accounts = BrowserProfiles(faultyStore)
        val activity = Robolectric.buildActivity(BrowserActivity::class.java).get()
        val pane = FrameLayout(activity)
        val tabs = BrowserTabs(activity, pane, object : SiteWebViews {
            override val accounts = accounts
            override fun create(network: Network, profile: String?) = WebView(activity)
            override fun reset(network: Network) = Unit
            override val canMute = true
            override fun mute(view: WebView, muted: Boolean) = Unit
        }) {}
        try {
            tabs.show(x)
            val old = pane.getChildAt(0)
            val original = tabs.saveCurrent(x, "first").active
            tabs.cover(true)
            failures = 1
            assertThrows(BrowserError::class.java) { tabs.switchAccount(x, null) }
            assertSame(old, pane.getChildAt(0))
            assertEquals(1, pane.childCount)
            assertEquals(original, accounts.active(x))
            assertFalse(prefs.contains("pending:x"))
            tabs.switchAccount(x, null)
            assertNotEquals(original, accounts.active(x))
            assertNotSame(old, pane.getChildAt(0))
        } finally {
            tabs.destroy()
        }
    }

    @Test fun failedRollbackFailsClosedOnlyForTheAffectedSite() {
        val accounts = BrowserProfiles(faultyStore)
        accounts.save(x, "one")
        val original = accounts.active(x)
        val another = accounts.target(x, null)
        failures = 2
        assertThrows(BrowserError::class.java) { accounts.activate(x, another) }
        assertThrows(BrowserError::class.java) { BrowserProfiles(faultyStore).active(x) }
        assertThrows(BrowserError::class.java) { accounts.save(x, "two") }
        accounts.refresh(x, original, BrowserProfiles.Badge("late", "late", null, 10))
        assertFalse(prefs.contains("handle:$original"))
        accounts.save(ig, "not affected")
        assertEquals("not affected", accounts.list(ig).saved.single().nickname)
    }

    @Test fun idleCleanupRechecksBindingsAndAllAccountReferencesBetweenCandidates() {
        val saved = profiles.active(x)
        profiles.save(x, "one")
        val pending = profiles.target(x, null)
        profiles.activate(x, pending)
        profiles.activate(x, saved)
        val active = profiles.active(ig)
        fun candidate(n: Int) = "chuan-browser-ig-00000000-0000-0000-0000-" + n.toString().padStart(12, '0')
        val removed = mutableListOf<String>()
        val queue = ProfileCleanup(profiles, {
            listOf(candidate(1), candidate(2), saved, pending, active, "Default", "unowned", candidate(3))
        }) { removed.add(it) }
        assertTrue(queue.queueIdle())
        assertEquals(listOf(candidate(1)), removed)
        ProfileCleanup.bound(candidate(2))
        while (queue.queueIdle()) Unit
        assertEquals(listOf(candidate(1), candidate(3)), removed)
    }

    @Test fun existingSessionIsReusedAndPendingLoginSurvivesSwitchingAndRestart() {
        val original = "chuan-browser-ig-00000000-0000-0000-0000-000000000001"
        prefs.edit().putString("ig", original).commit()
        assertEquals(original, profiles.active(ig))
        assertTrue(profiles.list(ig).saved.isEmpty())
        profiles.save(ig, "One")
        val another = profiles.target(ig, null)
        profiles.activate(ig, another)
        profiles.activate(ig, original)
        val next = BrowserProfiles(prefs)
        assertTrue(next.retained(ig).containsAll(listOf(original, another)))
        assertEquals(another, next.target(ig, null))
        next.activate(ig, another)
        next.save(ig, "Two")
        next.activate(ig, original)
        assertEquals(listOf("One", "Two"), BrowserProfiles(prefs).list(ig).saved.map { it.nickname })
        assertNotEquals(another, next.target(ig, null))
        assertTrue(next.list(x).saved.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { next.target(x, original) }
        assertThrows(IllegalArgumentException::class.java) { next.activate(x, original) }
        next.forgetActive(ig)
        assertEquals("Two", next.list(ig).saved.single().nickname)
        assertFalse(original in next.retained(ig))
    }

    @Test fun onlyNavigationInfoCanPromoteAProfileAndOutdatedCallbacksAreIgnored() {
        val id = profiles.active(x)
        for (value in listOf(null, "null", "[]", "{}", "{\"unread\":12}", "a".repeat(25000))) {
            profiles.refresh(x, id, profiles.parseBadge(value))
        }
        assertTrue(profiles.list(x).saved.isEmpty())
        val bytes = ByteArrayOutputStream()
        Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, bytes)
        val thumb = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
        val info = JSONObject().put("name","Nora").put("handle","@nora").put("unread", 101)
            .put("avatar", thumb).put("body","ignored")
        profiles.refresh(x, id, profiles.parseBadge(info.toString()))
        val first = profiles.list(x).saved.single()
        assertNotNull(first.avatar)
        assertEquals("Nora", first.nickname)
        assertEquals(100, first.unread)
        assertFalse(prefs.contains("body:$id"))
        profiles.save(x, "Local")
        profiles.refresh(x, id, profiles.parseBadge(info.toString()))
        assertEquals("Local", profiles.list(x).saved.single().nickname)
        profiles.refresh(x, id, profiles.parseBadge(info.put("name", "Noa").put("handle", "@another")
            .put("unread", JSONObject.NULL).put("avatar","bad-url").toString()))
        val updated = profiles.list(x).saved.single()
        assertNull(updated.unread)
        assertNull(updated.avatar)
        assertEquals("Noa", updated.nickname)
        profiles.activate(x, profiles.target(x, null))
        profiles.refresh(x, id, profiles.parseBadge("{\"name\":\"Late\"}"))
        assertEquals("Noa", profiles.list(x).saved.single().nickname)
    }

    @Test fun thumbnailsCanLoadOffTheCriticalPathAndAreReusedUntilTrimmed() {
        val id = profiles.active(ig)
        val bytes = ByteArrayOutputStream()
        Bitmap.createBitmap(88, 88, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, bytes)
        profiles.save(ig, "One")
        prefs.edit().putString("avatar:$id", Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)).commit()
        val first = profiles.list(ig)
        assertNull(first.saved.single().avatar)
        val loaded = profiles.withAvatars(first).saved.single().avatar
        assertNotNull(loaded)
        assertSame(loaded, profiles.list(ig).saved.single().avatar)
        val workerCache = profiles.avatars
        profiles.clearImages()
        assertNotNull(profiles.withAvatars(first, workerCache).saved.single().avatar)
        assertNull(profiles.list(ig).saved.single().avatar)
        assertEquals("One", profiles.list(ig).saved.single().nickname)
    }

    @Test fun platformListDoesNotPersistTheVisibleIdentityOrReuseAnotherUsersPhoto() {
        val id = profiles.active(x)
        val bytes = ByteArrayOutputStream()
        Bitmap.createBitmap(88, 88, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, bytes)
        val picture = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
        val before = prefs.all
        fun show(list: AccountList, handle: String, photo: String? = null) =
            profiles.withVisibleAccount(list, BrowserProfiles.Badge("Nora", handle, photo, 0), profiles.avatars)
        val list = show(profiles.snapshot(x), "@nora", picture)
        assertEquals(id, list.active)
        val avatar = list.saved.single().avatar
        assertNotNull(avatar)
        assertSame(avatar, show(list, "@Nora").saved.single().avatar)
        assertNull(show(list, "@other").saved.single().avatar)
        assertNull(show(list, "").saved.single().avatar)
        assertTrue(profiles.snapshot(x).saved.isEmpty())
        assertEquals(before, prefs.all)
    }

    @Test fun readingPlatformIdentityIgnoresFollowCountsAndNeverWritesPreferences() {
        val before = prefs.all
        val badge = profiles.parseBadge(JSONObject().put("name", "Nora").put("handle", "@nora")
            .put("following", "20").put("followers", "737").toString())
        assertEquals(BrowserProfiles.Badge("Nora", "@nora", null, -1), badge)
        assertEquals(before, prefs.all)
    }

    @Test fun onlyTheSelectedWebsiteGetsReboundAndAFailedBindPreservesIt() {
        val activity = Robolectric.buildActivity(BrowserActivity::class.java).get()
        val pane = FrameLayout(activity)
        val created = mutableListOf<String>()
        var reject = false
        val views = object : SiteWebViews {
            override val accounts = profiles
            override fun create(network: Network, profile: String?): WebView {
                check(!reject)
                created += profile ?: profiles.active(network)
                return WebView(activity)
            }
            override fun reset(network: Network) = Unit
            override val canMute = false
            override fun mute(view: WebView, muted: Boolean) = Unit
        }
        val tabs = BrowserTabs(activity, pane, views) {}
        try {
            tabs.show(ig)
            val other = pane.getChildAt(0)
            tabs.show(x)
            val original = pane.getChildAt(1)
            tabs.cover(true)
            val id = tabs.saveCurrent(x, "First").active
            reject = true
            assertThrows(IllegalStateException::class.java) { tabs.switchAccount(x, null) }
            assertSame(original, pane.getChildAt(1))
            assertEquals(id, profiles.active(x))
            reject = false
            tabs.switchAccount(x, null)
            assertNotEquals(id, profiles.active(x))
            assertNotSame(original, pane.getChildAt(1))
            tabs.saveCurrent(x, "Second")
            tabs.switchAccount(x, id)
            assertEquals(id, created.last())
            assertEquals(2, pane.childCount)
            assertSame(other, pane.getChildAt(0))
            assertEquals(2, profiles.list(x).saved.size)
        } finally {
            tabs.destroy()
        }
    }

    @Test fun switchingBackRestoresTheExactLoadedPageAndOnlyOneSpareSurvives() {
        val activity = Robolectric.buildActivity(BrowserActivity::class.java).get()
        val pane = FrameLayout(activity)
        val mutedViews = mutableMapOf<WebView, Boolean>()
        val views = object : SiteWebViews {
            override val accounts = profiles
            override fun create(network: Network, profile: String?) = WebView(activity)
            override fun reset(network: Network) = Unit
            override val canMute = true
            override fun mute(view: WebView, muted: Boolean) { mutedViews[view] = muted }
        }
        val tabs = BrowserTabs(activity, pane, views) {}
        fun active() = (0 until pane.childCount).map { pane.getChildAt(it) as WebView }
            .single { it.visibility == View.VISIBLE }
        fun loaded(url: String): WebView = active().apply {
            loadUrl(url)
            webViewClient.onPageStarted(this, url, null)
            webViewClient.onPageFinished(this, url)
        }
        fun switch(target: String?) {
            tabs.cover(true)
            tabs.switchAccount(x, target)
            tabs.cover(false)
        }
        try {
            tabs.show(x)
            val detail = "https://x.com/reader/status/123"
            val first = loaded(detail)
            val firstId = tabs.saveCurrent(x, "First").active
            switch(null)
            val second = loaded(x.home)
            val secondId = tabs.saveCurrent(x, "Second").active
            assertEquals(View.INVISIBLE, first.visibility)
            assertTrue(mutedViews.getValue(first))
            switch(firstId)
            assertSame(first, active())
            assertEquals(detail, first.url)
            assertFalse(mutedViews.getValue(first))
            assertTrue(mutedViews.getValue(second))
            assertEquals(2, pane.childCount)
            switch(null)
            assertEquals(2, pane.childCount)
            assertNull(second.parent)
            val login = loaded("https://x.com/i/flow/login")
            switch(firstId)
            assertNull(login.parent)
            assertSame(first, active())
            switch(secondId)
            assertNotSame(second, active())
            tabs.trimMemory()
            assertEquals(1, pane.childCount)
            assertNull(first.parent)
            assertEquals(secondId, profiles.active(x))
            assertEquals(2, profiles.list(x).saved.size)
        } finally {
            tabs.destroy()
        }
        assertEquals(0, pane.childCount)
    }
}
