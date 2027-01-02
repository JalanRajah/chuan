package app.chuan

internal enum class PlatformScope(val label: String) {
    PINNED("已添加"), AVAILABLE("可添加"), SAMPLES("示例")
}

internal data class PlatformEntry(val icon: DockIcon, val scope: PlatformScope) {
    val label = icon.sample?.label ?: icon.title

    fun score(query: String): Int = when {
        query.isEmpty() -> 1
        label.startsWith(query, ignoreCase = true) -> 5
        label.contains(query, ignoreCase = true) -> 3
        aliases[icon.id]?.any { it.contains(query, ignoreCase = true) } == true -> 2
        else -> 0
    }
}

// Match only icons already present in the local catalogue. Aliases never become URLs.
private val aliases = mapOf(
    "ig" to listOf("ig", "ins", "照片墙"),
    "x" to listOf("twitter", "推特", "推文"),
    "xhs" to listOf("xhs", "xiaohongshu", "rednote", "小紅書"),
    "dy" to listOf("dy", "douyin"),
    "sample-Threads" to listOf("串串", "脆"),
    "sample-Mastodon" to listOf("长毛象", "長毛象"),
    "sample-微博" to listOf("weibo", "新浪微博"),
    "sample-Reddit" to listOf("红迪"),
    "sample-Telegram" to listOf("tg", "电报", "電報"),
    "sample-Bilibili" to listOf("b站", "哔哩哔哩", "嗶哩嗶哩"),
    "sample-YouTube" to listOf("yt", "油管"),
    "sample-Bluesky" to listOf("bsky", "蓝天", "藍天")
)

internal fun DockEditor.platformEntries(): List<PlatformEntry> {
    val pinned = order.toSet()
    return items.map { item ->
        PlatformEntry(item, when {
            item.sample != null -> PlatformScope.SAMPLES
            item.id in pinned -> PlatformScope.PINNED
            else -> PlatformScope.AVAILABLE
        })
    }.sortedBy { it.scope }
}

internal fun List<PlatformEntry>.matches(query: String, scope: PlatformScope?): List<PlatformEntry> {
    val typed = query.trim()
    if (typed.isEmpty() && scope == null) return emptyList()
    return filter { scope == null || scope == it.scope }
        .map { it to it.score(typed) }.filter { it.second > 0 }
        .sortedByDescending { it.second }.map { it.first }
}
