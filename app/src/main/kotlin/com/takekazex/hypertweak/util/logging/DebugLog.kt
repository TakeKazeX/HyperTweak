package com.takekazex.hypertweak.util.logging

import com.takekazex.hypertweak.util.logging.SettingsDiagnostics
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.takekazex.hypertweak.BuildConfig
import com.takekazex.hypertweak.util.ignoreFailure
import io.github.libxposed.api.XposedInterface
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

object DebugLog {
    private val backend = LogBackend()
    internal fun bindStorage(level: () -> Int, sink: AppLogSink? = null) {
        backend.bind(level, sink)
        controlsChanged()
    }
    private val controlListeners = java.util.concurrent.CopyOnWriteArrayList<Runnable>()
    private var propertyRemove: java.lang.reflect.Method? = null
    private val propertyChanged = Runnable { controlsChanged() }

    /** Owners marshal onto their own Looper; callbacks never run under preference-registry locks. */
    // Used by the injected SystemUI owner. Both methods are verified before registration;
    // a restricted/missing API leaves this optional tag observer unregistered. Settings events
    // still refresh the diagnostic gate. No functional collector depends on this private API.
    @android.annotation.SuppressLint("SoonBlockedPrivateApi")
    @Synchronized fun observeControls(listener: Runnable): AutoCloseable {
        if (controlListeners.isEmpty() && propertyRemove == null) {
            runCatching {
                val properties = Class.forName("android.os.SystemProperties")
                val remove = properties.getDeclaredMethod("removeChangeCallback", Runnable::class.java)
                properties.getDeclaredMethod("addChangeCallback", Runnable::class.java).invoke(null, propertyChanged)
                propertyRemove = remove
            }.onFailure { w("DebugLog", "log-tag change observer unavailable", it) }
        }
        controlListeners.add(listener)
        val closed = java.util.concurrent.atomic.AtomicBoolean()
        return AutoCloseable {
            synchronized(this) {
                if (!closed.get()) {
                    controlListeners.remove(listener)
                    if (controlListeners.isEmpty()) removePropertyObserver()
                    closed.set(true)
                }
            }
        }
    }
    fun controlsChanged() {
        controlListeners.forEach { listener ->
            runCatching { listener.run() }.onFailure { w("DebugLog", "diagnostic control refresh failed", it) }
        }
    }
    @Synchronized private fun removePropertyObserver() {
        val remove = propertyRemove ?: return
        remove.invoke(null, propertyChanged)
        propertyRemove = null
    }

    private const val TAG = "HyperTweak"
    private const val FLUSH_DELAY_MS = 750L
    private const val FLUSH_WORKER_KEEP_ALIVE_MS = 30_000L

    /** Default threshold: drop VERBOSE/DEBUG, keep INFO and above. */
    const val DEFAULT_LEVEL = Log.INFO

    private val pidString: String by lazy { Process.myPid().toString() }

    private val formatter = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }

    @Volatile
    private var sessionHeaderEmitted = false

    @Volatile
    private var xposed: XposedInterface? = null

    @Volatile
    private var pendingFlush: ScheduledFuture<*>? = null
    private var pendingDrain: ScheduledFuture<*>? = null

    @Volatile
    private var flushExecutor: ScheduledExecutorService? = null

    @Volatile
    private var processTag: String = "app"

    fun setProcessTag(tag: String) {
        processTag = tag
        SettingsDiagnostics.bind(::write)
    }

    /**
     * Drops stale logs when the session changes (app update / reinstall / device reboot) so
     * records from separate runtimes don't pile up together. Requires the app storage capability to be bound.
     */
    fun ensureSession() {
        if (xposed == null) runCatching { backend.rotateSession(sessionToken()) }
            .onFailure { ignoreFailure { Log.e(TAG, "log session rotation failed", it) } }
        emitSessionHeader()
    }

    /**
     * Writes a one-time per-process session header (device / build / module version) so the log has
     * the exact ROM and module build that produced it — the key fact for triaging OTA-dependent
     * breakage. Emitted at INFO once per process session; an explicit higher log level drops it,
     * but the log-dump interface prepends a fresh header regardless.
     */
    private fun emitSessionHeader() {
        if (sessionHeaderEmitted) return
        sessionHeaderEmitted = true
        i("Session", sessionHeader())
    }

    fun sessionHeader(): String {
        val hyperOs = runCatching {
            val sp = Class.forName("android.os.SystemProperties")
            sp.getMethod("get", String::class.java, String::class.java)
                .invoke(null, "ro.miui.ui.version.name", "") as String
        }.getOrNull().orEmpty()
        return buildString {
            append("device=${android.os.Build.DEVICE} model=${android.os.Build.MODEL} android=${android.os.Build.VERSION.RELEASE}(SDK${android.os.Build.VERSION.SDK_INT})")
            append(" build=${android.os.Build.ID}/${android.os.Build.DISPLAY}")
            if (hyperOs.isNotBlank()) append(" hyperos=$hyperOs")
            append(" fingerprint=${android.os.Build.FINGERPRINT}")
            append(" module=v${BuildConfig.VERSION_CODE} process=$processTag")
        }
    }

    private fun sessionToken(): String {
        val bootId = runCatching {
            File("/proc/sys/kernel/random/boot_id").readText().trim()
        }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: ((System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 1000L).toString()
        return "v${BuildConfig.VERSION_CODE}_$bootId"
    }

    fun bindXposed(interfaceRef: XposedInterface) {
        SettingsDiagnostics.bind(::write)
        sessionHeaderEmitted = false
        xposed = interfaceRef
        d("DebugLog", "bound LSPosed logger api=${interfaceRef.apiVersion}")
    }

    fun prepareForHotReload() {
        controlListeners.clear()
        runCatching { removePropertyObserver() }.onFailure {
            ignoreFailure { Log.w(TAG, "log-tag observer cleanup failed", it) }
        }
        repeatLimiter.drain(SystemClock.elapsedRealtime(), force = true).forEach(::enqueue)
        synchronized(this) {
            // Final: a recreated worker thread would keep this retired generation's loader alive.
            workerRetired = true
            pendingFlush?.cancel(false)
            pendingFlush = null
            pendingDrain?.cancel(false)
            pendingDrain = null
            flushExecutor?.shutdown()
            flushExecutor = null
        }
        // Never hold the scheduling monitor across log IO: producers must stay non-blocking.
        flushPendingLines()
        xposed = null
        backend.retire()
    }

    fun d(scope: String, message: String) = write(Log.DEBUG, scope, message, null)
    /** Gate expensive diagnostics before reflection or task submission. No audit event is emitted. */
    fun isEnabled(priority: Int): Boolean = priority >= currentThreshold()

    /** Inline to avoid a capturing closure. Outcome/audit messages must use their eager helpers. */
    inline fun d(scope: String, message: () -> String) {
        if (isEnabled(Log.DEBUG)) d(scope, message())
    }
    fun i(scope: String, message: String) = write(Log.INFO, scope, message, null)
    fun w(scope: String, message: String, throwable: Throwable? = null) = write(Log.WARN, scope, message, throwable)
    fun e(scope: String, message: String, throwable: Throwable? = null) = write(Log.ERROR, scope, message, throwable)
    fun hookRegistered(scope: String, target: String) = d(scope, "HOOK_OK target=$target")
    fun hookFailed(scope: String, target: String, throwable: Throwable? = null) = e(scope, "HOOK_FAILED target=$target", throwable)
    fun hookSkipped(scope: String, target: String, reason: String) = w(scope, "HOOK_SKIPPED target=$target reason=$reason")
    fun hookSkippedDebug(scope: String, target: String, reason: String) = d(scope, "HOOK_SKIPPED target=$target reason=$reason")

    private val repeatLimiter = LogRepeatLimiter()
    private data class Pending(val record: LogRecord, val throwable: Throwable?, val logger: XposedInterface?)
    private val flushLock = Any()
    private val records = PendingLogQueue<Pending>()

    private fun currentThreshold(): Int = backend.level()

    private val reportedProblems = ThreadLocal.withInitial { 0 }

    /**
     * Warnings, errors and hook-skip reasons (any level) written on this thread, so an installer can
     * tell whether a hooker explained an outcome that installed nothing.
     */
    fun reportedProblemCount(): Int = reportedProblems.get()!!

    private fun write(priority: Int, scope: String, message: String, throwable: Throwable?) {
        // Counted before threshold filtering: a configured quiet level must not turn an explained
        // skip into an "unexplained" one.
        if (priority >= Log.WARN || message.startsWith("HOOK_SKIPPED")) reportedProblems.set(reportedProblems.get()!! + 1)
        // Successful target registration is diagnostic detail. Severity never depends on words
        // like "error" appearing inside a successful operation's description.
        val effective = if (priority == Log.INFO && message.startsWith("HOOK_OK")) Log.DEBUG else priority
        if (effective < currentThreshold()) return
        val record = LogRecord(
            formatter.get()!!.format(Date()), levelName(effective), pidString, scope,
            LogCodec.event(message, throwable != null), message.take(8000),
            throwable?.let { Log.getStackTraceString(it).trimEnd().take(16000) }.orEmpty(),
            processTag, if (xposed == null) "app" else "LSPosed"
        )
        repeatLimiter.drain(SystemClock.elapsedRealtime()).forEach(::enqueue)
        if (repeatLimiter.accept(record, SystemClock.elapsedRealtime())) enqueue(record, throwable)
        scheduleRepeatDrain()
    }

    /**
     * Arms one drain for the oldest open repeat window. Nothing is scheduled while the limiter is
     * empty, so an idle process has no periodic logger wakeup; each drain re-arms only for the
     * windows that remain open.
     */
    @Synchronized
    private fun scheduleRepeatDrain() {
        if (workerRetired || pendingDrain?.isDone == false) return
        val deadline = repeatLimiter.nextDeadline() ?: return
        val delay = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        pendingDrain = runCatching {
            getFlushExecutor().schedule({
                synchronized(this) { pendingDrain = null }
                repeatLimiter.drain(SystemClock.elapsedRealtime()).forEach(::enqueue)
                scheduleRepeatDrain()
            }, delay, TimeUnit.MILLISECONDS)
        }.getOrNull()
    }

    private fun enqueue(record: LogRecord, throwable: Throwable? = null) {
        val priority = when (record.level) { "E", "F" -> Log.ERROR; "W" -> Log.WARN; "I" -> Log.INFO; else -> Log.DEBUG }
        if (record.event == "REPEATED" && priority < currentThreshold()) return
        val timedRecord = if (record.event == "REPEATED") {
            record.copy(time = formatter.get()!!.format(Date()))
        } else record
        val expedite = records.offer(record.level, Pending(timedRecord, throwable, xposed),
            timedRecord.message.length + timedRecord.stack.length + timedRecord.scope.length + 128)
        // Late lines from a retired generation are written by their caller, outside the monitor.
        if (workerRetired) flushPendingLines() else scheduleFlush(expedite || priority >= Log.WARN)
    }

    @Synchronized
    private fun scheduleFlush(immediate: Boolean) {
        if (workerRetired) return
        val current = pendingFlush
        if (current?.isDone == false) {
            if (!immediate || current.getDelay(TimeUnit.MILLISECONDS) <= 0L) return
            current.cancel(false)
        }
        pendingFlush = runCatching {
            getFlushExecutor().schedule({
                pendingFlush = null
                flushPendingLines()
            }, if (immediate) 0L else FLUSH_DELAY_MS, TimeUnit.MILLISECONDS)
        }.getOrElse {
            // The logger's own failures must never re-enter DebugLog.
            ignoreFailure { Log.e(TAG, "log worker unavailable", it) }
            null
        }
    }

    @Volatile private var workerRetired = false

    @Synchronized
    private fun getFlushExecutor(): ScheduledExecutorService {
        flushExecutor?.takeUnless { it.isShutdown }?.let { return it }
        // The core thread times out between flushes; a single-thread scheduled executor kept one
        // idle thread alive for the life of every hooked process.
        return ScheduledThreadPoolExecutor(1) { runnable ->
            Thread(runnable, "HyperTweakDebugLog").apply { isDaemon = true }
        }.apply {
            setKeepAliveTime(FLUSH_WORKER_KEEP_ALIVE_MS, TimeUnit.MILLISECONDS)
            allowCoreThreadTimeOut(true)
            removeOnCancelPolicy = true
        }.also { flushExecutor = it }
    }

    private fun flushPendingLines() = synchronized(flushLock) {
        val batch = records.drain()
        val pending = if (batch.dropped.isNotEmpty()) {
            val loss = LogRecord(formatter.get()!!.format(Date()), "W", Process.myPid().toString(),
                "DebugLog", "DROPPED",
                "log queue overflow: dropped=${batch.dropped.values.sum()} byLevel=${batch.dropped}",
                process = processTag, source = if (xposed == null) "app" else "LSPosed")
            listOf(Pending(loss, null, xposed)) + batch.values
        } else batch.values
        if (pending.isEmpty()) return@synchronized
        val localLines = mutableListOf<String>()
        for ((record, throwable, logger) in pending) {
            val priority = when (record.level) { "E", "F" -> Log.ERROR; "W" -> Log.WARN; "I" -> Log.INFO; else -> Log.DEBUG }
            val text = "${record.scope}: ${record.message}"
            ignoreFailure { Log.println(priority, TAG, text + if (record.stack.isBlank()) "" else "\n${record.stack}") }
            if (logger != null) {
                runCatching {
                    if (throwable == null) logger.log(priority, TAG, text)
                    else logger.log(priority, TAG, text, throwable)
                }.onFailure { ignoreFailure { Log.e(TAG, "LSPosed log forwarding failed", it) } }
            } else localLines += LogCodec.encode(record)
        }
        // Hook-side remote preferences are a configuration channel, not a writable log store.
        // LSPosed owns those records; the app reads them through LsposedLogReader.
        if (localLines.isNotEmpty()) runCatching { backend.append(processTag, localLines) }
            .onFailure { ignoreFailure { Log.e(TAG, "app log persistence failed", it) } }
    }

    private fun levelName(priority: Int): String = when (priority) {
        Log.ERROR -> "E"; Log.WARN -> "W"; Log.INFO -> "I"; else -> "D"
    }
}
