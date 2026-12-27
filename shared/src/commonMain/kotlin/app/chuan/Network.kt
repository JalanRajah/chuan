package app.chuan

/** Declaration order is the tab order and the first entry is the cold-start destination. */
enum class Network(val id: String, val title: String, val domain: String, val home: String, vararg aliases: String) {
    INSTAGRAM("ig", "Instagram", "instagram.com", "https://www.instagram.com/reels/", "m.instagram.com"),
    X("x", "X", "x.com", "https://x.com/home", "mobile.x.com"),
    XIAOHONGSHU("xhs", "小红书", "xiaohongshu.com", "https://www.xiaohongshu.com/explore",
        "rednote.com", "www.rednote.com"),
    DOUYIN("dy", "抖音", "douyin.com", "https://www.douyin.com/?recommend=1");

    // Exact first-party hosts for one tab. The website decides which regional host to serve.
    val webHosts = setOf(domain, "www.$domain", *aliases)
}

/** Only a canonical permalink can cross the boundary between the shelf and a WebView. */
class PostLink private constructor(val network: Network, val url: String) {
    override fun equals(other: Any?) = other is PostLink && url == other.url
    override fun hashCode() = url.hashCode()

    companion object {
        private val token = Regex("""https://[^\s<>"'，。！？、）】]+""", RegexOption.IGNORE_CASE)
        private val igPath = Regex("""/(p|reel|tv)/([A-Za-z0-9_-]{1,80})/?""")
        private val xPath = Regex("""/([a-zA-Z0-9_]{1,15}|i/web)/status/([0-9]{1,24})(?:/(?:photo|video)/[0-9]+)?/?""")
        private val notePath = Regex("""/(?:explore|discovery/item|user/profile/[a-fA-F0-9]{24})/([a-fA-F0-9]{24})/?""")
        private val douyinPath = Regex("""/(video|note)/([0-9]{1,24})/?""")
        private val twitter = setOf("twitter.com", "www.twitter.com", "mobile.twitter.com")

        // Parsing shared text never initiates a network request or keeps a tracking query.
        fun fromShare(text: String): PostLink? = token.findAll(text.take(4096))
            .firstNotNullOfOrNull { parse(it.value.trimEnd('.', ',', '!', '?', ')', ']')) }

        fun parse(raw: String): PostLink? {
            if (!raw.startsWith("https://", ignoreCase = true) || raw.length > 4096 ||
                raw.any { it <= ' ' || it == '\\' }) return null
            val link = raw.substring(8).substringBefore('?').substringBefore('#')
            val authority = link.substringBefore('/')
            val host = authority.removeSuffix(":443").lowercase()
            val path = link.substring(authority.length)
            return when (host) {
                in Network.INSTAGRAM.webHosts -> {
                    val (kind, code) = igPath.matchEntire(path)?.destructured ?: return null
                    PostLink(Network.INSTAGRAM, "https://www.instagram.com/$kind/$code/")
                }
                in Network.X.webHosts, in twitter -> {
                    val (handle, id) = xPath.matchEntire(path)?.destructured ?: return null
                    PostLink(Network.X, "https://x.com/${handle.lowercase()}/status/$id")
                }
                in Network.XIAOHONGSHU.webHosts -> {
                    val id = notePath.matchEntire(path)?.groupValues?.get(1) ?: return null
                    val domain = host.removePrefix("www.")
                    PostLink(Network.XIAOHONGSHU, "https://www.$domain/explore/${id.lowercase()}")
                }
                in Network.DOUYIN.webHosts -> {
                    val (kind, id) = douyinPath.matchEntire(path)?.destructured ?: return null
                    PostLink(Network.DOUYIN, "https://www.douyin.com/$kind/$id")
                }
                else -> null
            }
        }
    }
}

data class SavedLink(
    val link: PostLink,
    val title: String = "",
    val tags: String = "",
    val note: String = ""
) {
    init {
        require(title.length <= TITLE_LIMIT && tags.length <= TAGS_LIMIT && note.length <= NOTE_LIMIT)
    }

    companion object {
        const val TITLE_LIMIT = 80
        const val TAGS_LIMIT = 100
        const val NOTE_LIMIT = 1000
    }
}

interface BookmarkStore {
    suspend fun load(): List<SavedLink>
    suspend fun put(record: SavedLink)
    suspend fun remove(link: PostLink)
}
