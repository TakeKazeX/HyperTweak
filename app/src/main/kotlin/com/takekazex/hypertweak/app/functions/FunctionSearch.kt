package com.takekazex.hypertweak.app.functions

import java.util.Locale
import kotlin.math.ln

/**
 * Ranked search for assistants, whose queries are phrases rather than the exact words on a row.
 * The in-app search requires every word to appear; this one scores partial matches by how rare the
 * matched words are, so "hide status bar icons" finds rows that never contain the whole phrase.
 */
internal class FunctionSearch(documents: List<Document>) {
    /** [title], [path] and [detail] may hold the text of several languages. */
    class Document(title: String, path: String, detail: String) {
        val titleText = normalize(title)
        val title = tokens(titleText)
        val path = tokens(normalize(path))
        val detail = tokens(normalize(detail))
        fun weight(term: Set<String>) = when {
            term.any(title::contains) -> 1.0
            term.any(path::contains) -> 0.6
            term.any(detail::contains) -> 0.35
            else -> 0.0
        }
    }

    private val documents = documents.toList()
    private val frequency = HashMap<String, Int>().also { counts ->
        documents.forEach { doc -> (doc.title + doc.path + doc.detail).forEach { counts.merge(it, 1, Int::plus) } }
    }

    /** Document positions, best first. */
    fun search(query: String, limit: Int): List<Int> {
        val text = normalize(query)
        val rarest = ln(documents.size + 1.0)
        // Each query word with the indexed words it stands for and its importance.
        val terms = tokens(text).map { word ->
            val matches = if (word[0].isCjk()) setOf(word).filterTo(HashSet(), frequency::containsKey)
                else frequency.keys.filterTo(HashSet()) { it == word || word.length >= 3 && it.startsWith(word) }
            val importance = when {
                // Two characters straddling a word boundary are usually in no row at all.
                matches.isEmpty() -> if (word[0].isCjk()) rarest * 0.1 else rarest
                else -> ln((documents.size + 1.0) / matches.maxOf(frequency::getValue))
            }
            matches to if (word in FILLER) importance * 0.2 else importance
        }
        val total = terms.sumOf { it.second }
        if (total == 0.0) return emptyList()
        return documents.withIndex().mapNotNull { (index, doc) ->
            val weights = terms.map { (term, importance) -> doc.weight(term) to importance }
            val covered = weights.sumOf { (weight, importance) -> if (weight > 0) importance else 0.0 } / total
            if (covered < MIN_COVERAGE) return@mapNotNull null
            val phrase = if (text in doc.titleText) 0.5 else 0.0
            index to weights.sumOf { (weight, importance) -> weight * importance } / total + phrase
        }.sortedWith(compareByDescending<Pair<Int, Double>> { it.second }.thenBy { documents[it.first].titleText.length })
            .take(limit).map { it.first }
    }

    private companion object {
        const val MIN_COVERAGE = 0.5

        /** Different words for one thing, applied to rows and queries alike. */
        val SYNONYMS = listOf(
            "wi-fi|wlan|无线网络" to "wifi",
            "尺寸" to "大小",
            "振动" to "震动",
            "暗色|暗黑|黑暗|夜间" to "深色",
            "灵动岛|动态岛|dynamic island|super island" to "超级岛",
            "导航条|手势条|手势提示线|gesture bar|navigation pill" to "小白条",
            "电池百分比|电池电量" to "电量百分比",
            "不显示|去掉|去除|移除" to "隐藏",
            "多任务|后台任务|recent tasks" to "最近任务",
            "谷歌" to "google",
            "aod" to "息屏",
        ).map { (words, canonical) -> Regex(words) to canonical }

        val FILLER = setOf("打开", "开启", "关闭", "启用", "禁用", "设置", "调整", "修改", "更改", "怎么", "如何",
            "帮我", "一下", "功能", "turn", "on", "off", "enable", "disable", "set", "change", "the", "to", "of",
            "in", "my", "a", "setting", "settings")

        val WORD = Regex("[a-z0-9]+|[\\u3400-\\u9fff]+")

        fun Char.isCjk() = this in '\u3400'..'\u9fff'

        /** Particles that glue a spoken request together; pairs across them mean nothing. */
        val PARTICLES = Regex("不要|不让|一点|一些|[把的让请将给在了吗呢吧和与]")

        fun normalize(text: String) = SYNONYMS.fold(text.trim().lowercase(Locale.ROOT)) { current, (words, canonical) ->
            words.replace(current, canonical)
        }

        /** Latin words, and overlapping character pairs of Chinese runs. */
        fun tokens(text: String): Set<String> = WORD.findAll(PARTICLES.replace(text, " ")).flatMapTo(LinkedHashSet()) { match ->
            val run = match.value
            if (run[0].isCjk() && run.length > 2) run.windowed(2) else listOf(run)
        }
    }
}
