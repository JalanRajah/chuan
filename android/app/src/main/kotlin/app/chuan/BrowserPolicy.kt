package app.chuan

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal class BrowserError(message: String) : Exception(message)

/** Keep WebView and its actual engine version. Omit the phone model and mobile layout tokens. */
internal fun String.forDesktopLayout(): String =
    replace(Regex("""\(Linux; Android [^)]*\)"""), "(Linux; wv)").replace(" Mobile ", " ")

// Keep WebView navigation stricter than bookmark import. Imported aliases are canonicalized first.
internal fun secure(raw: String): HttpUrl? {
    if (!raw.startsWith("https://", ignoreCase = true) || raw.length > 4096 ||
        raw.any { it <= ' ' || it == '\\' } || '@' in raw.substring(8).substringBefore('/')) return null
    return raw.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty()
    }
}

internal fun Network.site(raw: String) = secure(raw)?.takeIf { it.host in webHosts }

internal const val INSTAGRAM_LANDING = "https://www.instagram.com/"

/** Only the ordinary sign-in redirect for Reels. Leave other return targets and verification flows alone. */
internal fun HttpUrl.isReelsLogin(): Boolean {
    if (host != "www.instagram.com" || encodedPath != "/accounts/login/" || fragment != null ||
        querySize != 1) return false
    val target = queryParameter("next")?.removeSuffix("?__coig_login=1") ?: return false
    return target == Network.INSTAGRAM.home || target == "/reels/"
}

/** Never forward a login URL, query string or challenge token to another application. */
internal fun Network.publicDestination(raw: String): String =
    PostLink.parse(raw)?.takeIf { it.network == this }?.url ?: home

/** Let the website display its own sign-in, verification or error document when one is present. */
internal fun Network.emptyResponseError(status: Int, headers: Map<String, String>?): String? {
    val length = headers?.entries?.firstOrNull { it.key.equals("Content-Length", ignoreCase = true) }
        ?.value?.trim()?.toLongOrNull()
    if (status == 429) return "$title 限制了访问频率（429），请稍后重试"
    if (status < 400 || length != 0L) return null
    return when (status) {
        401 -> "$title 需要登录（401）"
        403 -> "$title 拒绝了本次访问（403）"
        404, 410 -> "此内容暂不可用（$status）"
        in 500..599 -> "$title 暂时无法提供服务（$status）"
        else -> "网页没有返回内容（$status）"
    }
}

internal fun Network.summary(
    url: String,
    back: Boolean,
    forward: Boolean,
    progress: Int,
    error: String
): PageState {
    val location = site(url)
    val post = if (location != null && error.isEmpty()) PostLink.parse(url)?.takeIf { it.network == this } else null
    return PageState(
        network = this,
        host = location?.host ?: domain,
        canBack = back,
        canForward = forward,
        progress = progress.coerceIn(0, 100),
        error = error.ifBlank { null },
        post = post,
        layout = location?.let { readerLayout(it.encodedPath) } ?: PageLayout.SAFE
    )
}
