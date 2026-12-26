package app.chuan

import android.webkit.WebResourceResponse
import okhttp3.HttpUrl
import okhttp3.Request
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

// X uses page-local MediaSource blobs. Match only the actual CDN master
// playlists requested by the timeline to the IDs of visible video posters.
internal class XPlaylists {
    private val urls = ConcurrentHashMap<String, HttpUrl>()

    fun observe(url: String) {
        if (!url.startsWith("https://video.twimg.com/")) return
        val source = Network.X.secure(url) ?: return
        if (source.host != "video.twimg.com") return
        val media = MASTER.matchEntire(source.encodedPath)?.groupValues?.get(1)
            ?: GIF.matchEntire(source.encodedPath)?.groupValues?.get(1) ?: return
        urls[media] = source
    }

    operator fun get(media: String) = urls[media]

    companion object {
        private val MASTER = Regex("/((?:amplify_video|ext_tw_video)/[0-9]{1,24})/pl/[A-Za-z0-9_-]+[.]m3u8")
        private val GIF = Regex("/(tweet_video/[A-Za-z0-9_-]+)[.]mp4")
        private val THUMB = Regex("/(amplify_video|ext_tw_video)_thumb/([0-9]{1,24})/img/[^/]+")
        private val GIF_THUMB = Regex("/tweet_video_thumb/([A-Za-z0-9_-]+)[.][a-zA-Z]+")
        fun fromPoster(poster: HttpUrl): String? {
            if (poster.host != "pbs.twimg.com") return null
            THUMB.matchEntire(poster.encodedPath)?.let { return it.groupValues[1] + "/" + it.groupValues[2] }
            return GIF_THUMB.matchEntire(poster.encodedPath)?.let { "tweet_video/" + it.groupValues[1] }
        }
    }
}

// Give the shell opaque, same-origin routes only for children of this clip.
// No platform URLs, redirects, cookies, key requests or arbitrary hosts.
internal class VideoPlaylist(private val media: String) {
    private val paths = ConcurrentHashMap<String, HttpUrl>()
    private val keys = ConcurrentHashMap<HttpUrl, String>()

    operator fun get(name: String) = paths[name]

    private fun route(base: HttpUrl, path: String): String {
        require(path.length in 1..4096 && path.none { it <= ' ' || it == '\\' || it == '"' })
        val child = requireNotNull(base.resolve(path))
        require(child.isHttps && child.port == 443 && child.host == "video.twimg.com" &&
            child.username.isEmpty() && child.password.isEmpty() && child.fragment == null)
        val prefix = "/$media/"
        require(child.encodedPath.startsWith(prefix) && CHILD.matches(child.encodedPath.removePrefix(prefix)))
        val key = keys.computeIfAbsent(child) {
            require(keys.size < 16_384)
            UUID.randomUUID().toString() + "." + it.encodedPath.substringAfterLast('.')
        }
        paths[key] = child
        return key
    }

    fun rewrite(base: HttpUrl, raw: String): String {
        require(raw.startsWith("#EXTM3U"))
        return raw.lineSequence().joinToString("\n") { line ->
            val text = line.trim()
            when {
                text.isEmpty() -> ""
                text.startsWith("#EXT-X-KEY:") || text.startsWith("#EXT-X-SESSION-KEY:") ||
                    text.startsWith("#EXT-X-CONTENT-STEERING:") -> throw IllegalArgumentException()
                text.startsWith('#') -> URI.replace(text) { "URI=\"" + route(base, it.groupValues[1]) + "\"" }
                else -> route(base, text)
            }
        }
    }

    companion object {
        private val CHILD = Regex("(?:pl|vid|aud)/[a-zA-Z0-9_./-]+[.](?:m3u8|mp4|m4s|ts|aac)")
        private val URI = Regex("URI=\"([^\"]+)\"")
    }
}

internal class TimelineVideos {
    @Volatile var observed = XPlaylists()
        private set

    private class Clip(val network: Network, val media: String, val direct: HttpUrl?) {
        val root = if (direct != null || media.startsWith("tweet_video/")) "index.mp4" else "index.m3u8"
    }

    private val clips = ConcurrentHashMap<String, Clip>()
    private val tokens = mutableMapOf<Pair<Network, String>, String>()
    // Retain master references for scrolling back, but keep detailed
    // segment indexes only for recently played videos.
    private val recent = object : LinkedHashMap<Clip, VideoPlaylist>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Clip, VideoPlaylist>?) = size > 3
    }

    fun register(network: Network, poster: HttpUrl?, src: String): String? {
        val direct = if (network == Network.INSTAGRAM)
            network.image(src)?.takeIf { it.encodedPath.endsWith(".mp4", ignoreCase = true) } ?: return null
        else null
        val media = direct?.toString() ?: XPlaylists.fromPoster(poster ?: return null) ?: return null
        val token = tokens.getOrPut(network to media) { UUID.randomUUID().toString() }
        val clip = clips.computeIfAbsent(token) { Clip(network, media, direct) }
        return token + "/" + clip.root
    }

    fun clear(network: Network) {
        if (network == Network.X) observed = XPlaylists()
        clips.entries.filter { it.value.network == network }.forEach { clips.remove(it.key) }
        tokens.keys.removeAll { it.first == network }
        synchronized(recent) { recent.keys.removeAll { it.network == network } }
    }

    fun load(path: String, range: String?): WebResourceResponse? {
        val token = path.substringBefore('/')
        val clip = clips[token] ?: return null
        val name = path.substringAfter('/')
        val playlist = synchronized(recent) {
            if (clips[token] !== clip) return null
            recent.getOrPut(clip) { VideoPlaylist(clip.media) }
        }
        val url = (if (name == clip.root) clip.direct ?: observed[clip.media] else playlist[name]) ?: return null
        val list = name.endsWith(".m3u8")
        val limit = if (list) 1024L * 1024 else 12L * 1024 * 1024
        val request = Request.Builder().url(url)
        if (!list && range != null) {
            if (!range.matches(Regex("bytes=[0-9]{1,12}-[0-9]{0,12}"))) return null
            // Bound open-ended progressive MP4 reads when seeking.
            val bytes = if (name == "index.mp4" && range.endsWith('-')) {
                val start = range.removePrefix("bytes=").dropLast(1).toLong()
                range + (start + 2 * 1024 * 1024 - 1)
            } else range
            request.header("Range", bytes)
        }
        try {
            Sources.http.newCall(request.build()).execute().use { response ->
                if (response.code !in setOf(200, 206)) return null
                val body = response.body ?: return null
                if (body.contentLength() > limit || body.source().request(limit + 1) || clips[token] !== clip) return null
                val headers = mutableMapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff")
                val bytes: ByteArray
                val mime: String
                if (list) {
                    mime = "application/vnd.apple.mpegurl"
                    bytes = playlist.rewrite(url, body.string()).toByteArray()
                } else {
                    val type = body.contentType()?.let { it.type + "/" + it.subtype } ?: return null
                    if (type !in setOf("video/mp4", "audio/mp4", "video/mp2t", "audio/aac",
                            "video/iso.segment", "audio/iso.segment", "application/octet-stream")) return null
                    mime = if (type == "application/octet-stream") "video/mp4" else type
                    bytes = body.bytes()
                    headers["Accept-Ranges"] = "bytes"
                    response.header("Content-Range")?.let { headers["Content-Range"] = it }
                }
                headers["Content-Length"] = bytes.size.toString()
                return WebResourceResponse(mime, null, response.code,
                    if (response.code == 206) "Partial Content" else "OK", headers, bytes.inputStream())
            }
        } catch (_: IOException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        }
    }
}
