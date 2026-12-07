package com.takekazex.hypertweak.hook.nativebridge

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.PrivilegedRunningTasks
import com.takekazex.hypertweak.util.logging.DebugLog

/** Own only DISABLE_CLOCK. A separate token preserves every other status bar client. */
internal class WidgetClockVisibility(private val handler: Handler) {
    companion object {
        const val ACTION = "com.takekazex.hypertweak.action.WIDGET_CLOCK"
        private const val CLOCK = 0x00800000
    }

    private val token = Binder()
    private var hidden = false
    private var manager: ActivityManager? = null
    private var lastEvent = 0L
    private val disable by lazy {
        val services = Class.forName("android.os.ServiceManager")
        val binder = requireNotNull(HostAccess.method(services, "getService", String::class.java))
            .invoke(null, "statusbar")
        val api = Class.forName("com.android.internal.statusbar.IStatusBarService")
        val stub = Class.forName(api.name + "\$Stub")
        val service = requireNotNull(HostAccess.method(stub, "asInterface", IBinder::class.java))
            .invoke(null, binder)
        val method = requireNotNull(HostAccess.method(api, "disable", Int::class.javaPrimitiveType!!,
            IBinder::class.java, String::class.java))
        val request: (Int) -> Unit = { flags -> method.invoke(service, flags, token, "com.android.systemui") }
        request
    }

    // MAML normally pauses on exit. Recover if Home dies before it can publish a pause.
    private val checkHome = object : Runnable {
        override fun run() {
            val home = runCatching {
                manager?.let { PrivilegedRunningTasks.query(it, 1) }?.firstOrNull()
                    ?.topActivity?.packageName == "com.miui.home"
            }.getOrDefault(false)
            if (home && hidden) handler.postDelayed(this, 2500L) else clear()
        }
    }

    fun receive(context: Context, intent: Intent) {
        val event = intent.getLongExtra("event", 0L)
        if (event <= lastEvent) return
        lastEvent = event
        handler.removeCallbacks(checkHome)
        manager = context.getSystemService(ActivityManager::class.java)
        applyVisibility(intent.getBooleanExtra("visible", false))
        if (hidden) handler.postDelayed(checkHome, 1000L)
    }

    fun clear() {
        handler.removeCallbacks(checkHome)
        applyVisibility(false)
        manager = null
    }

    private fun applyVisibility(next: Boolean) {
        if (hidden == next) return
        runCatching {
            disable(if (next) CLOCK else 0)
            hidden = next
            DebugLog.i("WidgetClock", "status bar clock hidden=$next")
        }.onFailure { DebugLog.w("WidgetClock", "status bar request failed", it) }
    }
}
