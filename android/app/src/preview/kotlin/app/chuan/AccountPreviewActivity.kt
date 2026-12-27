package app.chuan

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope

/** A separate, offline demonstration of the production dock. No real profiles or websites. */
class AccountPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val browser = BrowserController(ExampleSessions(), null, lifecycleScope, {})
        browser.start()
        setContentView(ComposeView(this).apply {
            setContent {
                BrowserScreen(browser) { modifier ->
                    val site = browser.page.network
                    LaunchedEffect(site) { browser.receive(PageState(site, layout = PageLayout.FEED)) }
                    AndroidView(modifier = modifier, factory = { context ->
                        TextView(context).apply {
                            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                            setPadding(0, (24 * resources.displayMetrics.density).toInt(), 0, 0)
                            setTextColor(Color.rgb(70, 81, 110))
                            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
                                0xFFF4F7FC.toInt(), 0xFFD6E9FF.toInt(), 0xFFEEE2FA.toInt()
                            ))
                        }
                    }, update = { it.text = getString(R.string.account_preview_title, site.title) })
                }
            }
        })
        onBackPressedDispatcher.addCallback(this) { if (!browser.back()) finish() }
        browser.openAccounts()
    }
}

private class ExampleSessions : WebSession, AccountSessions {
    private val lists = Network.entries.associateWith { site ->
        val samples = listOf(
            LocalAccount("adam", "Adam Marsh", "@adam.marsh", 3),
            LocalAccount("priya", "Priya Raman", "@priya", 0),
            LocalAccount("nora", "Nora Wilder", "@nora.wilder", 12),
            LocalAccount("marco", "Marco Bellini", "@marco", 108)
        ).drop(site.ordinal)
        AccountList(if (site == Network.INSTAGRAM) "nora" else samples.first().id, samples)
    }.toMutableMap()

    override fun readAccounts(network: Network, update: (AccountList) -> Unit) = update(lists.getValue(network))
    override fun saveCurrent(network: Network, nickname: String): AccountList {
        val state = lists.getValue(network)
        return state.copy(saved = state.saved + LocalAccount(state.active, nickname)).also { lists[network] = it }
    }
    override fun switchAccount(network: Network, id: String?) {
        val state = lists.getValue(network)
        lists[network] = state.copy(active = id ?: "demo-" + state.saved.size)
    }
    override fun show(network: Network, post: PostLink?) = Unit
    override fun cover(covered: Boolean) = Unit
    override fun navigate(action: Navigation) = Unit
    override fun back() = false
    override fun reset(network: Network) = Unit
}
