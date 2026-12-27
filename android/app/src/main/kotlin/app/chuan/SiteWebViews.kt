package app.chuan

import android.app.ActivityManager
import android.content.Context
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/** Keep profile binding and native media controls separate from tab navigation. */
internal interface SiteWebViews {
    fun create(network: Network, profile: String? = null): WebView
    val accounts: BrowserProfiles? get() = null
    val readerScripts: ReaderScripts? get() = null
    fun reset(network: Network)
    val canMute: Boolean
    val canRetainAccount: Boolean get() = canMute
    fun mute(view: WebView, muted: Boolean)
}

internal class AndroidSiteWebViews(private val activity: BrowserActivity) : SiteWebViews {
    override val readerScripts = ReaderScripts(activity.assets)
    private val prefs = activity.getSharedPreferences("browser-profiles", Context.MODE_PRIVATE)
    override val accounts = BrowserProfiles(prefs)
    private var cleaned = false

    private fun cleanOldProfiles() {
        if (cleaned || !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        // Only a new process can discard a profile used before the last sign-out.
        val profiles = ProfileStore.getInstance()
        val active = Network.entries.flatMap(accounts::retained).toSet()
        val owned = Regex("chuan-browser-(${Network.entries.joinToString("|") { Regex.escape(it.id) }})-[0-9a-f-]{36}")
        for (name in profiles.allProfileNames) {
            if (name.matches(owned) && name !in active)
                runCatching { profiles.deleteProfile(name) }
        }
        cleaned = true
    }

    override val canMute by lazy { WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO) }
    override val canRetainAccount by lazy {
        canMute && activity.getSystemService(ActivityManager::class.java)?.isLowRamDevice == false
    }

    override fun mute(view: WebView, muted: Boolean) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) WebViewCompat.setAudioMuted(view, muted)
    }

    override fun create(network: Network, profile: String?): WebView {
        WebView.setWebContentsDebuggingEnabled(false)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            cleanOldProfiles()
            val name = profile ?: accounts.active(network)
            val view = WebView(activity)
            try {
                WebViewCompat.setProfile(view, name)
                return view
            } catch (failure: Exception) {
                view.destroy()
                throw failure
            }
        }
        throw BrowserError("请更新 Android System WebView，以支持独立浏览会话")
    }

    override fun reset(network: Network) {
        val name = prefs.getString(network.id, null) ?: return
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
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
