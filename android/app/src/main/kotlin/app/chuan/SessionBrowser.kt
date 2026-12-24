package app.chuan

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.*
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.edit
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.coroutines.resume

// No ChuanNative bridge, shared cookie jars or secrets in React. One persistent
// WebView profile per platform. A failed account change never replaces the old one.
internal class SessionBrowser(
    private val activity: MainActivity,
    private val container: FrameLayout,
    private val prefs: SharedPreferences,
    private val media: FollowingMedia
) {
    private val script by lazy {
        activity.assets.open("following.js").bufferedReader().use { it.readText() }
    }
    private val readers = mutableMapOf<Network, Job>()
    private data class Feed(val network: Network, val forYou: Boolean)
    private val pages = mutableMapOf<Feed, Page>()
    // A prompted head refresh must not displace a working pagination cursor.
    private val pendingHeads = mutableMapOf<Feed, Page>()
    private var cancelLogin: (() -> Unit)? = null
    private var openViews = 0

    private fun key(network: Network) = "session." + network.id
    private fun limitKey(network: Network) = "retryAt." + network.id
    private fun limited(network: Network): String? {
        val remaining = prefs.getLong(limitKey(network), 0L) - System.currentTimeMillis()
        if (remaining <= 0) return null
        val minutes = 1 + (remaining - 1) / 60_000
        return "平台暂时限制访问（HTTP 429），请在 " + minutes + " 分钟后重试"
    }
    private fun profile(network: Network) = prefs.getString(key(network), null)
    fun connected(network: Network) = profile(network) != null
    private fun updateDebugging() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG && openViews == 0 && Network.entries.none(::connected))
    }

    private fun requireProfiles() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE))
            throw FeedError("此设备暂不支持独立登录会话，请更新 Android System WebView")
    }

    // AndroidX can delete a loaded profile only after a process restart. Also
    // collect abandoned login attempts after a process death, without loading them.
    fun collectRetired() {
        updateDebugging()
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        val store = ProfileStore.getInstance()
        val retained = Network.entries.mapNotNull { profile(it) }
        for (name in store.allProfileNames) {
            if (name.matches(Regex("chuan-(ig|x)-[0-9a-f-]{36}")) && name !in retained)
                runCatching { store.deleteProfile(name) }
        }
    }

    private fun clearProfile(name: String) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        val old = ProfileStore.getInstance().getProfile(name) ?: return
        val cookies = old.cookieManager
        cookies.removeAllCookies { cookies.flush() }
        old.webStorage.deleteAllData()
    }

    fun onBack(): Boolean {
        val cancel = cancelLogin ?: return false
        cancel()
        return true
    }

    private fun discard(network: Network) {
        pages.keys.filter { it.network == network }.forEach { pages.remove(it)?.close() }
        pendingHeads.keys.filter { it.network == network }.forEach { pendingHeads.remove(it)?.close() }
        media.clear(network)
    }

    fun stopReading(discardPages: Boolean = false) {
        readers.values.toList().forEach { it.cancel() }
        if (discardPages) Network.entries.forEach(::discard)
    }

    suspend fun logout(network: Network): Boolean {
        requireProfiles()
        readers[network]?.cancelAndJoin()
        val previous = profile(network) ?: return true
        discard(network)
        clearProfile(previous)
        prefs.edit { remove(key(network)) }
        updateDebugging()
        return true
    }

    @SuppressLint("SetJavaScriptEnabled")
    private inner class Page(val network: Network, name: String) : WebViewClient() {
        val view = WebView(activity)
        val cursor = UUID.randomUUID().toString()
        val seen = mutableSetOf<String>()
        @Volatile private var playlists: XPlaylists? = null
        var prompting = false
        var reviewed = false
        private var closed = false
        var showFailure: ((String?) -> Unit)? = null
        var failure: String? = null
            set(value) {
                field = value
                showFailure?.invoke(value)
            }
        var location: TextView? = null
        init {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                WebViewCompat.setProfile(view, name)
            } else throw FeedError("此设备暂不支持独立登录会话")
            view.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                mediaPlaybackRequiresUserGesture = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            view.isSaveEnabled = false
            view.webViewClient = this
            view.webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(message: ConsoleMessage) = true
            }
            openViews++
            updateDebugging()
        }

        fun attachReader() {
            if (network == Network.X) playlists = media.videos.observed
            view.clearFocus()
            view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            view.isFocusableInTouchMode = false
            view.isFocusable = false
            view.isClickable = false
            // The review overlay uses a weighted LinearLayout with height 0.
            // Restore the full reader viewport when returning to FrameLayout.
            container.addView(view, 0, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }

        fun resumeReading() {
            prompting = false
            reviewed = false
            view.visibility = View.VISIBLE
            view.onResume()
        }

        fun showForReview() {
            playlists = null
            container.removeView(view)
            view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            view.isClickable = true
            view.isFocusableInTouchMode = true
            view.visibility = View.VISIBLE
            view.onResume()
        }

        private fun promptError(state: String): FeedError {
            prompting = true
            return FeedError(if (state == "terms") "服务条款更新通知" else "有网页提示待处理", cursor)
        }

        fun pause() {
            if (closed) return
            view.visibility = View.INVISIBLE
            view.onPause()
        }

        fun close() {
            if (closed) return
            closed = true
            playlists = null
            (view.parent as? ViewGroup)?.removeView(view)
            view.stopLoading()
            view.destroy()
            openViews--
            updateDebugging()
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return request.url.scheme != "https"
            return network.site(request.url.toString()) == null
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            if (!request.isForMainFrame && request.method == "GET" && request.url.host == "video.twimg.com")
                playlists?.observe(request.url.toString())
            if (!request.isForMainFrame || network.site(request.url.toString()) != null) return null
            return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), null)
        }

        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
            val target = network.site(url)
            if (target == null) {
                view.stopLoading()
                failure = "请在平台官方网页内登录"
            } else {
                // Chromium may start its built-in error document *after* the
                // HTTP callback. Keep the explanation for a failed navigation.
                limited(network)?.let { failure = it }
                location?.text = target.host
            }
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame && failure == null) {
                failure = limited(network) ?: "网页载入失败，请检查网络和系统 WebView"
            }
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (request.isForMainFrame) failure = when (response.statusCode) {
                401 -> "登录已过期，请重新登录"
                403 -> "平台拒绝访问，请在来源中检查登录"
                429 -> {
                    val header = response.responseHeaders?.entries?.firstOrNull {
                        it.key.equals("Retry-After", ignoreCase = true)
                    }?.value
                    val deadline = retryAfter(header, System.currentTimeMillis())
                    prefs.edit { putLong(limitKey(network), deadline) }
                    limited(network) ?: "平台暂时限制访问，请稍后刷新"
                }
                else -> "网页请求失败（HTTP " + response.statusCode + "），请稍后刷新"
            }
        }

        private suspend fun inspect(verify: Boolean, maySwitch: Boolean, forYou: Boolean, advance: Boolean = false): JSONObject? {
            if (network.site(view.url.orEmpty()) == null) return null
            val expression = "(" + script + ")('" + network.id + "'," + verify + "," + maySwitch + "," + forYou + "," + advance + ")"
            val raw = suspendCancellableCoroutine<String?> { continuation ->
                view.evaluateJavascript(expression) { if (continuation.isActive) continuation.resume(it) }
            }
            if (raw == null || raw.length > 512_000) return null
            return runCatching { JSONObject(raw) }.getOrNull()
        }

        suspend fun read(verify: Boolean, forYou: Boolean = false): JSONArray {
            val label = if (forYou) "为你推荐" else "正在关注"
            var switchesLeft = if (network == Network.X) 3 else 1
            var last = "wait"
            var stable = 0
            // Wait for actual rendered content, not onPageFinished (these sites are SPAs).
            val result = withTimeoutOrNull(if (verify) 12_000L else 25_000L) {
                var rows: JSONArray? = null
                while (rows == null) {
                    delay(500)
                    (limited(network) ?: failure)?.let { throw FeedError(it) }
                    val response = inspect(verify, switchesLeft > 0, forYou) ?: continue
                    val state = response.optString("state")
                    stable = if (state == last) stable + 1 else 1
                    last = state
                    when (state) {
                        "signedIn" -> if (verify && stable >= 2) rows = JSONArray()
                        // A click during hydration can be ignored. Only the script's
                        // subsequent check of aria-selected confirms the new timeline.
                        "switch" -> { switchesLeft--; delay(1500) }
                        "ready" -> if (!verify && stable >= 2) {
                            val posts = response.getJSONArray("posts")
                            if (posts.length() > 0 || stable >= 4) rows = posts
                        }
                        "prompt", "terms" -> if (stable >= 4) {
                            if (verify) throw FeedError("请先处理网页提示")
                            throw promptError(state)
                        }
                        "unselected" -> if (stable >= 4) throw FeedError("未能切换到“$label”，请在来源中打开平台首页检查")
                        "challenge" -> throw FeedError("平台要求验证，请在来源中重新登录")
                        "expired" -> if (stable >= 3) throw FeedError(if (verify) "请先完成网页登录" else "登录已过期，请重新登录")
                        "unsupported" -> if (stable >= 10) throw FeedError("未找到“$label”页面，请检查平台支持或稍后刷新")
                        "empty" -> if (stable >= 20) throw FeedError("“$label”没有可识别的帖子，请在来源中打开平台首页检查")
                    }
                }
                rows
            }
            return result ?: throw FeedError(if (verify) "无法确认登录，请打开平台首页后重试" else "“$label”读取超时，请检查网络和登录状态")
        }

        // Continue the very same rendered page. A single viewport may contain
        // only old cards, and the site's virtual list updates asynchronously.
        suspend fun more(forYou: Boolean): Pair<JSONArray, Boolean> {
            resumeReading()
            val found = linkedMapOf<String, JSONObject>()
            var promptChecks = 0
            var steps = 0
            var edges = 0
            var advance = false
            val hasMore = withTimeoutOrNull(16_000L) {
                delay(180)
                while (isActive) {
                    (limited(network) ?: failure)?.let { throw FeedError(it) }
                    val response = inspect(false, false, forYou, advance)
                    val state = response?.optString("state")
                    if (state != "prompt" && state != "terms") promptChecks = 0
                    when (state) {
                        "ready", "empty" -> {
                            val rows = response.optJSONArray("posts") ?: JSONArray()
                            for (i in 0 until rows.length()) {
                                val row = rows.optJSONObject(i) ?: continue
                                val url = row.optString("url")
                                if (!network.post(url)) continue
                                val id = network.postId(url)
                                if (id !in seen) found.putIfAbsent(id, row)
                                if (found.size == 20) break
                            }
                            if (found.size >= 6 || (found.isNotEmpty() && (steps >= 3 || edges >= 2))) {
                                return@withTimeoutOrNull true
                            }
                            if (edges >= 5) return@withTimeoutOrNull false
                            if (steps >= 8) break
                            advance = true
                        }
                        "moved" -> {
                            steps++
                            edges = 0
                            advance = false
                            delay(480)
                        }
                        "edge" -> {
                            edges++
                            advance = false
                            delay(750)
                        }
                        "prompt", "terms" -> {
                            // A closing dialog can survive a few animation frames.
                            // Return collected cards first, then surface a persistent prompt.
                            if (found.isNotEmpty()) return@withTimeoutOrNull true
                            if (++promptChecks >= 4) throw promptError(state)
                            delay(400)
                        }
                        "expired" -> throw FeedError("登录已过期，请在来源中重新登录")
                        "challenge" -> throw FeedError("平台要求验证，请在来源中重新登录")
                        "unselected", "unsupported" -> throw FeedError("平台页面已变化，请刷新动态")
                        else -> delay(500)
                    }
                }
                null
            }
            if (hasMore == null && found.isEmpty()) throw FeedError("暂未加载到更多动态")
            return JSONArray(found.values.toList()) to (hasMore ?: true)
        }
    }

    suspend fun openPage(network: Network, review: Boolean, prompt: String = ""): Boolean {
        requireProfiles()
        limited(network)?.let { throw FeedError(it) }
        if (cancelLogin != null) throw FeedError("请先完成当前登录")
        readers[network]?.cancelAndJoin()
        val name = if (review) profile(network) ?: throw FeedError("请先登录")
            else "chuan-" + network.id + "-" + UUID.randomUUID()
        // Reuse the exact page that raised the dialog. Opening a new /home
        // shares login cookies but does not reproduce a scroll-triggered notice.
        val reader = if (review && prompt.isNotEmpty()) {
            (pages.values + pendingHeads.values).singleOrNull {
                it.network == network && it.cursor == prompt && it.prompting
            } ?: throw FeedError("网页已更新，请刷新动态")
        } else null
        val page = reader ?: Page(network, name)
        val overlay = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(activity.getColor(android.R.color.background_light))
        }
        val actions = Channel<Boolean>(Channel.CONFLATED)
        var checking: Job? = null
        fun cancelAttempt() {
            actions.trySend(false)
            checking?.cancel()
        }
        val cancel = Button(activity).apply { text = if (review) "返回" else "取消"; setOnClickListener { cancelAttempt() } }
        val done = Button(activity).apply {
            text = if (reader != null) "继续" else if (review) "刷新" else "完成"
            setOnClickListener { actions.trySend(true) }
        }
        val title = TextView(activity).apply {
            text = network.domain
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.DKGRAY)
        }
        val bar = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(cancel)
            addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(done)
        }
        val status = TextView(activity).apply {
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.DKGRAY)
            visibility = View.GONE
        }
        page.location = title
        page.showFailure = { message ->
            status.text = message
            status.visibility = if (message == null) View.GONE else View.VISIBLE
            done.isEnabled = message == null
        }
        overlay.addView(bar)
        overlay.addView(status)
        reader?.showForReview()
        overlay.addView(page.view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val shell = container.getChildAt(container.childCount - 1)
        val accessibility = shell.importantForAccessibility
        try {
            shell.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            container.addView(overlay)
            page.view.requestFocus()
            cancelLogin = ::cancelAttempt
            if (reader == null) page.view.loadUrl(if (review) network.home else network.login)
            if (review) {
                // Keep the existing profile intact. The user handles any platform
                // prompts and can return without triggering another network read.
                val confirmed = withTimeoutOrNull(600_000) { actions.receive() } ?: false
                if (reader != null) reader.reviewed = confirmed
                return confirmed
            }
            val authorized = withTimeoutOrNull(600_000) {
                while (actions.receive()) {
                    done.isEnabled = false
                    status.visibility = View.VISIBLE
                    status.text = "正在检查登录…"
                    try {
                        val current = network.site(page.view.url.orEmpty())
                        val path = current?.encodedPath
                        if (path != null && path != network.site(network.home)?.encodedPath &&
                            page.failure == null && !path.contains("login") && !path.contains("challenge") &&
                            !path.contains("checkpoint") && !path.contains("two_factor")) page.view.loadUrl(network.home)
                        coroutineScope {
                            checking = coroutineContext.job
                            page.read(verify = true)
                        }
                        return@withTimeoutOrNull true
                    } catch (_: CancellationException) {
                        ensureActive()
                        return@withTimeoutOrNull false
                    } catch (e: FeedError) {
                        status.text = e.message
                        done.isEnabled = true
                    } finally {
                        checking = null
                    }
                }
                false
            } ?: throw FeedError("登录超时，请重新登录")
            if (!authorized || actions.tryReceive().getOrNull() == false) return false
            val old = profile(network)
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                WebViewCompat.getProfile(page.view).cookieManager.flush()
            }
            prefs.edit { putString(key(network), name); putBoolean("demo", false) }
            discard(network)
            old?.let { clearProfile(it) }
            return true
        } finally {
            cancelLogin = null
            actions.close()
            if (reader != null && (reader in pages.values || reader in pendingHeads.values)) {
                page.showFailure = null
                page.location = null
                page.pause()
                overlay.removeView(page.view)
                page.attachReader()
            } else page.close()
            container.removeView(overlay)
            shell.importantForAccessibility = accessibility
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (!review && profile(network) != name) clearProfile(name)
        }
    }

    suspend fun timeline(network: Network, forYou: Boolean, after: String, retain: String): JSONObject {
        require(!forYou || network == Network.X)
        requireProfiles()
        if (cancelLogin != null) throw FeedError("请先返回首页")
        limited(network)?.let { throw FeedError(it) }
        val feed = Feed(network, forYou)
        if (after.isNotEmpty() && (pages[feed]?.cursor != after || readers[network]?.isActive == true))
            throw FeedError("动态已更新，请重试")
        readers[network]?.cancelAndJoin()
        val name = profile(network) ?: throw FeedError("请先在来源中登录")
        try {
            return coroutineScope {
                val previous = pages[feed]
                val continuing = after.isNotEmpty()
                val pending = if (continuing) null else pendingHeads.remove(feed)
                val page = when {
                    continuing -> requireNotNull(previous)
                    pending?.reviewed == true -> pending
                    else -> {
                        pending?.close()
                        Page(network, name)
                    }
                }
                val job = coroutineContext.job
                readers[network] = job
                try {
                    val (rows, more) = if (continuing) page.more(forYou) else {
                        if (page === pending) page.resumeReading() else {
                            page.attachReader()
                            page.view.loadUrl(network.home)
                        }
                        val first = page.read(verify = false, forYou = forYou)
                        first to (first.length() > 0)
                    }
                    ensureActive()
                    if (profile(network) != name) throw FeedError("登录已变更，请刷新")
                    val posts = media.accept(network, rows)
                    // A head refresh must not reset the scroll position of a
                    // timeline already being read. Use it only for fresh items.
                    val keepPosition = !continuing && previous?.cursor == retain
                    val next = when {
                        keepPosition -> previous
                        more -> page
                        else -> null
                    }
                    if (next != null) {
                        for (i in 0 until posts.length()) {
                            next.seen.add(network.postId(posts.getJSONObject(i).getString("url")))
                        }
                        pages[feed] = next
                    } else pages.remove(feed)
                    if (previous != null && previous !== next) previous.close()
                    JSONObject().put("posts", posts).put("cursor", next?.cursor.orEmpty())
                } catch (e: FeedError) {
                    if (!continuing && page.prompting) pendingHeads[feed] = page
                    throw e
                } finally {
                    if (readers[network] === job) readers.remove(network)
                    if (pages[feed] === page || pendingHeads[feed] === page) page.pause() else page.close()
                }
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            throw FeedError("读取已暂停，请刷新")
        }
    }
}
