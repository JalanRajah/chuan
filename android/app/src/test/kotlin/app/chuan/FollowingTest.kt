package app.chuan

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FollowingTest {
    private val ig = Network.INSTAGRAM
    private val x = Network.X

    @Test fun honorPlatformRetryAfter() {
        val now = 1_700_000_000_000L
        assertEquals(now + 120_000L, retryAfter("120", now))
        assertEquals(now + 60_000L, retryAfter("Tue, 14 Nov 2023 22:14:20 GMT", now))
        assertEquals(now + 900_000L, retryAfter(null, now))
        assertEquals(now + 900_000L, retryAfter("-60", now))
    }

    @Test fun platformNavigationIsScoped() {
        for (network in Network.entries) {
            assertNotNull(network.site(network.home))
            assertNotNull(network.site(network.login))
            assertNull(network.site("https://example.org"))
            assertNull(network.site("https://example.org@" + network.domain + "/"))
            assertNull(network.site("https://" + network.domain + ".example.org/"))
            assertNull(network.site("https://" + network.domain + ":4430/"))
            assertNull(network.site("http://" + network.domain + "/"))
            assertNull(network.site("javascript:void(0)"))
            assertNull(network.site("intent://login"))
        }
        assertNull(ig.site(x.home))
        assertNull(x.site(ig.home))
    }

    @Test fun imageHostsAreScoped() {
        assertNotNull(ig.image("https://scontent.cdninstagram.com/test.jpg"))
        assertNotNull(ig.image("https://images.fbcdn.net/pic.webp"))
        assertNotNull(x.image("https://pbs.twimg.com/media/file?format=jpg"))
        assertNotNull(x.image("https://pbs.twimg.com/amplify_video_thumb/123/img/cover.jpg"))
        assertNull(x.image("https://pbs.twimg.com/profile_images/123/avatar.jpg"))
        for (url in listOf("https://pbs.twimg.com/other/", "https://cdninstagram.com.example.org",
            "https://notfbcdn.net/p.jpg", "https://pbs.twimg.com/media/../a", "http://pbs.twimg.com/media/a",
            "https://fake@pbs.twimg.com/media/a", "https://127.0.0.1/private")) {
            assertNull(ig.image(url))
            assertNull(x.image(url))
        }
        assertNull(x.image("https://scontent.cdninstagram.com/test"))
        assertNull(ig.image("https://pbs.twimg.com/media/file"))
    }

    @Test fun authorPicturesAreScopedAndKeptSeparateFromPostImages() {
        val picture = "https://pbs.twimg.com/profile_images/123/face_normal.jpg?tag=private"
        assertNotNull(x.avatar(picture))
        assertNotNull(ig.avatar("https://scontent.cdninstagram.com/pic.webp"))
        assertNull(ig.avatar(picture))
        for (other in listOf("https://pbs.twimg.com/media/123/file", "https://pbs.twimg.com/profile_images/file",
            picture.replace("https:", "http:"), picture.replace("pbs.", "user@pbs."),
            picture.replace(".com/", ".com.example.org/"), picture.replace("/123/", "/../"))) {
            assertNull(x.avatar(other))
        }
        fun post(id: Int, avatar: String) = JSONObject().put("url", "https://x.com/reader/status/$id")
            .put("text", "hello").put("created_at", 1700000000000L)
            .put("user", JSONObject().put("username", "reader").put("avatar", avatar))
            .put("media", "https://pbs.twimg.com/media/photo.jpg")
        val media = FollowingMedia()
        val rows = media.accept(x, JSONArray().put(post(1, picture)).put(post(2, picture))
            .put(post(3, "https://example.org/pic.jpg")))
        val key = rows.getJSONObject(0).getJSONObject("user").getString("avatar")
        assertTrue(key.matches(Regex("[a-f0-9-]{36}")))
        assertEquals(key, rows.getJSONObject(1).getJSONObject("user").getString("avatar"))
        assertNotEquals(key, rows.getJSONObject(0).getString("media"))
        assertFalse(rows.getJSONObject(2).getJSONObject("user").has("avatar"))
        assertFalse(rows.toString().contains("private"))
        assertFalse(rows.toString().contains("twimg"))
        media.clear(x)
        assertNull(media.load(key))
        val reconnected = media.accept(x, JSONArray().put(post(1, picture)))
        assertNotEquals(key, reconnected.getJSONObject(0).getJSONObject("user").getString("avatar"))
    }

    @Test fun validateRedactAndDeduplicate() {
        fun post(url: String) = JSONObject().put("url", url)
            .put("text", "a".repeat(6000)).put("created_at", 1700000000000L)
            .put("user", JSONObject().put("username", "reader").put("extra", "exclude me"))
            .put("media", "https://pbs.twimg.com/media/file?private=value").put("raw", "exclude me")
        val media = FollowingMedia()
        val valid = post("https://x.com/reader/status/333")
        val wrong = post("https://www.instagram.com/p/123/")
        val results = media.accept(x, JSONArray().put(valid).put(valid).put(wrong).put(post(x.home)))
        assertEquals(1, results.length())
        val row = results.getJSONObject(0)
        assertEquals(5000, row.getString("text").length)
        assertTrue(row.getString("media").matches(Regex("[a-f0-9-]{36}")))
        assertFalse(row.toString().contains("exclude me"))
        assertFalse(row.toString().contains("private"))
        val link = row.getString("media")
        val renamed = post("https://x.com/newname/status/333")
        val next = media.accept(x, JSONArray().put(post("https://x.com/reader/status/999")))
        assertNotEquals(link, next.getJSONObject(0).getString("media"))
        val repeated = media.accept(x, JSONArray().put(renamed).put(valid))
        assertEquals(1, repeated.length())
        assertEquals(link, repeated.getJSONObject(0).getString("media"))
        assertEquals(ig.postId("https://www.instagram.com/p/Test/"), ig.postId("https://www.instagram.com/reel/Test/"))
        assertFalse(media.accept(ig, JSONArray().put(wrong)).getJSONObject(0).has("media"))
        media.clear(x)
        assertNull(media.load(row.getString("media")))
        assertThrows(FeedError::class.java) { media.accept(ig, JSONArray().put(valid)) }
        assertEquals(0, media.accept(ig, JSONArray()).length())
    }
}
