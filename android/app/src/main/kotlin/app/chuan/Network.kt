package app.chuan

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal enum class Network(val id: String, val domain: String) {
    INSTAGRAM("ig", "instagram.com"),
    X("x", "x.com");

    internal fun secure(raw: String): HttpUrl? {
        if (raw.length > 4096 || raw.any { it <= ' ' || it == '\\' } ||
            raw.substringAfter("://").substringBefore('/').contains('@')) return null
        return raw.toHttpUrlOrNull()?.takeIf {
            it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty()
        }
    }

    fun site(raw: String) = secure(raw)?.takeIf { it.host == domain || it.host == "www.$domain" }
}
