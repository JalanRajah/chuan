package app.chuan

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.UUID

/** Keep profile binding and native media controls separate from tab navigation. */
internal interface SiteWebViews {
    fun create(network: Network): WebView
    fun reset(network: Network)
    val canMute: Boolean
    fun mute(view: WebView, muted: Boolean)
}

internal class AndroidSiteWebViews(private val activity: BrowserActivity) : SiteWebViews {
    private val prefs = activity.getSharedPreferences("browser-profiles", Context.MODE_PRIVATE)
    private var cleaned = false

    private fun cleanOldProfiles() {
        if (cleaned || !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        // Only a new process can discard a profile used before the last sign-out.
        val profiles = ProfileStore.getInstance()
        val active = Network.entries.mapNotNull { prefs.getString(it.id, null) }
        for (name in profiles.allProfileNames) {
            if (name.matches(Regex("chuan-browser-(ig|x)-[0-9a-f-]{36}")) && name !in active)
                runCatching { profiles.deleteProfile(name) }
        }
        cleaned = true
    }

    override val canMute by lazy { WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO) }

    override fun mute(view: WebView, muted: Boolean) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) WebViewCompat.setAudioMuted(view, muted)
    }

    override fun create(network: Network): WebView {
        WebView.setWebContentsDebuggingEnabled(false)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            cleanOldProfiles()
            val name = prefs.getString(network.id, null) ?: ("chuan-browser-" + network.id + "-" +
                UUID.randomUUID()).also { saveProfile(network, it) }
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

    // KTX edit() discards commit's Boolean. Do not report a successful session change on a disk error.
    @SuppressLint("UseKtx")
    private fun saveProfile(network: Network, name: String?) {
        if (!prefs.edit().putString(network.id, name).commit()) throw BrowserError("无法保存本机配置")
    }

    override fun reset(network: Network) {
        val name = prefs.getString(network.id, null) ?: return
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            val profile = ProfileStore.getInstance().getProfile(name)
            saveProfile(network, null)
            if (profile != null) {
                val jar = profile.cookieManager
                jar.removeAllCookies { jar.flush() }
                profile.webStorage.deleteAllData()
            }
        } else throw BrowserError("当前 WebView 不支持管理独立会话")
    }
}
