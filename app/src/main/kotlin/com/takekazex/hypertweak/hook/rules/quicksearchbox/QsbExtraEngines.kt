package com.takekazex.hypertweak.hook.rules.quicksearchbox

/**
 * Search engines added to Xiaomi Search's engine switcher.
 *
 * [name] is the host's engine key. Only Sogou uses the host's own key, because the switcher draws
 * a built-in icon for `sogou`. Every other key carries the `ht_` prefix, so it cannot collide
 * with a server engine or with the keys the host treats specially (`baidu`, `onesearch`,
 * `aisearch`). [template] is filled by the host, which replaces `{searchTerms}` with the
 * URL-encoded query.
 */
internal data class QsbExtraEngine(
    val name: String,
    val template: String,
    val icon: String?,
    val titleZhCn: String,
    val titleZhTw: String,
    val titleEn: String,
)

internal object QsbExtraEngines {
    const val TERMS = "{searchTerms}"

    val all = listOf(
        QsbExtraEngine("sogou", "https://m.sogou.com/web/searchList.jsp?keyword=$TERMS", null, "搜狗", "搜狗", "Sogou"),
        QsbExtraEngine("ht_bing", "https://cn.bing.com/search?q=$TERMS", QsbEngineIcons.BING, "必应", "必應", "Bing"),
        QsbExtraEngine("ht_google", "https://www.google.com/search?q=$TERMS", QsbEngineIcons.GOOGLE, "Google", "Google", "Google"),
        QsbExtraEngine("ht_quark", "https://quark.sm.cn/s?q=$TERMS", QsbEngineIcons.QUARK, "夸克", "夸克", "Quark"),
        QsbExtraEngine("ht_metaso", "https://metaso.cn/?q=$TERMS", QsbEngineIcons.METASO, "秘塔AI搜索", "秘塔AI搜尋", "Metaso AI"),
        QsbExtraEngine("ht_duckduckgo", "https://duckduckgo.com/?q=$TERMS", QsbEngineIcons.DUCKDUCKGO, "DuckDuckGo", "DuckDuckGo", "DuckDuckGo"),
        QsbExtraEngine("ht_bilibili", "https://m.bilibili.com/search?keyword=$TERMS", QsbEngineIcons.BILIBILI, "哔哩哔哩", "嗶哩嗶哩", "bilibili"),
    )

    /**
     * The engines one scene shows after injection: the first [count] host engines (the host
     * truncates its list to that count), then every added engine the host does not already list,
     * then the host's hidden remainder. Returns the new order and the new visible count.
     */
    fun <T> merge(host: List<T>, count: Int, name: (T) -> String?, create: (QsbExtraEngine) -> T): Pair<List<T>, Int> {
        val present = host.mapNotNullTo(HashSet(), name)
        val added = all.filter { it.name !in present }.map(create)
        val visible = count.coerceIn(0, host.size)
        return (host.take(visible) + added + host.drop(visible)) to visible + added.size
    }
}
