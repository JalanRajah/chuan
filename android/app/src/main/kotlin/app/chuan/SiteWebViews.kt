package app.chuan

import android.app.ActivityManager
import android.content.Context
import android.os.Looper
import android.os.MessageQueue
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/** Keep profile binding and native media controls separate from tab navigation. */
internal interface SiteWebViews {
    fun create(network: Network, profile: String? = null): WebView
    val accounts: BrowserProfiles? get() = null
    fun activeProfile(network: Network): String? = accounts?.active(network)
    val readerScripts: ReaderScripts? get() = null
    fun reset(network: Network)
    val canMute: Boolean
    val lowRam: Boolean get() = false
    val canPreload: Boolean get() = canMute && !lowRam
    val canRetainAccount: Boolean get() = canMute && !lowRam
    fun mute(view: WebView, muted: Boolean)
    fun onFirstDisplay() = Unit
    fun close() = Unit
}

internal class AndroidSiteWebViews(
    private val activity: Context,
    private val allocate: (Context) -> WebView = ::WebView
) : SiteWebViews {
    override val readerScripts = ReaderScripts(activity.assets)
    private val prefs = activity.getSharedPreferences("browser-profiles", Context.MODE_PRIVATE)
    override val accounts = BrowserProfiles(prefs)
    private var cleanup: ProfileCleanup? = null

    override fun onFirstDisplay() {
        if (cleanup != null || !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        cleanup = ProfileCleanup(accounts,
            names = { ProfileStore.getInstance().allProfileNames },
            delete = { ProfileStore.getInstance().deleteProfile(it) }
        ).also { Looper.myQueue().addIdleHandler(it) }
    }

    override fun close() {
        cleanup?.let { Looper.myQueue().removeIdleHandler(it) }
    }

    // Resolve the optional operation once. Keep the provider feature check next to the call.
    private val nativeMute: ((WebView, Boolean) -> Unit)? by lazy {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) {
            { view, muted -> WebViewCompat.setAudioMuted(view, muted) }
        } else null
    }
    override val canMute get() = nativeMute != null
    override val lowRam by lazy { activity.getSystemService(ActivityManager::class.java)?.isLowRamDevice != false }
    override val canPreload: Boolean
        get() {
            if (!canMute || lowRam || !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return false
            val manager = activity.getSystemService(ActivityManager::class.java) ?: return false
            return !ActivityManager.MemoryInfo().also(manager::getMemoryInfo).lowMemory
        }

    private val multiProfile by lazy {
        webTrace("provider") { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }
    }

    override fun activeProfile(network: Network): String {
        if (!multiProfile) throw BrowserError("请更新 Android System WebView，以支持独立浏览会话")
        return accounts.active(network)
    }

    override fun mute(view: WebView, muted: Boolean) {
        nativeMute?.invoke(view, muted)
    }

    override fun create(network: Network, profile: String?): WebView {
        WebView.setWebContentsDebuggingEnabled(false)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            accounts.checkAvailable(network)
            val name = profile ?: accounts.active(network)
            require(name.startsWith("chuan-browser-" + network.id + "-"))
            ProfileCleanup.bound(name)
            val view = webTrace("webView") { allocate(activity) }
            try {
                webTrace("setProfile") { WebViewCompat.setProfile(view, name) }
                return view
            } catch (failure: Exception) {
                runCatching { view.destroy() }
                throw failure
            }
        }
        throw BrowserError("请更新 Android System WebView，以支持独立浏览会话")
    }

    override fun reset(network: Network) {
        val name = prefs.getString(network.id, null) ?: return
        accounts.checkAvailable(network)
        require(name.startsWith("chuan-browser-" + network.id + "-"))
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            ProfileCleanup.bound(name)
            val profile = ProfileStore.getInstance().getProfile(name)
            accounts.forgetActive(network)
            if (profile != null) {
                val jar = profile.cookieManager
                jar.removeAllCookies { jar.flush() }
                profile.webStorage.deleteAllData()
            }
        } else throw BrowserError("当前 WebView 不支持管理独立会话")
    }
}

/** One item per idle turn. Never load a Profile merely to decide if it can be deleted. */
internal class ProfileCleanup(
    private val accounts: BrowserProfiles,
    private val names: () -> List<String>,
    private val delete: (String) -> Unit
) : MessageQueue.IdleHandler {
    // A profile loaded by a previous Activity is still live in this browser process.
    companion object {
        private val loaded = mutableSetOf<String>()
        fun bound(name: String) { loaded.add(name) }
        private val owned = Regex("chuan-browser-(${Network.entries.joinToString("|") { it.id }})-" +
            "[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")
    }
    private val candidates by lazy { names().filter(owned::matches).iterator() }

    override fun queueIdle(): Boolean = webTrace("idleProfileCleanup") {
        try {
            if (!candidates.hasNext()) return@webTrace false
            val name = candidates.next()
            if (name !in loaded && Network.entries.none {
                accounts.checkAvailable(it)
                name in accounts.retained(it)
            }) delete(name)
            candidates.hasNext()
        } catch (_: Exception) {
            // Uncertain ownership or a busy provider: leave the remaining data alone.
            false
        }
    }
}
