package com.takekazex.hypertweak.hook.rules.system

import android.app.Notification
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Method

internal object ForceGroupRecovery {
    private const val STUB = "com.android.server.notification.NotificationManagerServiceStub"

    fun restore(detach: Method, publishers: Set<String>) {
        val stub = Class.forName(STUB, false, detach.declaringClass.classLoader)
        val impl = HostAccess.requirePublicMethod(stub, "getInstance", accessible = true).invoke(null)
            ?: return
        // At cold boot init(Context, NotificationManagerService) may not have run yet.
        val service = HostAccess.requireDeclaredField(impl.javaClass, "mNMS", accessible = true).get(impl) ?: return
        val handler = HostAccess.readDeclared(service, "mHandler") as? Handler ?: return
        check(handler.looper == Looper.myLooper())
        val notifyRanking = HostAccess.requireDeclaredMethod(handler.javaClass, "scheduleSendRankingUpdate", accessible = true)
        val getSbn = HostAccess.requireDeclaredMethod(detach.parameterTypes[0], "getSbn", accessible = true)
        fun notification(record: Any?) = getSbn.invoke(record) as? StatusBarNotification

        // Match PostNotificationRunnable's lock order. The last detach schedules cancellation of
        // the empty system summary. Its children must have left the group before that runnable runs.
        val restored = synchronized(requireNotNull(HostAccess.readDeclared(service, "mNotificationLock"))) {
            val helper = requireNotNull(HostAccess.readDeclared(service, "mGroupHelper"))
            val active = HostAccess.readDeclared(service, "mNotificationList") as? List<*> ?: error("Missing posted records")
            val pending = HostAccess.readDeclared(service, "mEnqueuedNotifications") as? List<*> ?: error("Missing pending records")
            val groups = HostAccess.readDeclared(helper, "mAggregatedNotifications") as? Map<*, *> ?: error("Missing aggregate groups")
            val canceled = HostAccess.readDeclared(helper, "mCanceledSummaries") as? MutableMap<*, *> ?: error("Missing summary cache")
            synchronized(groups) {
                val children = active.mapNotNull { record ->
                    val sbn = notification(record) ?: return@mapNotNull null
                    if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return@mapNotNull null
                    record to sbn
                }.groupBy { it.second.groupKey }
                val queued = pending.mapNotNull(::notification)
                val restoredGroups = mutableSetOf<String>()
                var count = 0
                for ((group, members) in groups.entries.map { it.key to it.value }) {
                    val key = group.toString()
                    val records = children[key] ?: continue
                    val tracked = members as? Map<*, *> ?: error("Missing group members")
                    val selected = records.filter { (_, sbn) ->
                        sbn.overrideGroupKey != null && sbn.opPkg in publishers && sbn.key in tracked
                    }
                    if (selected.isEmpty()) continue
                    val updates = queued.filter { it.groupKey == key && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
                    if (!canDetach(tracked.size, records.size, selected.size, updates.all {
                            it.overrideGroupKey != null && it.opPkg in publishers
                        })) {
                        DebugLog.w("ForceGroupExemption", "Keeping aggregate with unmatched children")
                        continue
                    }
                    for ((record, sbn) in selected) {
                        detach.invoke(helper, record, group)
                        if (sbn.overrideGroupKey == null) {
                            if (sbn.notification.group != null) restoredGroups.add(sbn.groupKey)
                            count++
                        }
                    }
                    updates.filter { it.opPkg in publishers }.forEach { it.overrideGroupKey = null }
                }
                // Allow a fresh app summary for the restored group. No delete intent is sent.
                canceled.keys.removeAll { it.toString() in restoredGroups }
                count
            }
        }
        if (restored > 0) notifyRanking.invoke(handler)
        DebugLog.i("ForceGroupExemption", "restored active children=$restored")
    }

    // Only the last tracked child triggers summary cancellation, which also visits queued records.
    fun canDetach(tracked: Int, active: Int, selected: Int, allUpdatesSelected: Boolean): Boolean =
        selected < tracked || (active == selected && allUpdatesSelected)
}
