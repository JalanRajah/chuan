package app.chuan

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TimelineVideosTest {
    private val x = Network.X
    private val base = "https://video.twimg.com/amplify_video/123/pl/master.m3u8?tag=source"
    private val poster = "https://pbs.twimg.com/amplify_video_thumb/123/img/cover.jpg"

    @Test fun onlyMasterMatchesTheCorrectThumbnail() {
        val index = XPlaylists()
        val id = requireNotNull(XPlaylists.fromPoster(poster.toHttpUrl()))
        for (invalid in listOf(base.replace("https:", "http:"), base.replace(".com/", ".com.bad/"),
            base.replace(".com/", ".com:8080/"), base.replace("video.", "user@video."),
            base.replace("pl/", "pl/avc1/480x320/"), base.replace("pl/", "aud/"))) {
            index.observe(invalid)
        }
        assertNull(index[id])
        index.observe(base)
        index.observe(base.replace("pl/", "pl/mp4a/123/"))
        assertEquals(base.toHttpUrl(), index[id])
        assertNull(index["ext_tw_video/123"])
        assertNull(index["amplify_video/321"])
        assertNull(XPlaylists.fromPoster(poster.replace("pbs.", "other.").toHttpUrl()))
        val gif = "https://video.twimg.com/tweet_video/Gif_A.mp4"
        index.observe(gif)
        assertEquals(gif.toHttpUrl(), index["tweet_video/Gif_A"])
    }

    @Test fun rewriteHlsWithOpaqueAudioAndVideoRoutes() {
        val playlist = VideoPlaylist("amplify_video/123")
        val audio = "/amplify_video/123/pl/mp4a/128/audio.m3u8?tag=test"
        val video = "avc1/720x480/video.m3u8"
        val raw = "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,URI=\"$audio\"\n#EXT-X-STREAM-INF:BANDWIDTH=320000\n$video\n"
        val local = playlist.rewrite(base.toHttpUrl(), raw)
        assertEquals(local, playlist.rewrite(base.toHttpUrl(), raw))
        assertFalse(local.contains("amplify_video"))
        assertFalse(local.contains("tag="))
        val audioKey = local.lines()[1].substringAfter("URI=\"").substringBefore('"')
        val videoKey = local.lines()[3]
        assertEquals(base.toHttpUrl().resolve(audio), playlist[audioKey])
        assertEquals(base.toHttpUrl().resolve(video), playlist[videoKey])
        val media = "#EXTM3U\n#EXT-X-MAP:URI=\"/amplify_video/123/vid/avc1/init.mp4\"\n" +
            "#EXTINF:3,\n/amplify_video/123/vid/avc1/1.m4s\n#EXT-X-ENDLIST"
        val lines = playlist.rewrite(requireNotNull(playlist[videoKey]), media).lines()
        assertEquals("1.m4s", playlist[lines[3]]?.pathSegments?.last())
        assertTrue(lines[1].endsWith(".mp4\""))
        assertNull(playlist["../other"])
    }

    @Test fun rejectUntrustedPlaylistAndKeyReferences() {
        val playlist = VideoPlaylist("amplify_video/123")
        for (child in listOf("http://video.twimg.com/amplify_video/123/vid/file.m4s",
            "https://example.org/amplify_video/123/pl/master.m3u8", "//localhost/a", "file:///test",
            "/amplify_video/456/vid/a.mp4", "/amplify_video/123/vid/../../invalid.mp4",
            "#EXT-X-MAP:URI=\"https://example.org/a.mp4\"",
            "#EXT-X-KEY:METHOD=AES-128,URI=\"key\"")) {
            assertThrows(IllegalArgumentException::class.java) {
                playlist.rewrite(base.toHttpUrl(), "#EXTM3U\n$child")
            }
        }
    }

    @Test fun tokensAreScopedToSessionAndNoUrlsReachTheShell() {
        val media = FollowingMedia()
        val row = JSONObject().put("url", "https://x.com/test/status/1")
            .put("user", JSONObject().put("username", "test"))
            .put("created_at", 1700000000000L).put("text", "test")
            .put("media", poster).put("videoSrc", base)
        fun read() = media.accept(x, JSONArray().put(row)).getJSONObject(0)
        assertFalse(read().has("video"))
        row.put("hasVideo", true)
        val clip = read().getString("video")
        assertTrue(clip.matches(Regex("[a-f0-9-]{36}/index[.]m3u8")))
        assertFalse(read().toString().contains("twimg.com"))
        assertEquals(clip, read().getString("video"))
        val old = media.videos.observed
        assertNull(old["amplify_video/123"])
        media.clear(x)
        old.observe(base)
        assertNull(media.videos.observed["amplify_video/123"])
        assertNull(media.videos.load(clip, null))
        assertNotEquals(clip, read().getString("video"))
        val ig = Network.INSTAGRAM
        assertNull(media.videos.register(ig, null, "blob:https://instagram.com/item"))
        assertNull(media.videos.register(ig, null, "https://example.org/video.mp4"))
        assertTrue(media.videos.register(ig, null, "https://scontent.cdninstagram.com/clip.mp4?tag=1")!!
            .endsWith("/index.mp4"))
    }
}
