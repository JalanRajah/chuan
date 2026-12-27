package app.chuan

import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope

/** Compose owns layout. Only the two websites run in WebViews, without a script bridge. */
class BrowserActivity : ComponentActivity() {
    private lateinit var stack: FrameLayout
    private lateinit var tabs: BrowserTabs
    private lateinit var controller: BrowserController
    private var fullscreen: Pair<View, WebChromeClient.CustomViewCallback>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WebView.setWebContentsDebuggingEnabled(false)
        stack = FrameLayout(this)
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, stack).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        val pane = FrameLayout(this)
        tabs = BrowserTabs(this, pane) { controller.receive(it) }
        controller = BrowserController(tabs, RoomBookmarks(Library.get(this).records()), lifecycleScope, ::showMessage)
        stack.addView(ComposeView(this).apply {
            setContent {
                BrowserScreen(controller) { size ->
                    AndroidView(factory = { pane }, modifier = size)
                }
            }
        })
        setContentView(stack)
        onBackPressedDispatcher.addCallback(this) {
            if (fullscreen != null) leaveFullscreen()
            else if (!controller.back()) finish()
        }
        controller.start()
        readShare(intent)
    }

    internal fun enterFullscreen(custom: View, callback: WebChromeClient.CustomViewCallback) {
        if (fullscreen != null) return callback.onCustomViewHidden()
        fullscreen = custom to callback
        custom.setBackgroundColor(Color.BLACK)
        stack.addView(custom, FrameLayout.LayoutParams(-1, -1))
        WindowCompat.getInsetsController(window, stack).hide(WindowInsetsCompat.Type.systemBars())
    }

    internal fun leaveFullscreen() {
        val (view, callback) = fullscreen ?: return
        fullscreen = null
        stack.removeView(view)
        WindowCompat.getInsetsController(window, stack).show(WindowInsetsCompat.Type.systemBars())
        callback.onCustomViewHidden()
    }

    internal fun showMessage(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    internal fun offerExternal(uri: Uri) {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this).setTitle("使用外部应用打开？").setMessage(uri.host)
            .setNegativeButton("取消", null)
            .setPositiveButton("继续") { _, _ ->
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)) }
                    .onFailure { showMessage("找不到可用的外部应用") }
            }.show()
    }

    private fun readShare(input: Intent) {
        if (input.action != Intent.ACTION_SEND || input.type != "text/plain") return
        val shared = input.getCharSequenceExtra(Intent.EXTRA_TEXT)?.take(4096)?.toString().orEmpty()
        setIntent(Intent(Intent.ACTION_MAIN))
        if (shared.isNotBlank()) controller.share(shared)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        leaveFullscreen()
        readShare(intent)
    }

    override fun onPause() {
        tabs.pause(true)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        tabs.pause(false)
    }

    override fun onDestroy() {
        leaveFullscreen()
        tabs.destroy()
        super.onDestroy()
    }
}
