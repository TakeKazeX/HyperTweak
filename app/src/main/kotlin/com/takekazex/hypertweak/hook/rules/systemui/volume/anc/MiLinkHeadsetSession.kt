package com.takekazex.hypertweak.hook.rules.systemui.volume.anc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import com.takekazex.hypertweak.hook.base.GenerationWorker
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.util.logging.DebugLog
import java.util.concurrent.atomic.AtomicLong

/**
 * Client of MiLink's local headset runtime (`com.miui.headset.runtime.HeadsetLocalService` in
 * `com.milink.service:core`), the source MiLink's own control-center headset card uses. It reports
 * the active headset of this phone for Xiaomi TWS and for any headset another module presents
 * there (OppoPods hooks `AncBatteryController` inside that process).
 *
 * MiLink's AIDL classes are not on SystemUI's class path, so the wire contract of
 * `IHeadsetLocalService` / `IProfile` / `IHeadsetHostListener` / `IHeadsetClientController` is
 * spoken directly; each remote binder's interface descriptor is verified before use. SystemUI may
 * bind because `HeadsetLocalServiceAccessHooker` grants the service permission in system_server.
 *
 * A session is a registered caller with discovery on. MiLink stops its shared discovery only when
 * a single caller remains, so a session lives only while the volume dialog is visible.
 */
internal class MiLinkHeadsetSession(
    context: Context,
    private val worker: GenerationWorker,
    private val onHeadsetChanged: () -> Unit,
) {
    data class Headset(val address: String, val deviceId: String, val mode: Int)

    private val appContext = context.applicationContext ?: context
    private val requestIds = AtomicLong()

    /** Last local headset reported by MiLink; kept across sessions and matched by address. */
    @Volatile var headset: Headset? = null
        private set

    // Guarded by this.
    private var connection: ServiceConnection? = null
    private var service: IBinder? = null
    private var profile: IBinder? = null
    private var refreshedAddress: String? = null
    private val pendingReplies = HashMap<Long, PendingReply>()

    private sealed interface PendingReply {
        data class PropertyRefresh(val address: String) : PendingReply
        data class Mode(val previous: Headset?, val optimistic: Headset) : PendingReply
    }

    private val listener = object : Binder() {
        init { attachInterface(null, HOST_LISTENER) }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != TX_HOST_UPDATE && code != TX_HOST_LOST) return super.onTransact(code, data, reply, flags)
            data.enforceInterface(HOST_LISTENER)
            HookFailurePolicy.open(TAG, "IHeadsetHostListener($code)", Unit) {
                if (code == TX_HOST_LOST) {
                    if (data.readString() == LOCAL_HOST) update(null)
                } else {
                    onHostUpdate(data)
                }
            }
            return true
        }
    }

    private val controller = object : Binder() {
        init { attachInterface(null, CLIENT_CONTROLLER) }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code !in TX_REPLY..TX_REPLY_SUPPORT_ANC) return super.onTransact(code, data, reply, flags)
            data.enforceInterface(CLIENT_CONTROLLER)
            if (code == TX_REPLY) {
                HookFailurePolicy.open(TAG, "IHeadsetClientController.onReply", Unit) {
                    onReply(data.readLong(), data.readString(), data.readInt())
                }
            }
            return true
        }
    }

    @Synchronized
    fun open() {
        if (connection != null) return
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder != null) worker.execute { register(this, binder) }
            }

            override fun onServiceDisconnected(name: ComponentName?) = lost(this)

            override fun onBindingDied(name: ComponentName?) = lost(this)

            override fun onNullBinding(name: ComponentName?) {
                DebugLog.w(TAG, "$SERVICE returned a null binding")
            }
        }
        val intent = Intent().setComponent(ComponentName(PACKAGE, SERVICE)).putExtra("caller", CALLER)
        val bound = runCatching { appContext.bindService(intent, conn, Context.BIND_AUTO_CREATE) }
            .onFailure { DebugLog.w(TAG, "Cannot bind $SERVICE", it) }
            .getOrDefault(false)
        if (bound) {
            connection = conn
            DebugLog.d(TAG, "MiLink session opening")
        } else {
            DebugLog.w(TAG, "bindService($SERVICE) refused")
            runCatching { appContext.unbindService(conn) }
                .onFailure { DebugLog.d(TAG, "unbind after refused bind: $it") }
        }
    }

    @Synchronized
    fun close() {
        val conn = connection ?: return
        connection = null
        service?.let { binder ->
            // One-way so teardown never waits on MiLink; the worker may already be retired.
            HookFailurePolicy.open(TAG, "MiLink session close", Unit) {
                send(binder, LOCAL_SERVICE, TX_STOP_DISCOVERY) { writeString(CALLER) }
                send(binder, LOCAL_SERVICE, TX_REMOVE_CALLER) { writeString(CALLER) }
            }
        }
        service = null
        profile = null
        refreshedAddress = null
        pendingReplies.clear()
        runCatching { appContext.unbindService(conn) }.onFailure { DebugLog.w(TAG, "Cannot unbind $SERVICE", it) }
        DebugLog.d(TAG, "MiLink session closed")
    }

    /** Sends [mode] for [target]; the authoritative state returns through the host listener. */
    fun setMode(target: Headset, mode: Int) {
        val previous = headset
        val optimistic = target.copy(mode = mode)
        val requestId = requestIds.incrementAndGet()
        synchronized(this) { pendingReplies[requestId] = PendingReply.Mode(previous, optimistic) }
        update(optimistic)
        worker.execute {
            val activeProfile = synchronized(this) { profile }
            val result = if (activeProfile == null) null else runCatching {
                call(activeProfile, PROFILE, TX_UPDATE_MODE, write = {
                    writeLong(requestId)
                    writeString(CALLER)
                    writeString(LOCAL_HOST)
                    writeString(target.address)
                    writeString(target.deviceId)
                    writeInt(mode)
                }, read = Parcel::readInt)
            }.onFailure { DebugLog.w(TAG, "IProfile.updateHeadsetMode failed", it) }.getOrNull()
            DebugLog.i(TAG, "MiLink updateHeadsetMode id=$requestId mode=$mode accepted=$result")
            if (result != 0) {
                synchronized(this) { pendingReplies.remove(requestId) }
                if (headset == optimistic) update(previous)
            }
        }
    }

    private fun requestPropertyRefresh(target: Headset) {
        val requestId = synchronized(this) {
            if (profile == null || refreshedAddress.equals(target.address, ignoreCase = true)) return
            refreshedAddress = target.address
            requestIds.incrementAndGet().also { id ->
                pendingReplies[id] = PendingReply.PropertyRefresh(target.address)
            }
        }
        worker.execute {
            val activeProfile = synchronized(this) { profile }
            val result = if (activeProfile == null) null else runCatching {
                call(activeProfile, PROFILE, TX_GET_PROPERTY, write = {
                    writeLong(requestId)
                    writeString(CALLER)
                    writeString(LOCAL_HOST)
                    writeString(target.address)
                    writeString(target.deviceId)
                }, read = Parcel::readInt)
            }.onFailure { DebugLog.w(TAG, "IProfile.getHeadsetProperty failed", it) }.getOrNull()
            DebugLog.i(TAG, "MiLink getHeadsetProperty id=$requestId accepted=$result")
            if (result != 0) {
                synchronized(this) {
                    pendingReplies.remove(requestId)
                    if (profile === activeProfile && refreshedAddress.equals(target.address, ignoreCase = true)) {
                        refreshedAddress = null
                    }
                }
            }
        }
    }

    private fun onReply(requestId: Long, caller: String?, code: Int) {
        if (caller != CALLER) return
        val pending = synchronized(this) { pendingReplies.remove(requestId) } ?: return
        when (pending) {
            is PendingReply.PropertyRefresh ->
                DebugLog.i(TAG, "MiLink getHeadsetProperty reply id=$requestId code=$code")
            is PendingReply.Mode -> {
                DebugLog.i(TAG, "MiLink updateHeadsetMode reply id=$requestId mode=${pending.optimistic.mode} code=$code")
                if (isMiLinkReplyFailure(code) && headset == pending.optimistic) {
                    update(pending.previous)
                }
            }
        }
    }

    private fun register(conn: ServiceConnection, binder: IBinder) {
        synchronized(this) { if (connection !== conn) return }
        val registered = runCatching {
            check(binder.interfaceDescriptor == LOCAL_SERVICE) { "descriptor ${binder.interfaceDescriptor}" }
            val profile = call(binder, LOCAL_SERVICE, TX_GET_PROFILE, write = {}, read = Parcel::readStrongBinder)
            checkNotNull(profile) { "null IProfile" }
            check(profile.interfaceDescriptor == PROFILE) { "IProfile descriptor ${profile.interfaceDescriptor}" }
            val version = call(binder, LOCAL_SERVICE, TX_NEW_CALLER, write = {
                writeString(CALLER)
                writeStrongBinder(controller)
                writeStrongBinder(listener)
            }, read = Parcel::readInt)
            version to profile
        }.onFailure { DebugLog.w(TAG, "MiLink HeadsetLocalService contract rejected", it) }.getOrNull() ?: return
        synchronized(this) {
            if (connection !== conn) {
                runCatching { send(binder, LOCAL_SERVICE, TX_REMOVE_CALLER) { writeString(CALLER) } }
                    .onFailure { DebugLog.d(TAG, "removeCaller after close: $it") }
                return
            }
            service = binder
            profile = registered.second
            refreshedAddress = null
            pendingReplies.clear()
            runCatching { send(binder, LOCAL_SERVICE, TX_START_DISCOVERY) { writeString(CALLER) } }
                .onFailure { DebugLog.w(TAG, "MiLink startDiscovery failed", it) }
        }
        DebugLog.d(TAG, "MiLink session registered runtime=${registered.first}")
    }

    private fun lost(conn: ServiceConnection) {
        synchronized(this) {
            if (connection !== conn) return
            service = null
            profile = null
            refreshedAddress = null
            pendingReplies.clear()
        }
        DebugLog.d(TAG, "MiLink HeadsetLocalService disconnected")
        update(null)
    }

    /** `IHeadsetHostListener.onHeadsetHostUpdate(int, HeadsetHost)`; reads up to `HeadsetInfo.mode`. */
    private fun onHostUpdate(data: Parcel) {
        val type = data.readInt()
        if (data.readInt() == 0) return
        if (data.readString() != LOCAL_HOST) return
        if (type == ACTIVE_HEADSET_LOST || data.readInt() == 0) {
            synchronized(this) { refreshedAddress = null }
            update(null)
            return
        }
        val address = data.readString() ?: return
        data.readString() // name
        val deviceId = data.readString() ?: return
        repeat(data.readInt()) { data.readInt() } // powers
        val next = Headset(address, deviceId, data.readInt())
        update(next)
        if (type == ACTIVE_HEADSET_CHANGE) requestPropertyRefresh(next)
    }

    private fun update(next: Headset?) {
        if (headset == next) return
        headset = next
        DebugLog.d(TAG, "MiLink local headset mode=${next?.mode} hasDevice=${next != null}")
        onHeadsetChanged()
    }

    /** Two-way call; [read] runs on the reply after its exception header. */
    private fun <T> call(binder: IBinder, descriptor: String, code: Int, write: Parcel.() -> Unit, read: Parcel.() -> T): T {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(descriptor)
            data.write()
            binder.transact(code, data, reply, 0)
            reply.readException()
            return reply.read()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /** One-way send; MiLink's stubs ignore the missing reply. */
    private fun send(binder: IBinder, descriptor: String, code: Int, write: Parcel.() -> Unit) {
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(descriptor)
            data.write()
            binder.transact(code, data, null, IBinder.FLAG_ONEWAY)
        } finally {
            data.recycle()
        }
    }

    internal companion object {
        const val TAG = "HeadsetAnc"
        const val PACKAGE = "com.milink.service"
        const val SERVICE = "com.miui.headset.runtime.HeadsetLocalService"
        const val CALLER = "hypertweak.volumeAnc"
        /** `RemoteHostDeviceDiscoveryKt.getLocalHostDevice` host id. */
        const val LOCAL_HOST = "local_device_id"
        /** `HeadsetUpdateType.ActiveHeadsetChange`. */
        const val ACTIVE_HEADSET_CHANGE = 2
        /** `HeadsetUpdateType.ActiveHeadsetLost`. */
        const val ACTIVE_HEADSET_LOST = 3
        /** First MiLink error code (`Failed`); 0/1/2 are left unrolled for OppoPods' mode return values. */
        const val MILINK_ERROR_CODE_MIN = 201

        /** True only for MiLink failure codes (negative or >= 201); 100 is success. */
        internal fun isMiLinkReplyFailure(code: Int): Boolean = code < 0 || code >= MILINK_ERROR_CODE_MIN

        const val LOCAL_SERVICE = "com.miui.headset.api.IHeadsetLocalService"
        const val TX_GET_PROFILE = 2
        const val TX_NEW_CALLER = 102
        const val TX_REMOVE_CALLER = 103
        const val TX_START_DISCOVERY = 104
        const val TX_STOP_DISCOVERY = 105

        const val PROFILE = "com.miui.headset.api.IProfile"
        const val TX_GET_PROPERTY = 104
        const val TX_UPDATE_MODE = 105

        const val HOST_LISTENER = "com.miui.headset.api.IHeadsetHostListener"
        const val TX_HOST_UPDATE = 102
        const val TX_HOST_LOST = 103

        const val CLIENT_CONTROLLER = "com.miui.headset.api.IHeadsetClientController"
        const val TX_REPLY = 2
        const val TX_REPLY_SUPPORT_ANC = 5
    }
}
