package app.chuan

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject

/** Session-only history contains confirmed permalinks, never a timeline, query string or login URL. */
internal class XHistory {
    private val links = linkedMapOf<String, PostLink>()

    fun visit(state: PageState) {
        if (state.network != Network.X || state.waitingForContent || state.error != null) return
        val link = state.post?.takeIf { it.network == Network.X } ?: return
        val id = link.url.substringAfterLast('/')
        links.remove(id)
        links[id] = link
        if (links.size > 80) links.remove(links.keys.first())
    }

    fun items() = JSONArray().apply {
        for ((id, link) in links.entries.reversed()) {
            val owner = link.url.substringAfter("https://x.com/").substringBefore("/status/")
            put(JSONObject().put("id", id).put("author", if (owner == "i/web") "X" else "@$owner"))
        }
    }

    fun find(id: String): PostLink? = links[id]
    fun clear() = links.clear()
}

/** A bounded, user-requested shortcut. No polling on ordinary visits or scrolls. */
internal class XHomeShortcut(
    private val script: String,
    private val home: () -> WebView?,
    private val unavailable: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var generation = 0L
    private var source: WebView? = null
    private var requested: String? = null
    private var retries = 0
    private val retry = Runnable { activate() }

    fun cancel() {
        handler.removeCallbacks(retry)
        generation++
        source = null
        requested = null
    }

    fun request(id: String) {
        require(id == "for-you" || id == "x-following")
        cancel()
        requested = id
        retries = 0
    }

    fun whenReady() {
        if (requested == null || source != null) return
        source = home() ?: return
        activate()
    }

    private fun activate() {
        val view = source ?: return
        val id = requested ?: return
        if (home() !== view) return cancel()
        val stamp = generation
        view.evaluateJavascript("($script)(${JSONObject.quote(id)})") { result ->
            if (stamp != generation) return@evaluateJavascript
            when {
                home() !== view || result == "true" || result == "null" -> cancel()
                retries++ < 8 -> handler.postDelayed(retry, 450)
                else -> { cancel(); unavailable() }
            }
        }
    }
}
