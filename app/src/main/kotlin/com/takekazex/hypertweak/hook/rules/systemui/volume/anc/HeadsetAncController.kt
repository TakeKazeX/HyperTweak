package com.takekazex.hypertweak.hook.rules.systemui.volume.anc

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import com.takekazex.hypertweak.hook.base.GenerationWorker
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Method

/**
 * Noise-control state of the active A2DP headset, inside SystemUI.
 *
 * - AirPods: `BluetoothExtension`'s `airpodsRepository` ContentProvider, four modes.
 * - Everything else: MiLink's local headset runtime ([MiLinkHeadsetSession]), the native source of
 *   MiLink's own headset card (Xiaomi TWS, and headsets other modules present there such as
 *   OppoPods), three modes. Its session stays open while the volume dialog is visible, plus a
 *   bounded one-shot pre-probe when an uncached A2DP headset becomes active so the button is
 *   ready before the first volume press.
 *
 * All Bluetooth/ContentProvider/Binder IPC executes on [worker]; snapshots are delivered on [main].
 */
internal class HeadsetAncController(
    context: Context,
    private val worker: GenerationWorker,
    private val main: Handler,
    private val onStateChanged: () -> Unit,
) {
    private enum class Backend { AIRPODS, MILINK }

    private val appContext = context.applicationContext ?: context
    private val miLink = MiLinkHeadsetSession(appContext, worker) { requestRefresh() }

    @Volatile var supported = false
        private set
    @Volatile var mode: HeadsetAncMode? = null
        private set
    /** Modes the active backend offers, in display order. */
    @Volatile var modes: List<HeadsetAncMode> = HeadsetAncMode.entries
        private set
    @Volatile var activeDeviceName: String? = null
        private set
    @Volatile private var activeDevice: BluetoothDevice? = null
    @Volatile private var backend: Backend? = null
    private val modeLock = Any()
    /** AirPods commands not yet sent; until the last one is, reads still report an earlier mode. */
    private var pendingCommands = 0
    // Guarded by miLink.
    private var dialogVisible = false
    private var probedAddress: String? = null
    private var probingAddress: String? = null
    private val probeTimeout = Runnable { stopProbeAndCloseIfHidden() }
    private var started = false
    private var observerRegistered = false
    private var receiverRegistered = false

    private val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            if (!started) return
            val relevant = uri == null ||
                uri.getQueryParameter("air_anc") != null ||
                uri.getQueryParameter("type") != null
            if (relevant) requestRefresh()
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (!started) return
            when (intent?.action) {
                ACTION_ACTIVE_DEVICE_CHANGED,
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothAdapter.ACTION_STATE_CHANGED -> requestRefresh()
            }
        }
    }

    fun start(): () -> Unit {
        if (started) return ::stop
        started = true
        runCatching {
            appContext.contentResolver.registerContentObserver(REPOSITORY_URI, true, observer)
            observerRegistered = true
        }.onFailure { DebugLog.w(TAG, "Cannot register airpodsRepository observer", it) }
        runCatching {
            val filter = IntentFilter().apply {
                addAction(ACTION_ACTIVE_DEVICE_CHANGED)
                addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            }
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            receiverRegistered = true
        }.onFailure { DebugLog.w(TAG, "Cannot register A2DP receiver", it) }
        requestRefresh()
        return ::stop
    }

    private fun stop() {
        started = false
        synchronized(miLink) {
            dialogVisible = false
            probedAddress = null
            cancelProbeLocked()
            miLink.close()
        }
        if (observerRegistered) {
            runCatching { appContext.contentResolver.unregisterContentObserver(observer) }
                .onFailure { DebugLog.w(TAG, "Cannot unregister airpodsRepository observer", it) }
            observerRegistered = false
        }
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(receiver) }
                .onFailure { DebugLog.w(TAG, "Cannot unregister A2DP receiver", it) }
            receiverRegistered = false
        }
        activeDevice = null
        activeDeviceName = null
        backend = null
        supported = false
        mode = null
    }

    fun requestRefresh() {
        if (!started) return
        worker.execute { refreshNow() }
    }

    /** From `VolumePanelViewController.notifyVisibleChanged`; bounds the MiLink session. */
    fun onDialogVisible(visible: Boolean) {
        if (!started || dialogVisible == visible) return
        setDialogVisible(visible)
        if (visible) requestRefresh()
    }

    // The session monitor orders dialog visibility and pre-probe state against worker refreshes.
    private fun setDialogVisible(visible: Boolean) = synchronized(miLink) {
        dialogVisible = visible
        cancelProbeLocked()
        if (!visible) miLink.close()
    }

    private fun updateMiLinkSession(address: String, hasValidMode: Boolean) = synchronized(miLink) {
        if (!started) return@synchronized
        if (probedAddress != null && !probedAddress.equals(address, ignoreCase = true)) {
            probedAddress = null
            cancelProbeLocked()
        }
        if (dialogVisible) {
            cancelProbeLocked()
            miLink.open()
            return@synchronized
        }
        if (hasValidMode) {
            if (probingAddress != null) {
                DebugLog.d(TAG, "MiLink pre-probe resolved")
                cancelProbeLocked()
                miLink.close()
            }
            return@synchronized
        }
        if (probingAddress.equals(address, ignoreCase = true) ||
            probedAddress.equals(address, ignoreCase = true)
        ) {
            return@synchronized
        }
        probingAddress = address
        probedAddress = address
        main.removeCallbacks(probeTimeout)
        main.postDelayed(probeTimeout, PROBE_TIMEOUT_MS)
        DebugLog.d(TAG, "MiLink pre-probe started")
        miLink.open()
    }

    private fun clearProbeAndClose() = synchronized(miLink) {
        probedAddress = null
        cancelProbeLocked()
        miLink.close()
    }

    private fun stopProbeAndCloseIfHidden() = synchronized(miLink) {
        if (probingAddress == null) return@synchronized
        DebugLog.d(TAG, "MiLink pre-probe timed out")
        cancelProbeLocked()
        if (!dialogVisible) miLink.close()
    }

    private fun cancelProbeLocked() {
        probingAddress = null
        main.removeCallbacks(probeTimeout)
    }

    fun setMode(next: HeadsetAncMode) {
        val device = activeDevice ?: return
        if (!supported || next !in modes) return
        if (backend == Backend.MILINK) {
            setMiLinkMode(device, next)
            return
        }
        // Optimistic update so the capsule responds immediately while IPC completes.
        val changed = synchronized(modeLock) {
            pendingCommands++
            (mode != next).also { mode = next }
        }
        if (changed) main.post { if (started) onStateChanged() }
        val queued = worker.execute {
            val bundle = Bundle().apply {
                putString(EXTRA_KEY, KEY_AIR_ANC)
                putString(EXTRA_VALUE, next.airCode)
                putParcelable(EXTRA_DEVICE, device)
            }
            val result = callRepository(METHOD_SEND_COMMAND, bundle)
            val status = result?.getInt(EXTRA_COMMAND_STATE) ?: 0
            DebugLog.i(TAG, "setMode mode=${next.name}(${next.airCode}) status=$status")
            // Re-read authoritative state (e.g. if BluetoothExtension rewrote the command).
            val actual = readAncMode(device)
            val corrected = synchronized(modeLock) {
                pendingCommands--
                (pendingCommands == 0 && actual != null && actual != mode).also { if (it) mode = actual }
            }
            if (corrected) main.post { if (started) onStateChanged() }
        }
        if (!queued) synchronized(modeLock) { pendingCommands-- }
    }

    private fun setMiLinkMode(device: BluetoothDevice, next: HeadsetAncMode) {
        val target = miLink.headset?.takeIf { it.address.equals(device.address, ignoreCase = true) } ?: return
        val code = next.miLinkMode ?: return
        if (mode != next) {
            mode = next
            main.post { if (started) onStateChanged() }
        }
        miLink.setMode(target, code)
    }

    @SuppressLint("MissingPermission")
    private fun refreshNow() {
        val device = findActiveA2dpDevice()
        if (device == null) {
            clearProbeAndClose()
            publish(null, null, null, false, null)
            return
        }
        if (isNoiseControlSupported(device)) {
            clearProbeAndClose()
            publish(device, safeDeviceName(device), Backend.AIRPODS, true, readAncMode(device))
            return
        }
        val current = miLink.headset
            ?.takeIf { it.address.equals(device.address, ignoreCase = true) }
            ?.let { HeadsetAncMode.fromMiLinkMode(it.mode) }
        updateMiLinkSession(device.address, hasValidMode = current != null)
        publish(device, safeDeviceName(device), Backend.MILINK, current != null, current)
    }

    private fun publish(
        device: BluetoothDevice?,
        name: String?,
        source: Backend?,
        isSupported: Boolean,
        current: HeadsetAncMode?,
    ) {
        val nextModes = if (source == Backend.MILINK) HeadsetAncMode.MILINK_MODES else HeadsetAncMode.entries
        val sameDevice = activeDevice?.address == device?.address && backend == source
        val changed = synchronized(modeLock) {
            val shown = if (sameDevice && pendingCommands > 0) mode else current
            (!sameDevice || supported != isSupported || mode != shown).also { mode = shown }
        }
        activeDevice = device
        activeDeviceName = name
        backend = source
        modes = nextModes
        supported = isSupported
        if (changed) {
            DebugLog.d(TAG, "state backend=$source supported=$isSupported mode=$mode hasDevice=${device != null}")
            main.post { if (started) onStateChanged() }
        }
    }

    @SuppressLint("MissingPermission")
    private fun findActiveA2dpDevice(): BluetoothDevice? {
        val adapter = runCatching {
            val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            manager?.adapter
        }.onFailure { DebugLog.w(TAG, "BluetoothAdapter lookup failed", it) }.getOrNull() ?: return null
        if (!adapter.isEnabled) return null
        return runCatching {
            val method = HostAccess.cached(adapter.javaClass, "headsetAnc.getActiveDevices", Method::class.java) {
                adapter.javaClass.getMethod("getActiveDevices", Int::class.javaPrimitiveType)
            }
            @Suppress("UNCHECKED_CAST")
            (method?.invoke(adapter, BluetoothProfile.A2DP) as? List<BluetoothDevice>)?.firstOrNull()
        }.onFailure { DebugLog.w(TAG, "getActiveDevices(A2DP) failed", it) }.getOrNull()
    }

    private fun isNoiseControlSupported(device: BluetoothDevice): Boolean {
        val bundle = Bundle().apply {
            putString(EXTRA_KEY, FEATURE_NOISE_CONTROL)
            putParcelable(EXTRA_DEVICE, device)
        }
        val result = callRepository(METHOD_CHECK_FEATURE_SUPPORT, bundle) ?: return false
        return result.getBoolean(EXTRA_FEATURE_SUPPORT, false)
    }

    private fun readAncMode(device: BluetoothDevice): HeadsetAncMode? {
        val bundle = Bundle().apply {
            putString(EXTRA_KEY, KEY_AIR_ANC)
            putParcelable(EXTRA_DEVICE, device)
        }
        val result = callRepository(METHOD_GET_STATE, bundle) ?: return null
        return HeadsetAncMode.fromAirCode(result.getString(EXTRA_VALUE))
    }

    private fun callRepository(arg: String, extras: Bundle): Bundle? = runCatching {
        appContext.contentResolver.call(REPOSITORY_URI, METHOD_REPOSITORY, arg, extras)
    }.onFailure { DebugLog.w(TAG, "airpodsRepository call($arg) failed", it) }.getOrNull()

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice): String? =
        runCatching { device.name }.onFailure { DebugLog.d(TAG, "device.name failed: $it") }.getOrNull()

    private companion object {
        const val TAG = "HeadsetAnc"
        const val ACTION_ACTIVE_DEVICE_CHANGED = "android.bluetooth.a2dp.profile.action.ACTIVE_DEVICE_CHANGED"
        val REPOSITORY_URI: Uri = Uri.parse("content://com.android.bluetooth.ble.app.headsetdata.provider/airpodsRepository")
        const val METHOD_REPOSITORY = "airpodsRepository"
        const val METHOD_CHECK_FEATURE_SUPPORT = "check_feature_support"
        const val METHOD_GET_STATE = "get_state"
        const val METHOD_SEND_COMMAND = "send_command"
        const val FEATURE_NOISE_CONTROL = "NoiseControl"
        const val KEY_AIR_ANC = "air_anc"
        const val EXTRA_KEY = "extra_key"
        const val EXTRA_VALUE = "extra_value"
        const val EXTRA_DEVICE = "android.bluetooth.device.extra.DEVICE"
        const val EXTRA_FEATURE_SUPPORT = "extra_feature_support"
        const val EXTRA_COMMAND_STATE = "extra_command_state"
        const val PROBE_TIMEOUT_MS = 5000L
    }
}
