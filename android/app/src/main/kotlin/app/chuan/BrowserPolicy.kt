package app.chuan

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal class BrowserError(message: String) : Exception(message)

// Keep WebView navigation stricter than bookmark import. Imported aliases are canonicalized first.
internal fun secure(raw: String): HttpUrl? {
    if (!raw.startsWith("https://", ignoreCase = true) || raw.length > 4096 ||
        raw.any { it <= ' ' || it == '\\' } || '@' in raw.substring(8).substringBefore('/')) return null
    return raw.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty()
    }
}

internal fun Network.site(raw: String) = secure(raw)?.takeIf { it.host == domain || it.host == "www.$domain" }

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
        post = post
    )
}
