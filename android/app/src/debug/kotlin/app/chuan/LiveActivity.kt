package app.chuan

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** For X, the official website owns home, lists, posts, profiles and search. */
internal fun PageState.liveSurface(login: Boolean): String = when {
    error != null -> "error"
    login -> "login"
    network == Network.X -> "web"
    loginVisible || layout == PageLayout.SAFE -> "login"
    layout == PageLayout.DETAIL -> "detail"
    else -> "web"
}

/** The debug launcher shares the existing browser package, its settings and site profiles. */
class LiveActivity : ComponentActivity(), BrowserWindow {
    private lateinit var root: FrameLayout
    private lateinit var pane: FrameLayout
    private lateinit var shell: LiveShell
    private lateinit var status: PreviewStatusBar
    private lateinit var views: AndroidSiteWebViews
    private lateinit var tabs: BrowserTabs
    private val history = XHistory()
    private val homeTab by lazy {
        XHomeShortcut(assets.open("x-home-tab.js").bufferedReader().use { it.readText() }, ::homeDocument) {
            toast("请在 X 首页选择时间线")
        }
    }
    private val profiles get() = views.accounts
    private var selected: Network? = null
    private var page: PageState? = null
    private var area = Insets.NONE
    private var ime = false
    private var foreground = false
    private var covered = false
    private var original: String? = null
    private val priorSessions = mutableSetOf<Network>()
    private var login = false
    private var surface = ""
    private var lastPageMessage = ""
    private var epoch = 0
    private val choices = mutableMapOf<String, String>()
    private val photos = mutableMapOf<String, String>()
    private var player: Triple<Any, View, WebChromeClient.CustomViewCallback>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        root = FrameLayout(this)
        root.setBackgroundColor(Color.WHITE)
        setContentView(root)
        status = PreviewStatusBar(window)
        pane = FrameLayout(this)
        root.addView(pane)
        views = AndroidSiteWebViews(this)
        Network.entries.filterTo(priorSessions) {
            runCatching { profiles.snapshot(it).active.isNotEmpty() }.getOrDefault(false)
        }
        tabs = BrowserTabs(this, pane, views, preloadNetwork = WifiPreloadNetwork(this), liveBrowser = true) { state ->
            if (state.network == selected) {
                page = state
                renderPage(state)
            }
        }
        try {
            shell = LiveShell(this, ::command)
        } catch (failure: BrowserError) {
            toast(failure.message.orEmpty())
            finish()
            return
        }
        root.addView(shell)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            area = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            ime = insets.isVisible(WindowInsetsCompat.Type.ime())
            status.insets = area
            val density = resources.displayMetrics.density
            tabs.setInsets(ReaderInsets((area.top / density).toInt(), (area.bottom / density).toInt()))
            shell.insets(area, ime)
            layoutPage()
            insets
        }
        onBackPressedDispatcher.addCallback(this) {
            if (player != null) leaveFullscreen()
            else shell.escape {
                if (login || surface == "detail") backToReading()
                else if (!tabs.back()) finish()
            }
        }
        shell.start()
    }

    private fun send(event: JSONObject) {
        shell.send(event.put("epoch", epoch).put("site", selected?.id))
    }

    private fun command(message: JSONObject) {
        if (isDestroyed || isFinishing) return
        val action = message.optString("type")
        val site = Network.entries.find { it.id == message.optString("site") } ?: return
        try {
            when (action) {
                "ready" -> {
                    shell.insets(area, ime)
                    select(site)
                }
                "select" -> if (site != selected) select(site)
                "layout" -> if (site == selected) {
                    val modal = message.optBoolean("modal")
                    if (covered != modal) {
                        covered = modal
                        tabs.cover(covered)
                        layoutPage()
                        if (covered) {
                            homeTab.cancel()
                            publishAccounts()
                            refreshIdentity()
                        } else page?.let(::renderPage)
                    }
                    shell.routeTouches(!covered && useWebsite(), message.optJSONArray("bounds"))
                }
                "add", "account" -> if (foreground && covered && message.optInt("epoch", -1) == epoch) {
                    val id = if (action == "add") null else choices[message.optString("key")] ?: return
                    changeAccount(site, id)
                }
                else -> {
                    if (selected != site || !foreground || message.optInt("epoch", -1) != epoch) return
                    when (action) {
                        "action" -> navigate(site, message.optString("id"))
                        "visit" -> if (site == Network.X) {
                            history.find(message.optString("id"))?.let { tabs.show(site, it) }
                        }
                        "retry" -> { homeTab.cancel(); tabs.navigate(Navigation.RELOAD) }
                        "close" -> backToReading()
                        "done" -> if (surface == "login") {
                            if (login && tabs.selectedReader(site) != null) {
                                retainSession(site)
                                refreshIdentity()
                            }
                            original = null
                            login = false
                            tabs.navigate(Navigation.HOME)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            toast("暂时无法打开，请重试")
            publishAccounts()
        }
    }

    private fun navigate(site: Network, id: String) {
        when (site) {
            Network.X -> {
                homeTab.cancel()
                when (id) {
                    "for-you", "x-following" -> {
                        homeTab.request(id)
                        if (homeDocument() == null) tabs.navigate(Navigation.HOME)
                        else if (!covered) homeTab.whenReady()
                    }
                    "search" -> tabs.openXSection()
                    "profile" -> {
                        val group = profiles.snapshot(site)
                        val handle = group.saved.firstOrNull { it.id == group.active }?.handle.orEmpty()
                        if (!tabs.openXSection(handle)) toast("请先登录，等 X 显示当前账号后再试")
                    }
                    "history" -> send(JSONObject().put("type", "history").put("items", history.items()))
                }
            }
            Network.DOUYIN -> when (id) {
                "recommend" -> tabs.navigate(Navigation.HOME)
                "following" -> tabs.navigate(Navigation.DOUYIN_FOLLOWING)
                "liked" -> tabs.navigate(Navigation.DOUYIN_LIKED)
                "favorites" -> tabs.navigate(Navigation.DOUYIN_FAVORITES)
            }
            Network.INSTAGRAM -> if (id == "reels") tabs.navigate(Navigation.HOME)
            Network.XIAOHONGSHU -> if (id == "notes") tabs.navigate(Navigation.HOME)
        }
    }

    private fun select(site: Network) {
        if (original != null) backToReading()
        homeTab.cancel()
        selected = site
        original = null
        login = false
        page = null
        lastPageMessage = ""
        tabs.show(site)
        publishAccounts()
    }

    private fun homeDocument(): WebView? {
        if (!foreground || selected != Network.X) return null
        return tabs.selectedReader(Network.X)?.takeIf {
            Network.X.site(it.url.orEmpty())?.encodedPath?.trimEnd('/') == "/home"
        }
    }

    private fun useWebsite() = surface == "web" || surface == "login" || surface == "detail"

    private fun renderPage(state: PageState) {
        if (!::shell.isInitialized || isDestroyed) return
        if (state.network == Network.X) {
            history.visit(state)
            if (login && homeDocument() != null) {
                // Only the newly selected profile can finish this explicit sign-in.
                login = false
                original = null
                retainSession(Network.X)
                publishAccounts()
                refreshIdentity()
            }
            if (state.error != null || state.layout != PageLayout.FEED) homeTab.cancel()
        }
        val next = state.liveSurface(login)
        val signature = listOf(state.network.id, epoch, next, state.layout == PageLayout.VIDEO,
            state.error, state.host, state.loginVisible).joinToString()
        if (signature != lastPageMessage) {
            lastPageMessage = signature
            surface = next
            layoutPage()
            // Wait for the trusted UI's hit regions before passing touches to a new page.
            shell.routeTouches(false, null)
            send(JSONObject().put("type", "page").put("surface", next).put("host", state.host)
                .put("error", state.error).put("video", state.layout == PageLayout.VIDEO))
        }
        if (!covered && state.network == Network.X && !state.waitingForContent) homeTab.whenReady()
    }

    private fun layoutPage() {
        val video = page?.layout == PageLayout.VIDEO && surface == "web"
        val header = if (surface == "login" || surface == "detail") 52 else 0
        // A direct X login redirect has no Chuan header, but its fixed submit button
        // still needs to sit above the dock until the keyboard opens.
        val signIn = selected == Network.X && page?.loginVisible == true
        val bottom = if (!ime && (header > 0 || signIn)) 88 else 0
        val density = resources.displayMetrics.density
        pane.setPadding(area.left, if (video) 0 else area.top + (header * density).toInt(),
            area.right, if (video || ime) 0 else area.bottom + (bottom * density).toInt())
        pane.importantForAccessibility = if (useWebsite() && !covered) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        pane.alpha = if (useWebsite()) 1f else 0f
    }

    private fun key(id: String): String = choices.entries.find { it.value == id }?.key
        ?: "local-${choices.size}".also { choices[it] = id }

    private fun publishAccounts() {
        val book = JSONObject()
        for (site in Network.entries) {
            val snapshot = profiles.snapshot(site)
            val saved = JSONArray()
            for (row in snapshot.saved) {
                saved.put(JSONObject().put("handle", key(row.id)).put("name", row.nickname)
                    .put("label", row.handle).put("photo", photos[row.id]))
            }
            book.put(site.id, JSONObject().put("saved", saved)
                .put("active", if (snapshot.currentSaved) key(snapshot.active) else JSONObject.NULL)
                .put("addLabel", if (snapshot.saved.isNotEmpty() && !snapshot.currentSaved) "继续登录" else "添加账号"))
        }
        send(JSONObject().put("type", "book").put("book", book))
    }

    private fun refreshIdentity() {
        val site = selected ?: return
        val view = tabs.selectedReader(site) ?: return
        val id = profiles.snapshot(site).active
        val stamp = epoch
        val address = view.url
        views.readerScripts.readAccount(view, site, identityOnly = true) { raw ->
            lifecycleScope.launch {
                val badge = withContext(Dispatchers.Default) { profiles.parseBadge(raw) }
                if (stamp != epoch || site != selected || view !== tabs.selectedReader(site) ||
                    view.url != address || id != profiles.snapshot(site).active) return@launch
                if (badge != null && badge.name.isNotBlank()) {
                    profiles.refresh(site, id, badge)
                    if (badge.photo != null) photos[id] = "data:image/jpeg;base64," + badge.photo
                }
                publishAccounts()
            }
        }
    }

    // A page can omit the account name. Preserve the local profile under a neutral
    // label that can be replaced by the site's own navigation identity later.
    private fun retainSession(site: Network) {
        val info = profiles.snapshot(site)
        if (!info.currentSaved && info.active.isNotEmpty()) {
            val label = site.title + " 会话 " + (info.saved.size + 1)
            profiles.refresh(site, info.active, BrowserProfiles.Badge(label, "", null, -1))
            publishAccounts()
        }
    }

    private fun changeAccount(site: Network, id: String?) {
        val before = profiles.snapshot(site)
        if (id != null && before.saved.none { it.id == id }) return
        if (id != null && before.active == id) return
        if (site != selected) select(site)
        if (id == null && before.saved.isEmpty() && (site in priorSessions || tabs.selectedReader(site) != null)) {
            retainSession(site)
        }
        val group = profiles.snapshot(site)
        original = when {
            id != null -> null
            group.currentSaved -> group.active
            else -> original ?: group.saved.firstOrNull()?.id
        }
        login = id == null
        homeTab.cancel()
        if (site == Network.X) history.clear()
        epoch++
        send(JSONObject().put("type", "reset"))
        try {
            when {
                id != null -> tabs.switchAccount(site, id)
                group.currentSaved -> tabs.addAccount(site)
                else -> tabs.showSignIn(site)
            }
        } catch (e: Exception) {
            original = null
            login = false
            lastPageMessage = ""
            page?.let(::renderPage)
            throw e
        }
        publishAccounts()
    }

    private fun backToReading() {
        val site = selected ?: return
        val restore = original
        original = null
        login = false
        if (restore != null && profiles.snapshot(site).active != restore) {
            tabs.cover(true)
            try { changeAccount(site, restore) } finally { tabs.cover(covered) }
        } else if (page?.layout == PageLayout.DETAIL && tabs.back()) return
        else if (homeDocument() != null) page?.let(::renderPage)
        else tabs.navigate(Navigation.HOME)
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    override fun markDisplayed(kind: String) = Unit

    override fun enterFullscreen(owner: Any, custom: View, callback: WebChromeClient.CustomViewCallback) {
        if (!useWebsite() || player != null) return callback.onCustomViewHidden()
        player = Triple(owner, custom, callback)
        custom.setBackgroundColor(Color.BLACK)
        root.addView(custom, FrameLayout.LayoutParams(-1, -1))
        WindowCompat.getInsetsController(window, root).hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun leaveFullscreen(owner: Any?, notifyOwner: Boolean) {
        val previous = player ?: return
        if (owner != null && previous.first !== owner) return
        player = null
        root.removeView(previous.second)
        WindowCompat.getInsetsController(window, root).show(WindowInsetsCompat.Type.systemBars())
        if (notifyOwner) previous.third.onCustomViewHidden()
    }

    override fun onResume() {
        super.onResume()
        if (!::shell.isInitialized) return
        foreground = true
        status.start()
        shell.onResume()
        tabs.pause(false)
        page?.let(::renderPage)
    }

    override fun onPause() {
        foreground = false
        status.stop()
        homeTab.cancel()
        tabs.pause(true)
        if (::shell.isInitialized) shell.onPause()
        super.onPause()
    }

    override fun onStop() { tabs.stopped(true); super.onStop() }
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::tabs.isInitialized) tabs.trimMemory(level)
    }
    override fun onDestroy() {
        homeTab.cancel()
        history.clear()
        tabs.destroy()
        leaveFullscreen()
        if (::shell.isInitialized) {
            root.removeView(shell)
            shell.close()
        }
        super.onDestroy()
    }
}
