package app.chuan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Only dedicated video surfaces draw beneath the system bars. */
enum class PageLayout { SAFE, FEED, DETAIL, VIDEO }

data class PageState(
    val network: Network,
    val host: String = network.domain,
    val canBack: Boolean = false,
    val canForward: Boolean = false,
    val progress: Int = 0,
    val error: String? = null,
    val post: PostLink? = null,
    val waitingForContent: Boolean = false,
    val layout: PageLayout = PageLayout.SAFE,
    val loginVisible: Boolean = false,
    /** Set by the session after sustained foreground time without a usable document. */
    val slowLoading: Boolean = false
)

enum class Navigation { BACK, FORWARD, RELOAD, HOME, OPEN_EXTERNAL }

/** Platform code owns the actual views, cookies and navigation history. */
interface WebSession {
    fun show(network: Network, post: PostLink? = null)
    fun cover(covered: Boolean)
    fun navigate(action: Navigation)
    fun back(): Boolean
    fun reset(network: Network)
}

data class LocalAccount(
    val id: String,
    val nickname: String,
    val handle: String = "",
    val unread: Int? = null,
    val avatar: ImageBitmap? = null
)

data class AccountList(val active: String, val saved: List<LocalAccount>) {
    val currentSaved get() = saved.any { it.id == active }
}

/** One live drawer snapshot. Preserve the site's formatting, including abbreviated counts. */
data class SidebarProfile(
    val avatar: ImageBitmap? = null,
    val following: String? = null,
    val followers: String? = null
)

/** Local WebView profiles only. A null destination opens a separate sign-in session. */
interface AccountSessions {
    /** Opening a drawer must not register a session or load other accounts. */
    fun readSidebarProfile(network: Network, update: (SidebarProfile) -> Unit) = Unit
    fun readAccounts(network: Network, update: (AccountList) -> Unit)
    fun saveCurrent(network: Network, nickname: String): AccountList
    fun switchAccount(network: Network, id: String?)
}

sealed interface Panel {
    class Sidebar(val accountNetwork: Network?) : Panel {
        var profile by mutableStateOf(SidebarProfile())
            internal set
    }
    class Accounts(val network: Network) : Panel {
        var choices by mutableStateOf<AccountList?>(null)
            internal set
        var naming by mutableStateOf(false)
            internal set
    }
    data object Menu : Panel
    data object Saved : Panel
    data object About : Panel
    data class Reset(val network: Network) : Panel
    data class Editor(val link: PostLink? = null, val fromShelf: Boolean = false) : Panel
}

/** All actions and page callbacks run on the UI thread. The UI never sees login URLs or cookies. */
class BrowserController(
    private val web: WebSession,
    private val store: BookmarkStore?,
    private val scope: CoroutineScope,
    private val message: (String) -> Unit,
    networks: List<Network> = Network.entries
) {
    // The reader runs without a local library or any of the full browser's tools.
    val readingOnly = store == null
    val supportsAccounts = readingOnly && web is AccountSessions
    val platforms = networks.toList().also { require(it.isNotEmpty() && it.distinct() == it) }
    var page by mutableStateOf(PageState(platforms.first()))
        private set
    val layout get() = if (readingOnly && page.error == null) page.layout else PageLayout.SAFE
    val edgeToEdge get() = layout == PageLayout.VIDEO
    var panel by mutableStateOf<Panel?>(null)
        private set
    var saved by mutableStateOf<List<SavedLink>>(emptyList())
        private set
    var ready by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    private var started = false

    fun start() {
        if (started) return
        started = true
        show(platforms.first())
        val library = store ?: return
        scope.launch {
            try {
                saved = library.load()
                ready = true
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                message("无法打开本机收藏，请重启应用后重试")
            }
        }
    }

    fun receive(state: PageState) {
        if (state.network == page.network) page = state
    }

    private fun show(network: Network, post: PostLink? = null) {
        require(network in platforms && (post == null || post.network == network))
        page = PageState(network)
        web.show(network, post)
    }

    fun select(network: Network) {
        if (panel != null) return
        // A tap on the first visible frame takes precedence over deferred startup.
        if (!started && readingOnly) {
            started = true
            show(network)
            return
        }
        if (network == page.network) navigate(Navigation.HOME) else show(network)
    }

    fun navigate(action: Navigation) {
        if (readingOnly && action == Navigation.OPEN_EXTERNAL) return
        display(null)
        web.navigate(action)
    }

    fun display(next: Panel?) {
        if (busy || next is Panel.Accounts || next is Panel.Sidebar || (readingOnly && next != null)) return
        if ((panel == null) != (next == null)) web.cover(next != null)
        panel = next
    }

    fun openSidebar() {
        if (panel != null || busy || page.loginVisible) return
        val site = page.network.takeIf { it == Network.X && supportsAccounts }
        val drawer = Panel.Sidebar(site)
        panel = drawer
        web.cover(true)
        if (site == null) return
        try {
            (web as AccountSessions).readSidebarProfile(site) {
                if (panel === drawer && page.network == site) drawer.profile = it
            }
        } catch (_: Exception) {
            // Missing profile details never block the account manager.
        }
    }

    fun openAccounts() {
        if (!supportsAccounts) return
        val previous = panel
        if (previous != null && (previous as? Panel.Sidebar)?.accountNetwork != page.network) return
        val picker = Panel.Accounts(page.network)
        panel = picker
        // Hand off the existing cover without restarting playback between surfaces.
        if (previous == null) web.cover(true)
        try {
            (web as AccountSessions).readAccounts(picker.network) {
                if (panel === picker && !picker.naming) picker.choices = it
            }
        } catch (_: Exception) {
            dismiss()
            message("无法读取本机账号")
        }
    }

    fun nameAccount(show: Boolean) {
        val picker = panel as? Panel.Accounts ?: return
        if (picker.choices?.currentSaved == false) picker.naming = show
    }

    fun saveAccount(nickname: String) {
        val picker = panel as? Panel.Accounts ?: return
        if (!picker.naming || nickname.trim().length !in 1..32) return
        try {
            picker.choices = (web as AccountSessions).saveCurrent(picker.network, nickname.trim())
            picker.naming = false
        } catch (_: Exception) {
            message("无法保存本机账号")
        }
    }

    /** True only after switching to a different saved account on the selected platform. */
    fun chooseAccount(id: String?): Boolean {
        val picker = panel as? Panel.Accounts ?: return false
        val choices = picker.choices ?: return false
        if (picker.naming || picker.network != page.network) return false
        if (id == null && !choices.currentSaved || id != null && choices.saved.none { it.id == id }) return false
        return try {
            if (id != choices.active) (web as AccountSessions).switchAccount(picker.network, id)
            dismiss()
            id != null && id != choices.active
        } catch (_: Exception) {
            message("无法切换账号，请稍后重试")
            false
        }
    }

    fun dismiss() {
        if ((panel as? Panel.Editor)?.fromShelf == true) display(Panel.Saved) else display(null)
    }

    fun back(): Boolean {
        if (panel == null) return web.back()
        if ((panel as? Panel.Accounts)?.naming == true) {
            nameAccount(false)
            return true
        }
        dismiss()
        return true
    }

    fun share(text: String) {
        if (readingOnly) return
        // Sharing opens a local editor. Loading the link requires an explicit user action.
        val post = PostLink.fromShare(text)
        if (post == null) message("请分享 Instagram、X、小红书或抖音的单条帖子链接")
        display(Panel.Editor(post))
    }

    fun open(link: PostLink) {
        if (busy) return
        display(null)
        show(link.network, link)
    }

    fun confirmReset() {
        val target = (panel as? Panel.Reset)?.network ?: return
        if (target != page.network) return
        display(null)
        try {
            web.reset(target)
            message("已重置 ${target.title} 登录状态")
        } catch (_: Exception) {
            message("重置失败，请检查设备上的 WebView")
        }
        show(target)
    }

    fun save(record: SavedLink) = change("已保存到本机") {
        put(record)
        saved = listOf(record) + saved.filterNot { it.link == record.link }
    }

    fun remove(link: PostLink) = change("已删除收藏") {
        remove(link)
        saved = saved.filterNot { it.link == link }
    }

    private fun change(success: String, action: suspend BookmarkStore.() -> Unit) {
        val library = store ?: return
        if (!ready || busy) return
        busy = true
        scope.launch {
            try {
                library.action()
                busy = false
                dismiss()
                message(success)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                message("无法更新收藏，请检查本机存储后重试")
            } finally {
                busy = false
            }
        }
    }
}
