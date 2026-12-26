package app.chuan

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ContractTest {
    @Test fun acceptOnlyPostUrls() {
        assertTrue(isPostUrl("https://www.instagram.com/reel/Ab-c_1/"))
        assertTrue(isPostUrl("https://x.com/noname/status/99887766"))
        assertTrue(isPostUrl("https://x.com/i/web/status/99887766"))
        listOf("https://x.com.evil.com/user/status/1", "https://x.com/home",
            "https://x.com/user/status/1?key=1", "http://www.instagram.com/p/X/",
            "javascript:alert(1)", "demo:x:1").forEach { assertFalse(isPostUrl(it)) }
    }

    @Test fun bookmarkSchema() {
        val input = Bookmark("demo:ig:101", "旅行", "很安静", "山", 0).json()
        assertEquals("旅行", Bookmark.from(input, true).title)
        assertThrows(IllegalArgumentException::class.java) { Bookmark.from(input, false) }
        input.put("key", "https://x.com/person/status/1")
        assertEquals("很安静", Bookmark.from(input, false).json().getString("note"))
        input.put("note", "x".repeat(1001))
        assertThrows(IllegalArgumentException::class.java) { Bookmark.from(input, false) }
    }

    @Test fun validateSource() {
        val source = Source("https://example.org/feed", "result.0.feed")
        assertEquals(source, Source.from(source.json()))
        listOf("http://example.org/feed", "https://user:secret@example.org/", "https://example.org/?id=5",
            "https://example.org/#x", "https://@example.org/", "file:///test", "https://").forEach {
            assertThrows(IllegalArgumentException::class.java) { Source(it, "") }
        }
        assertThrows(IllegalArgumentException::class.java) { Source(source.url, "result..posts") }
    }

    @Test fun readTwoLocalTlsFeedsAndRejectInvalidResponses() {
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val client = Sources.http.newBuilder().sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager).build()
        MockWebServer().use { server ->
            server.useHttps(serverTls.sslSocketFactory(), false)
            server.start()
            val source = Source(server.url("/feed").toString(), "")
            for ((name, key) in listOf("instagram" to "items", "x" to "data")) {
                val raw = javaClass.getResourceAsStream("/$name.json")!!.bufferedReader().use { it.readText() }
                server.enqueue(MockResponse().setHeader("Content-Type", "application/json; charset=UTF-8")
                    .setHeader("Set-Cookie", "example=ignored").setBody(raw))
                val response = JSONObject(Sources.read(source, client))
                assertEquals(2, response.getJSONArray(key).length())
                val request = server.takeRequest()
                assertEquals("GET", request.method)
                assertEquals("/feed", request.path)
                assertNull(request.getHeader("Authorization"))
                assertNull(request.getHeader("Cookie"))
            }
            listOf(
                MockResponse().setResponseCode(302).setHeader("Location", "/other"),
                MockResponse().setResponseCode(429),
                MockResponse().setHeader("Content-Type", "text/html").setBody("<html>"),
                MockResponse().setHeader("Content-Type", "application/json").setChunkedBody("a".repeat(1048577), 16384)
            ).forEach {
                server.enqueue(it)
                assertThrows(FeedError::class.java) { Sources.read(source, client) }
            }
            assertEquals(6, server.requestCount)
        }
    }
}
