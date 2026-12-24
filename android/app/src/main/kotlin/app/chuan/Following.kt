package app.chuan

import android.webkit.WebResourceResponse
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

// Retry-After may be a delay in seconds or an HTTP date. A missing or
// malformed header should not turn an automatic refresh into a retry loop.
internal fun retryAfter(header: String?, now: Long): Long {
    val seconds = header?.trim()?.toLongOrNull()
    if (seconds != null && seconds in 1..((Long.MAX_VALUE - now) / 1000)) return now + seconds * 1000
    val date = runCatching {
        ZonedDateTime.parse(header.orEmpty(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
    }.getOrNull()
    return date?.takeIf { it > now } ?: now + 15 * 60_000
}

internal enum class Network(val id: String, val domain: String, val login: String, val home: String) {
    INSTAGRAM("ig", "instagram.com", "https://www.instagram.com/accounts/login/", "https://www.instagram.com/?variant=following"),
    X("x", "x.com", "https://x.com/i/flow/login", "https://x.com/home");

    internal fun secure(raw: String): HttpUrl? {
        if (raw.length > 4096 || raw.any { it <= ' ' || it == '\\' } ||
            raw.substringAfter("://").substringBefore('/').contains('@')) return null
        return raw.toHttpUrlOrNull()?.takeIf {
            it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty()
        }
    }

    fun site(raw: String) = secure(raw)?.takeIf { it.host == domain || it.host == "www.$domain" }

    fun image(raw: String) = secure(raw)?.takeIf {
        when (this) {
            INSTAGRAM -> it.host.endsWith(".cdninstagram.com") || it.host.endsWith(".fbcdn.net")
            X -> it.host == "pbs.twimg.com" && it.pathSegments.firstOrNull() in
                setOf("media", "amplify_video_thumb", "ext_tw_video_thumb", "tweet_video_thumb")
        }
    }

    fun avatar(raw: String) = when (this) {
        INSTAGRAM -> image(raw)
        X -> secure(raw)?.takeIf {
            it.host == "pbs.twimg.com" && it.encodedPath.matches(Regex("/profile_images/[0-9]+/[A-Za-z0-9_.-]+"))
        }
    }

    fun post(url: String) = isPostUrl(url) && site(url) != null

    // X handles and Instagram permalink prefixes can change for the same post.
    fun postId(url: String) = url.trimEnd('/').substringAfterLast('/')
}

// The app shell gets temporary local media identifiers, never arbitrary remote URLs.
// The client has no cookie jar, does not follow redirects and never uses WebView credentials.
internal class FollowingMedia {
    val videos = TimelineVideos()
    private val urls = ConcurrentHashMap<String, Pair<Network, HttpUrl>>()
    private val mediaIds = mutableMapOf<Pair<Network, String>, String>()

    fun clear(network: Network) {
        videos.clear(network)
        urls.entries.filter { it.value.first == network }.forEach { urls.remove(it.key) }
        mediaIds.keys.removeAll { it.first == network }
    }

    fun accept(network: Network, rows: JSONArray): JSONArray {
        val result = JSONArray()
        val images = mutableMapOf<String, Pair<Network, HttpUrl>>()
        fun register(id: String, location: HttpUrl): String {
            val key = mediaIds.getOrPut(network to id) { UUID.randomUUID().toString() }
            images[key] = network to location
            return key
        }
        val seen = mutableSetOf<String>()
        for (index in 0 until minOf(20, rows.length())) {
            val row = rows.optJSONObject(index) ?: continue
            val url = row.optString("url")
            val author = row.optJSONObject("user") ?: continue
            val username = author.optString("username")
            val text = row.optString("text").trim()
            val created = row.optLong("created_at")
            if (!network.post(url) || !username.matches(Regex("""[\w.]{1,30}""")) ||
                text.isBlank() || created <= 0 || !seen.add(network.postId(url))) continue
            val user = JSONObject().put("username", username).put("name", author.optString("name").take(80))
            network.avatar(author.optString("avatar"))?.let { location ->
                user.put("avatar", register("avatar:$location", location))
            }
            val post = JSONObject().put("url", url).put("user", user)
                .put("text", text.take(5000)).put("created_at", created)
            val picture = network.image(row.optString("media"))
            picture?.let { location ->
                post.put("media", register(network.postId(url), location))
            }
            if (row.optBoolean("hasVideo")) {
                videos.register(network, picture, row.optString("videoSrc"))?.let { post.put("video", it) }
            }
            result.put(post)
        }
        if (rows.length() > 0 && result.length() == 0) throw FeedError("未识别到有效的动态")
        urls.putAll(images)
        return result
    }

    fun load(key: String): WebResourceResponse? {
        val item = urls[key] ?: return null
        val request = Request.Builder().url(item.second).header("Accept", "image/*").build()
        try {
            Sources.http.newCall(request).execute().use { response ->
                val body = response.body ?: return null
                if (!response.isSuccessful) return null
                val type = body.contentType()?.toString()?.substringBefore(';') ?: return null
                if (type !in setOf("image/jpeg", "image/png", "image/avif", "image/webp")) return null
                val limit = 5L * 1024 * 1024
                if (body.contentLength() > limit || body.source().request(limit + 1) || urls[key] != item) return null
                return WebResourceResponse(type, null, 200, "OK",
                    mapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff"),
                    body.bytes().inputStream())
            }
        } catch (_: IOException) {
            return null
        }
    }
}
