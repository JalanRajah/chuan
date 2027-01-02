package app.chuan

import android.content.ActivityNotFoundException
import android.content.Intent
import android.webkit.WebResourceRequest
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.net.toUri

/** Accept only a user tap on one of our bundled page's local links. Never forward a request URL. */
internal fun previewLoginTarget(request: WebResourceRequest): Network? {
    if (!request.isForMainFrame || request.isRedirect || !request.hasGesture() || request.method != "GET") return null
    val action = request.url.toString()
    return Network.entries.firstOrNull { action == "https://appassets.androidplatform.net/sign-in/" + it.id }
}

// Keep the official destinations independent of WebView input, including any query or redirect.
private val Network.signInPage: String
    get() = when (this) {
        Network.INSTAGRAM -> "https://www.instagram.com/accounts/login/"
        Network.X -> "https://x.com/i/flow/login"
        Network.XIAOHONGSHU -> "https://www.xiaohongshu.com/website-login/login"
        // Douyin hosts sign-in on its own site. Its passport API is not a web page.
        Network.DOUYIN -> "https://www.douyin.com/user/self"
    }

/** The browser owns the login and its result. The offline demo never claims to receive a session. */
internal fun ComponentActivity.openPreviewLogin(network: Network) {
    val page = Intent(Intent.ACTION_VIEW, network.signInPage.toUri())
        .addCategory(Intent.CATEGORY_BROWSABLE)
    // Prefer a browser even if the social app also handles links to this domain.
    page.selector = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
    try {
        try {
            startActivity(page)
        } catch (_: ActivityNotFoundException) {
            // Some browsers only advertise the regular HTTPS handler.
            page.selector = null
            startActivity(page)
        }
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.preview_browser_missing, Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(this, R.string.preview_login_blocked, Toast.LENGTH_SHORT).show()
    }
}
