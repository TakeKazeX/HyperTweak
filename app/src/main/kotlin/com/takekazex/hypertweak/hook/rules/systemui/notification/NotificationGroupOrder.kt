package com.takekazex.hypertweak.hook.rules.systemui.notification

internal data class NotificationPosition(val section: Any, val user: Any, val pkg: String)

internal fun <T> orderNotifications(rows: MutableList<T>, position: (T) -> NotificationPosition?) {
    val positions = rows.map(position)
    var start = 0
    while (start < rows.size) {
        val first = positions[start]
        var end = start + 1
        if (first != null) {
            val apps = linkedMapOf<String, MutableList<T>>()
            apps[first.pkg] = mutableListOf(rows[start])
            while (end < rows.size) {
                val next = positions[end] ?: break
                if (next.section != first.section || next.user != first.user) break
                apps.getOrPut(next.pkg) { mutableListOf() }.add(rows[end++])
            }
            var i = start
            for (app in apps.values) for (row in app) rows[i++] = row
        }
        start = end
    }
}
