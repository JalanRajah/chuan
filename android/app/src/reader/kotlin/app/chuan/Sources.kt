package app.chuan

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class Source(val url: String, val path: String) {
    init {
        val uri = url.toHttpUrlOrNull()
        require(uri != null && uri.isHttps && url.startsWith("https://") && url.length <= 1024)
        require(uri.username.isEmpty() && uri.password.isEmpty() && uri.query == null && uri.fragment == null)
        require(!url.substringAfter("//").substringBefore("/").contains('@') && url.none { it <= ' ' || it == '\\' })
        require(path.length <= 120 && (path.isEmpty() || path.matches(Regex("""[\w-]+(?:\.[\w-]+)*"""))))
    }

    fun json(): JSONObject = JSONObject().put("url", url).put("path", path)
    companion object {
        fun from(json: JSONObject) = Source(json.getString("url"), json.getString("path"))
    }
}

class FeedError(message: String, val prompt: String? = null) : Exception(message)

// One manual, read-only JSON endpoint per platform. Never share WebView session data.
object Sources {
    private const val LIMIT = 1024L * 1024
    internal val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(15, TimeUnit.SECONDS).build()

    fun read(source: Source, client: OkHttpClient = http): String {
        val request = Request.Builder().url(source.url).header("Accept", "application/json").get().build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw FeedError("接口返回 HTTP ${response.code}")
                val body = response.body ?: throw FeedError("接口没有返回内容")
                val type = body.contentType()?.subtype.orEmpty()
                if (type != "json" && !type.endsWith("+json")) throw FeedError("接口需返回 JSON 格式")
                val stream = body.source()
                if (body.contentLength() > LIMIT || stream.request(LIMIT + 1)) throw FeedError("响应超过 1 MB")
                return stream.readUtf8()
            }
        } catch (e: IOException) {
            throw FeedError("请求失败，请检查网络、证书和地址")
        }
    }
}
