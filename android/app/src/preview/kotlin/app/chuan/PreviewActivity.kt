package app.chuan

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewAssetLoader

/** The preview variant has no network permission, social sessions or JavaScript bridge. */
class PreviewActivity : ComponentActivity() {
    private lateinit var viewer: WebView
    private var safeArea = Insets.NONE
    private val previewUrl = "https://appassets.androidplatform.net/assets/Chuan-Brand.html"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val icons = WindowCompat.getInsetsController(window, window.decorView)
        icons.isAppearanceLightStatusBars = false
        icons.isAppearanceLightNavigationBars = false
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        viewer = WebView(this).apply {
            settings.apply {
                javaScriptEnabled = true
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = false
                allowContentAccess = false
                blockNetworkLoads = true
            }
            // The bundled document switches its title with the visible pane. No JS bridge.
            webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView, title: String?) {
                    val sidebar = view.url == previewUrl && title == "Chuan · 侧边栏"
                    icons.isAppearanceLightStatusBars = sidebar
                    icons.isAppearanceLightNavigationBars = sidebar
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                    loader.shouldInterceptRequest(request.url)

                override fun onPageFinished(view: WebView, url: String) {
                    if (url == previewUrl) applySafeArea()
                }
            }
        }
        val frame = FrameLayout(this)
        ViewCompat.setOnApplyWindowInsetsListener(frame) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            if (bars != safeArea) {
                safeArea = bars
                applySafeArea()
            }
            insets
        }
        frame.addView(viewer)
        setContentView(frame)
        // Give the bundled page the same dismissal order as its Escape shortcut.
        onBackPressedDispatcher.addCallback(this) {
            viewer.evaluateJavascript(
                "!window.dispatchEvent(new KeyboardEvent('keydown', {key:'Escape', cancelable:true}))"
            ) { handled ->
                if (handled != "true" && !isDestroyed && !isFinishing) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        }
        viewer.loadUrl(previewUrl)
    }

    // Only floating controls need insets. Keep the WebView itself edge to edge.
    private fun applySafeArea() {
        if (viewer.url != previewUrl) return
        viewer.evaluateJavascript(
            """
            document.documentElement.style.setProperty('--android-top', (${safeArea.top} / devicePixelRatio) + 'px');
            document.documentElement.style.setProperty('--android-bottom', (${safeArea.bottom} / devicePixelRatio) + 'px');
            document.documentElement.style.setProperty('--android-left', (${safeArea.left} / devicePixelRatio) + 'px');
            document.documentElement.style.setProperty('--android-right', (${safeArea.right} / devicePixelRatio) + 'px');
            """.trimIndent(),
            null,
        )
    }

    override fun onPause() {
        viewer.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        viewer.onResume()
    }

    override fun onDestroy() {
        (viewer.parent as? ViewGroup)?.removeView(viewer)
        viewer.destroy()
        super.onDestroy()
    }
}
