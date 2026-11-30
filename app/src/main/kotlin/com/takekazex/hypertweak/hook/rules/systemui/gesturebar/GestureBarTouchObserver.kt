package com.takekazex.hypertweak.hook.rules.systemui.gesturebar

import android.content.Context
import android.hardware.input.InputManager
import android.os.Looper
import android.view.InputChannel
import android.view.InputEvent
import android.view.InputEventReceiver
import android.view.InputMonitor
import android.view.MotionEvent
import com.takekazex.hypertweak.util.logging.DebugLog

/**
 * Passive observer of touches that start at the bottom edge of one display.
 *
 * It is a platform gesture monitor that only watches: every event is finished unhandled and the
 * stream is never pilfered, so applications, the launcher's swipe-up and the back gesture keep
 * receiving exactly what they did before. Per-event work is one action check and, for a finger
 * going down, one comparison.
 */
internal class GestureBarTouchObserver private constructor(
    private val monitor: InputMonitor,
    channel: InputChannel,
    private val zoneTop: () -> Float,
    private val onBottomTouch: () -> Unit,
) : InputEventReceiver(channel, Looper.getMainLooper()) {

    override fun onInputEvent(event: InputEvent) {
        try {
            if (event is MotionEvent && event.actionMasked == MotionEvent.ACTION_DOWN &&
                GestureBarIdlePolicy.inBottomZone(event.rawY, zoneTop())
            ) onBottomTouch()
        } catch (t: Throwable) {
            DebugLog.w(TAG, "bottom-edge touch observer failed", t)
        } finally {
            finishInputEvent(event, false)
        }
    }

    fun close() {
        runCatching { dispose() }.onFailure { DebugLog.w(TAG, "failed to dispose touch receiver", it) }
        runCatching { monitor.dispose() }.onFailure { DebugLog.w(TAG, "failed to dispose touch monitor", it) }
    }

    companion object {
        private const val TAG = "HideBottomBar"

        /** Attaches on the main looper; null when the platform refuses, which disables auto-hide. */
        fun attach(
            context: Context,
            displayId: Int,
            zoneTop: () -> Float,
            onBottomTouch: () -> Unit,
        ): GestureBarTouchObserver? = runCatching {
            val inputManager = context.getSystemService(InputManager::class.java)
                ?: error("InputManager unavailable")
            val monitor = InputManager::class.java
                .getMethod("monitorGestureInput", String::class.java, Int::class.javaPrimitiveType)
                .invoke(inputManager, "hypertweak-gesture-bar-idle", displayId) as? InputMonitor
                ?: error("monitorGestureInput returned no monitor")
            try {
                GestureBarTouchObserver(monitor, monitor.inputChannel, zoneTop, onBottomTouch)
            } catch (t: Throwable) {
                runCatching { monitor.dispose() }
                    .onFailure { DebugLog.w(TAG, "failed to dispose an unused touch monitor", it) }
                throw t
            }
        }.onFailure { DebugLog.w(TAG, "failed to attach the bottom-edge touch observer", it) }.getOrNull()
    }
}
