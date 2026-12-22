package com.takekazex.hypertweak.app.functions

import com.takekazex.hypertweak.app.functions.FunctionSearch.Document
import org.junit.Assert.*
import org.junit.Test

class FunctionSearchTest {
    private val rows = listOf(
        Document("隐藏 VoWiFi\nHide VoWiFi", "图标调整 > 移动网络\nIcon tuner > Mobile", "通过 WiFi 通话时隐藏 VoWiFi 指示符"),
        Document("图标大小\nIcon size", "图标调整 > 三合一\nIcon tuner > Three in one", "调整三合一图标高度"),
        Document("隐藏底部手势条\nHide gesture bar", "导航栏\nNavigation bar", "隐藏屏幕底部的小白条"),
        Document("电量百分比 (%)\nBattery percentage (%)", "图标调整 > 三合一\nIcon tuner > Three in one", ""),
        Document("三岛调度\nThree islands", "超级岛\nSuper island", "同时显示三个超级岛"),
        Document("主题模式\nTheme mode", "外观\nAppearance", "跟随系统 浅色 深色 Dark"),
        Document("隐藏锁屏状态栏\nHide lock screen status bar", "锁屏\nLock screen", ""),
    )
    private val search = FunctionSearch(rows)
    private fun first(query: String) = search.search(query, 10).firstOrNull()

    @Test fun phrasesNeedNotAppearVerbatim() {
        assertEquals(0, first("隐藏VoWiFi图标"))
        assertEquals(6, first("把锁屏的状态栏隐藏"))
        assertEquals(1, first("把三合一的图标调大一点"))
        assertEquals(6, first("hide the status bar on lock screen"))
    }

    @Test fun everydayWordsReachTheNamesTheAppUses() {
        assertEquals(2, first("导航条"))
        assertEquals(4, first("灵动岛"))
        assertEquals(1, first("图标尺寸"))
        assertEquals(3, first("电池百分比"))
    }

    @Test fun bothLanguagesWork() {
        assertEquals(3, first("battery percent"))
        assertEquals(5, first("dark mode"))
    }

    @Test fun unrelatedQueriesReturnNothing() {
        for (query in listOf("天气预报", "闹钟铃声", "netflix", "打开", "?!")) assertEquals(query, emptyList<Int>(), search.search(query, 10))
    }
}
