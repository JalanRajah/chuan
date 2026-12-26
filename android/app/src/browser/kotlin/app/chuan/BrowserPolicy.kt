package app.chuan

import org.json.JSONObject

internal class BrowserError(message: String) : Exception(message)

/** The local UI can select a site or reopen a canonical bookmark, never submit arbitrary URLs. */
internal fun Network.startPage(): String = when (this) {
    Network.INSTAGRAM -> "https://www.instagram.com/"
    Network.X -> "https://x.com/home"
}

internal fun Network.bookmark(raw: String): String? {
    val path = site(raw)?.encodedPath?.trimEnd('/') ?: return null
    val url = when (this) {
        Network.INSTAGRAM -> "https://www.instagram.com$path/"
        Network.X -> {
            val match = Regex("""/([a-zA-Z0-9_]{1,15}|i/web)/status/([0-9]{1,24})(?:/(?:photo|video)/[0-9]+)?""")
                .matchEntire(path) ?: return null
            "https://x.com/${match.groupValues[1].lowercase()}/status/${match.groupValues[2]}"
        }
    }
    return url.takeIf(::isPostUrl)
}

/** Native-to-shell messages never include titles, query strings, login paths, or cookies. */
internal fun Network.summary(url: String, back: Boolean, forward: Boolean, progress: Int, error: String): JSONObject =
    JSONObject().put("platform", id).put("host", site(url)?.host ?: domain)
        .put("canBack", back).put("canForward", forward)
        .put("progress", progress.coerceIn(0, 100)).put("error", error)
        .put("post", if (error.isEmpty()) bookmark(url).orEmpty() else "")

/** Ratios refer to the trusted shell viewport after system bars and the keyboard have been excluded. */
internal data class PageBounds(val top: Double, val bottom: Double) {
    init {
        require(top in 0.0..1.0 && bottom in 0.0..1.0 && top < bottom)
    }

    fun margins(height: Int, minimum: Int): Pair<Int, Int> =
        kotlin.math.ceil(top * height).toInt() to
            maxOf(minimum, kotlin.math.ceil((1 - bottom) * height).toInt())
}
