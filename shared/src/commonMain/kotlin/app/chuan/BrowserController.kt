package app.chuan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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

enum class Navigation {
    BACK, FORWARD, RELOAD, HOME, OPEN_EXTERNAL,
    DOUYIN_FOLLOWING, DOUYIN_LIKED, DOUYIN_FAVORITES
}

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

/** Local WebView profiles only. A null destination opens a separate sign-in session. */
interface AccountSessions {
    /** Observing identities never signs in, creates a profile or changes the selection. */
    fun observePlatformAccounts(networks: List<Network>, update: (Network, AccountList) -> Unit): () -> Unit = {}
    fun readAccounts(network: Network, update: (AccountList) -> Unit)
    fun saveCurrent(network: Network, nickname: String): AccountList
    fun switchAccount(network: Network, id: String?)
    /** Only an explicit choice in the directory may change a background platform's profile. */
    fun selectSavedAccount(network: Network, id: String) = switchAccount(network, id)
}

internal enum class SettingsSection { ROOT, START_PAGE, PLATFORMS }

sealed interface Panel {
    class Settings : Panel {
        internal var section by mutableStateOf(SettingsSection.ROOT)
        internal var platformSearchActive by mutableStateOf(false)
        internal var expandedPlatform by mutableStateOf<Network?>(null)
        internal val directory = mutableStateMapOf<Network, AccountList>()
        internal var revision by mutableIntStateOf(0)
    }
    class Actions internal constructor(val network: Network) : Panel {
        internal var picker by mutableStateOf<Accounts?>(null)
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
    networks: List<Network> = Network.entries,
    val settings: AppSettings = AppSettings()
) {
    // The reader runs without a local library or any of the full browser's tools.
    val readingOnly = store == null
    val supportsAccounts = readingOnly && web is AccountSessions
    val platforms = networks.toList().also { require(it.isNotEmpty() && it.distinct() == it) }
    private val byId = platforms.associateBy { it.id }
    // Shortcuts never change the active WebView, its accounts or the start page catalogue.
    val dockOrder get() = savedShortcuts(settings.dockOrder, byId.keys.toList())
    val dockPlatforms get() = dockOrder.mapNotNull(byId::get)
    val startPage: Network get() = settings.startPage?.takeIf { it in platforms } ?: platforms.first()
    // Resolve before the first Compose frame so the highlighted tab and the only initial request agree.
    var page by mutableStateOf(PageState(startPage))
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
        show(page.network)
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

    internal fun tapPlatform(network: Network) {
        if (!supportsAccounts || network != page.network || !started) {
            select(network)
            return
        }
        if (panel != null || busy) return
        panel = Panel.Actions(network)
        web.cover(true)
    }

    fun navigate(action: Navigation) {
        if (readingOnly && action == Navigation.OPEN_EXTERNAL) return
        display(null)
        web.navigate(action)
    }

    fun display(next: Panel?) {
        if (busy || next is Panel.Accounts || next is Panel.Actions || next is Panel.Settings || (readingOnly && next != null)) return
        if ((panel == null) != (next == null)) web.cover(next != null)
        panel = next
    }

    fun openSettings() {
        if (panel != null || busy || page.loginVisible) return
        panel = Panel.Settings()
        web.cover(true)
    }

    // A pull or a scrim tap dismisses the entire sheet. Back pops one page at a time.
    fun dismissSettings() {
        if (panel is Panel.Settings) display(null)
    }

    fun openStartPagePicker() {
        val sheet = panel as? Panel.Settings ?: return
        if (sheet.section == SettingsSection.ROOT) sheet.section = SettingsSection.START_PAGE
    }

    fun selectStartPage(network: Network) {
        val sheet = panel as? Panel.Settings ?: return
        if (sheet.section != SettingsSection.START_PAGE || network !in platforms) return
        settings.chooseStartPage(network)
        sheet.section = SettingsSection.ROOT
    }

    fun openPlatformManagement() {
        val sheet = panel as? Panel.Settings ?: return
        if (sheet.section == SettingsSection.ROOT) sheet.section = SettingsSection.PLATFORMS
    }

    internal fun openActionAccounts() {
        val menu = panel as? Panel.Actions ?: return
        if (menu.picker == null && menu.network == page.network) menu.picker = Panel.Accounts(menu.network)
    }

    /** Both entry points use the same identity-only snapshots. The quick menu requests one site. */
    internal fun observePlatformAccounts(): () -> Unit {
        if (!supportsAccounts) return {}
        val source = panel
        val sheet = source as? Panel.Settings
        val picker = (source as? Panel.Actions)?.picker
        if (picker == null && sheet?.section != SettingsSection.PLATFORMS) return {}
        val sites = if (picker == null) platforms else listOf(picker.network)
        val revision = sheet?.revision
        return try {
            val stop = (web as AccountSessions).observePlatformAccounts(sites) { site, group ->
                if (panel === source && site in sites) {
                    if (source is Panel.Actions && source.picker === picker && site == page.network) {
                        picker?.choices = group
                    } else if (sheet?.section == SettingsSection.PLATFORMS && revision == sheet.revision) {
                        sheet.directory[site] = group
                    }
                }
            }
            // Some system WebViews do not provide a local profile directory.
            if (picker != null && picker.choices == null) picker.choices = AccountList("", emptyList())
            stop
        } catch (_: Exception) {
            if (source is Panel.Actions) source.picker = null
            message("无法读取本机账号")
            return {}
        }
    }

    /** A selector accepts only rows of its own currently displayed platform. */
    internal fun selectSavedAccount(site: Network, id: String) {
        val source = panel
        val group = when (source) {
            is Panel.Actions -> if (source.network == site && page.network == site) source.picker?.choices else null
            is Panel.Settings -> if (source.section == SettingsSection.PLATFORMS && source.expandedPlatform == site)
                source.directory[site] else null
            else -> null
        } ?: return
        if (!supportsAccounts || site !in platforms || id.isBlank() || group.saved.none { it.id == id }) return
        if (id != group.active) {
            try {
                (web as AccountSessions).selectSavedAccount(site, id)
            } catch (_: Exception) {
                message("无法切换账号，请稍后重试")
                return
            }
            if (source is Panel.Settings) {
                // Invalidate any pending avatar/identity read from before this switch.
                source.revision++
                source.directory[site] = group.copy(active = id)
            }
        }
        if (source is Panel.Settings) source.expandedPlatform = null else display(null)
    }

    fun openAccounts() {
        if (!supportsAccounts || panel != null) return
        val picker = Panel.Accounts(page.network)
        panel = picker
        web.cover(true)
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
        val current = panel
        when {
            current is Panel.Actions && current.picker != null -> current.picker = null
            current is Panel.Settings -> when (current.section) {
                SettingsSection.START_PAGE -> current.section = SettingsSection.ROOT
                SettingsSection.PLATFORMS -> {
                    when {
                        current.expandedPlatform != null -> current.expandedPlatform = null
                        current.platformSearchActive -> current.platformSearchActive = false
                        else -> current.section = SettingsSection.ROOT
                    }
                }
                SettingsSection.ROOT -> dismissSettings()
            }
            current is Panel.Editor && current.fromShelf -> display(Panel.Saved)
            else -> display(null)
        }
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
