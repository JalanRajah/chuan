package app.chuan

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject

private val postNumber = Regex("[0-9]{1,24}")
private val screenName = Regex("@[a-zA-Z0-9_]{1,15}")

// Treat the website response as untrusted. Rebuild the small, fixed display schema before
// it reaches the local UI. In particular a page cannot inject an arbitrary media URL.
internal fun livePost(row: JSONObject): JSONObject? {
    fun field(key: String, max: Int) = (row.opt(key) as? String)?.take(max).orEmpty()
    val id = field("id", 25).takeIf(postNumber::matches) ?: return null
    val handle = field("handle", 17).takeIf(screenName::matches) ?: return null
    val photos = JSONArray()
    val media = row.optJSONArray("photos")
    for (i in 0 until minOf(media?.length() ?: 0, 4)) {
        val url = media?.opt(i) as? String ?: continue
        if (allowLiveImage(url)) photos.put(url)
    }
    val counts = JSONArray()
    for (i in 0..3) {
        val count = row.optJSONArray("counts")?.opt(i) as? String
        counts.put(count?.take(18).orEmpty())
    }
    val body = field("body", 6000)
    val video = row.opt("video") == true
    if (body.isBlank() && !video && photos.length() == 0) return null
    return JSONObject().put("id", id).put("handle", handle).put("name", field("name", 80).ifBlank { handle.drop(1) })
        .put("age", field("age", 24)).put("body", body).put("photos", photos).put("video", video)
        .put("avatar", field("avatar", 4097).takeIf(::allowLiveImage).orEmpty()).put("counts", counts)
        .put("liked", row.opt("liked") == true).put("bookmarked", row.opt("bookmarked") == true)
}

/** One request at a time. A tab/account change invalidates even an already running callback. */
internal class LiveTimeline(
    private val script: String,
    private val current: () -> WebView?,
    private val receive: (JSONObject) -> Unit,
    private val showOfficial: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var source: WebView? = null
    private var generation = 0L
    private var requested = ""
    private var switched = false
    private var inFlight = false
    private val seen = mutableSetOf<String>()
    private val links = mutableMapOf<String, PostLink>()
    private var attempts = 0
    private var moving = false
    private var queued = false
    private val poll = Runnable { queued = false; request() }

    private fun schedule(delay: Long) {
        queued = handler.postDelayed(poll, delay)
    }

    fun stop() {
        generation++
        handler.removeCallbacks(poll)
        queued = false
        source = null
        inFlight = false
        moving = false
        switched = false
    }

    fun clear() {
        stop()
        seen.clear()
        links.clear()
        requested = ""
    }

    fun show(view: WebView, mode: String = "") {
        if (source === view && mode.isEmpty()) return
        stop()
        if (mode.isNotEmpty()) {
            requested = mode
            switched = false
            seen.clear()
        }
        source = view
        attempts = 0
        // A return from a post or another tab should not scroll a hidden document.
        if (seen.isEmpty()) request()
    }

    fun more() {
        if (source == null || inFlight || queued) return
        moving = true
        attempts = 0
        request()
    }

    fun post(id: String) = links[id]

    private fun request() {
        val view = source ?: return
        if (inFlight || current() !== view) return
        val ticket = generation
        inFlight = true
        val advance = moving
        moving = false
        val mode = JSONObject.quote(requested)
        view.evaluateJavascript("($script)($mode,$advance,$switched)") { raw ->
            if (generation != ticket || source !== view) return@evaluateJavascript
            inFlight = false
            if (current() !== view) return@evaluateJavascript
            val result = raw?.takeIf { it.length < 512_000 }?.let { runCatching { JSONObject(it) }.getOrNull() }
            val status = result?.optString("status")
            when (status) {
                "prompt" -> {
                    stop()
                    showOfficial()
                    return@evaluateJavascript
                }
                "switching" -> {
                    // Never click the same tab twice. Give the site time to replace its list.
                    switched = true
                    schedule(1100)
                    return@evaluateJavascript
                }
                "no-following" -> if (requested != "for-you" && seen.isEmpty()) {
                    requested = ""
                    receive(JSONObject().put("type", "following-empty")
                        .put("timeline", "x-following").put("photo", accountPhoto(result)))
                    return@evaluateJavascript
                }
                "ready" -> {
                    val rows = result.optJSONArray("posts") ?: JSONArray()
                    val accepted = JSONArray()
                    for (i in 0 until minOf(rows.length(), 20)) {
                        val row = rows.optJSONObject(i)?.let(::livePost) ?: continue
                        val id = row.optString("id")
                        val handle = row.optString("handle").removePrefix("@")
                        val link = PostLink.parse("https://x.com/$handle/status/$id") ?: continue
                        if (!seen.add(id)) continue
                        links[id] = link
                        accepted.put(row)
                    }
                    if (accepted.length() > 0) {
                        requested = ""
                        receive(JSONObject().put("type", "posts").put("items", accepted)
                            .put("photo", accountPhoto(result)).put("timeline", result.optString("selected")
                                .takeIf { it == "for-you" || it == "x-following" }))
                        return@evaluateJavascript
                    }
                }
            }
            attempts++
            if (attempts >= if (seen.isEmpty()) 26 else 12) {
                val reason = when {
                    requested.isNotEmpty() && !switched && status == "waiting" && !result.has("posts") -> "当前页面未提供该时间线"
                    seen.isEmpty() -> "暂时没有读到帖子"
                    else -> "暂时没有更多帖子"
                }
                receive(JSONObject().put("type", "empty").put("reason", reason))
                requested = ""
                return@evaluateJavascript
            }
            // A virtualized timeline can keep a few screenfuls of already seen rows.
            if (status == "ready" && seen.isNotEmpty() && attempts % 2 == 0) moving = true
            schedule(if (status == "moving") 340 else 590)
        }
    }

    private fun accountPhoto(result: JSONObject) = result.optString("photo").takeIf {
        it.startsWith("https://pbs.twimg.com/profile_images/") && allowLiveImage(it)
    }
}
