package com.takekazex.hypertweak.hook.rules.systemui.notification

import android.content.Context
import com.takekazex.hypertweak.hook.base.HostAccess

/** The living SystemUI component, reached through the application object. */
internal object NotificationShadePipeline {
    fun component(app: Context): Any? = HostAccess.read(app, "mSysUIComponent")
        ?: HostAccess.read(app, "mInitializer")?.let { HostAccess.invoke(it, "getSysUIComponent") }

    /** Main thread only. False while SystemUI has not built its component yet. */
    fun rebuild(app: Context): Boolean {
        val builder = component(app)?.let { HostAccess.provider(it, "shadeListBuilderProvider") } ?: return false
        val choreographer = HostAccess.read(builder, "mChoreographer") ?: return false
        HostAccess.invoke(choreographer, "schedule")
        return true
    }
}
