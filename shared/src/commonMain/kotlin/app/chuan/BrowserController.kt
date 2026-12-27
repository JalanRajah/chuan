package app.chuan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

data class PageState(
    val network: Network,
    val host: String = network.domain,
    val canBack: Boolean = false,
    val canForward: Boolean = false,
    val progress: Int = 0,
    val error: String? = null,
    val post: PostLink? = null,
    val waitingForContent: Boolean = false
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

sealed interface Panel {
    data object Menu : Panel
    data object Saved : Panel
    data object About : Panel
    data class Reset(val network: Network) : Panel
    data class Editor(val link: PostLink? = null, val fromShelf: Boolean = false) : Panel
}

/** All actions and page callbacks run on the UI thread. The UI never sees login URLs or cookies. */
class BrowserController(
    private val web: WebSession,
    private val store: BookmarkStore,
    private val scope: CoroutineScope,
    private val message: (String) -> Unit,
    networks: List<Network> = Network.entries
) {
    val platforms = networks.toList().also { require(it.isNotEmpty() && it.distinct() == it) }
    var page by mutableStateOf(PageState(platforms.first()))
        private set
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
        scope.launch {
            try {
                saved = store.load()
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
        if (network == page.network) navigate(Navigation.HOME) else show(network)
    }

    fun navigate(action: Navigation) {
        display(null)
        web.navigate(action)
    }

    fun display(next: Panel?) {
        if (busy) return
        if ((panel == null) != (next == null)) web.cover(next != null)
        panel = next
    }

    fun dismiss() {
        if ((panel as? Panel.Editor)?.fromShelf == true) display(Panel.Saved) else display(null)
    }

    fun back(): Boolean {
        if (panel == null) return web.back()
        dismiss()
        return true
    }

    fun share(text: String) {
        // Sharing opens a local editor. Loading the link requires an explicit user action.
        val post = PostLink.fromShare(text)
        if (post == null) message("请分享 Instagram 或 X 的单条帖子链接")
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
        store.put(record)
        saved = listOf(record) + saved.filterNot { it.link == record.link }
    }

    fun remove(link: PostLink) = change("已删除收藏") {
        store.remove(link)
        saved = saved.filterNot { it.link == link }
    }

    private fun change(success: String, action: suspend () -> Unit) {
        if (!ready || busy) return
        busy = true
        scope.launch {
            try {
                action()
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
