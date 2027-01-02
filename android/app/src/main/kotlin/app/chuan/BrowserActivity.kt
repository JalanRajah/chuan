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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.math.roundToInt

/** Window operations the engine may request. The view container owns its own Context. */
internal interface BrowserWindow : LifecycleOwner {
    fun enterFullscreen(owner: Any, custom: View, callback: WebChromeClient.CustomViewCallback)
    fun leaveFullscreen(owner: Any? = null, notifyOwner: Boolean = true)
    fun markDisplayed(kind: String)
}

/** Compose owns layout. Each website runs in its own WebView without a JavaScript interface. */
class BrowserActivity : ComponentActivity(), BrowserWindow {
    private lateinit var stack: FrameLayout
    private lateinit var tabs: BrowserTabs
    private lateinit var controller: BrowserController
    private class Fullscreen(val owner: Any, val view: View, val callback: WebChromeClient.CustomViewCallback)
    private var fullscreen: Fullscreen? = null
    private var resumed = false
    private var startPending = false
    private var displayed = false
    private val firstDraw = Runnable {
        startPending = true
        startWhenResumed()
    }

    private fun startWhenResumed() {
        if (!startPending || !resumed || isFinishing || isDestroyed) return
        startPending = false
        controller.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.WARM_UP) WebKitHooks.prepare(applicationContext)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        stack = FrameLayout(this)
        // Install the window decor before Android 15 looks up its insets controller.
        setContentView(stack)
        val pane = FrameLayout(this)
        val views = AndroidSiteWebViews(this)
        lifecycleScope.launch(Dispatchers.IO) {
            // Only immutable local text. No WebView APIs, Profile access or page requests.
            try {
                views.readerScripts.prepare()
            } catch (_: IOException) {
                // Installation still gets a synchronous attempt and the ordinary retry path.
            }
        }
        tabs = BrowserTabs(this, pane, views, preloadNetwork = WifiPreloadNetwork(this)) { page ->
            controller.receive(page)
            if (page.error != null && !displayed) stack.doOnPreDraw {
                if (controller.page.error != null) markDisplayed("error")
            }
        }
        // WebView can report a zero CSS safe area even when the system gesture bar is visible.
        ViewCompat.setOnApplyWindowInsetsListener(stack) { _, insets ->
            val bars = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            val safe = insets.getInsets(bars)
            val density = resources.displayMetrics.density
            tabs.setInsets(ReaderInsets((safe.top / density).roundToInt(), (safe.bottom / density).roundToInt()))
            insets
        }
        controller = BrowserController(tabs, null, lifecycleScope, ::showMessage, settings = loadAppSettings())
        stack.addView(ComposeView(this).apply {
            setContent {
                // The status bar remains over the page. The navigation area follows the sheet.
                val night = LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                    Configuration.UI_MODE_NIGHT_YES
                val darkStatusIcons = !controller.edgeToEdge && !night
                val darkNavigationIcons = (controller.panel is Panel.Settings || !controller.edgeToEdge) && !night
                LaunchedEffect(darkStatusIcons, darkNavigationIcons) {
                    WindowCompat.getInsetsController(window, stack).apply {
                        isAppearanceLightStatusBars = darkStatusIcons
                        isAppearanceLightNavigationBars = darkNavigationIcons
                    }
                }
                val samples = remember { assets.carouselSamples() }
                CompositionLocalProvider(LocalCarouselSamples provides samples) {
                    BrowserScreen(controller) { size ->
                        AndroidView(factory = { pane }, modifier = size)
                    }
                }
            }
        })
        onBackPressedDispatcher.addCallback(this) {
            if (fullscreen != null) leaveFullscreen()
            else if (!controller.back()) finish()
        }
        // Queue the first WebView after the dock's first draw. Some providers
        // synchronously require the UI thread even for their capability checks.
        stack.doOnPreDraw { webTrace("dockPreDraw") { stack.post(firstDraw) } }
    }

    override fun markDisplayed(kind: String) {
        if (displayed || !resumed || isFinishing || isDestroyed) return
        displayed = true
        webTrace(kind) { reportFullyDrawn() }
    }

    override fun enterFullscreen(owner: Any, custom: View, callback: WebChromeClient.CustomViewCallback) {
        if (fullscreen != null) return callback.onCustomViewHidden()
        fullscreen = Fullscreen(owner, custom, callback)
        custom.setBackgroundColor(Color.BLACK)
        stack.addView(custom, FrameLayout.LayoutParams(-1, -1))
        WindowCompat.getInsetsController(window, stack).hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun leaveFullscreen(owner: Any?, notifyOwner: Boolean) {
        val current = fullscreen ?: return
        if (owner != null && owner !== current.owner) return
        fullscreen = null
        stack.removeView(current.view)
        WindowCompat.getInsetsController(window, stack).show(WindowInsetsCompat.Type.systemBars())
        if (notifyOwner) current.callback.onCustomViewHidden()
    }

    internal fun showMessage(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    override fun onStart() {
        super.onStart()
        tabs.stopped(false)
    }

    override fun onPause() {
        resumed = false
        tabs.pause(true)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        tabs.pause(false)
        startWhenResumed()
    }

    override fun onStop() {
        tabs.stopped(true)
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::tabs.isInitialized) tabs.trimMemory(level)
    }

    override fun onDestroy() {
        stack.removeCallbacks(firstDraw)
        tabs.destroy()
        leaveFullscreen()
        super.onDestroy()
    }
}
