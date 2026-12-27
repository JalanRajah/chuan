package app.chuan

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.lifecycleScope
import kotlin.math.roundToInt

/** Compose owns layout. Each website runs in its own WebView without a JavaScript interface. */
class BrowserActivity : ComponentActivity() {
    private lateinit var stack: FrameLayout
    private lateinit var tabs: BrowserTabs
    private lateinit var controller: BrowserController
    private var fullscreen: Pair<View, WebChromeClient.CustomViewCallback>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        stack = FrameLayout(this)
        // Install the window decor before Android 15 looks up its insets controller.
        setContentView(stack)
        val pane = FrameLayout(this)
        tabs = BrowserTabs(this, pane) { controller.receive(it) }
        // WebView can report a zero CSS safe area even when the system gesture bar is visible.
        ViewCompat.setOnApplyWindowInsetsListener(stack) { _, insets ->
            val bars = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            val safe = insets.getInsets(bars)
            val density = resources.displayMetrics.density
            tabs.setInsets(ReaderInsets((safe.top / density).roundToInt(), (safe.bottom / density).roundToInt()))
            insets
        }
        controller = BrowserController(tabs, null, lifecycleScope, ::showMessage)
        stack.addView(ComposeView(this).apply {
            setContent {
                // White system icons stay readable over the reader's shaded edges.
                val night = LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK
                val darkIcons = !controller.edgeToEdge && night != Configuration.UI_MODE_NIGHT_YES
                LaunchedEffect(darkIcons) {
                    WindowCompat.getInsetsController(window, stack).apply {
                        isAppearanceLightStatusBars = darkIcons
                        isAppearanceLightNavigationBars = darkIcons
                    }
                }
                BrowserScreen(controller) { size ->
                    AndroidView(factory = { pane }, modifier = size)
                }
            }
        })
        onBackPressedDispatcher.addCallback(this) {
            if (fullscreen != null) leaveFullscreen()
            else if (!controller.back()) finish()
        }
        // Queue the first WebView after the dock's first draw. Some providers
        // synchronously require the UI thread even for their capability checks.
        stack.doOnPreDraw {
            stack.post { if (!isFinishing && !isDestroyed) controller.start() }
        }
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

    override fun onPause() {
        tabs.pause(true)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        tabs.pause(false)
    }

    override fun onStop() {
        tabs.releasePrevious()
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::tabs.isInitialized) tabs.trimMemory()
    }

    override fun onDestroy() {
        leaveFullscreen()
        tabs.destroy()
        super.onDestroy()
    }
}
