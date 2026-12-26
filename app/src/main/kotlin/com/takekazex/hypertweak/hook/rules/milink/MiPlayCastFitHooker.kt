package com.takekazex.hypertweak.hook.rules.milink

import android.app.Service
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.display.VirtualDisplay
import android.os.Handler
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostClass
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.loadHostClassOrNull
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Keeps MiPlay casts from losing content. MiPlay renders a phone-shaped virtual display into a TV-shaped
 * stream and, when it takes the sides for black bars, zooms until they are cut off.
 *
 * In landscape mirroring the zoom is right for a 16:9 video with empty sides, but the host keeps it
 * after controls or subtitles appear there; the detector's current answer decides instead. Portrait
 * always fills the height because its sides are empty. A single cast app owns the virtual display, so that display takes the stream's size and
 * the app lays itself out for the TV. Density stays: changing it would recreate most players.
 */
internal object MiPlayCastFitHooker : StaticHooker() {
    private const val TAG = "MiPlayCastFit"
    private const val MIRROR = "com.xiaomi.miplay.client.miracast.mirror"
    private const val SERVICE = "com.xiaomi.miplay.client.MiPlayService"
    private const val MODE_APP = 1

    /** Bars this close to full width still count as empty: video edges are off by a pixel or two. */
    private const val EDGE_TOLERANCE_PX = 8

    /** Checks in a row that must find empty sides before zooming in; zooming out is immediate. */
    private const val EMPTY_CHECKS = 2

    private val enabled by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_MILINK_CAST_FIT_SCREEN, false)
    }

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = enabled

    private class Request(server: Any, val mode: Int) {
        val server = WeakReference(server)
    }

    private val hostState = generationState<Host?> { null }
    private var host by hostState

    /** Last mode the host asked for; it drops requests that arrive before the encoder exists. */
    private val requestState = generationState<Request?> { null }
    private var request by requestState

    private val emptyChecksState = generationState { 0 }
    private var emptyChecks by emptyChecksState

    override fun onHook() {
        val members = runCatching { Host(classLoader) }.getOrElse {
            DebugLog.hookFailed(TAG, "MiPlay mirror contract", it)
            return
        }
        host = members
        // The forwarders are small enough for ART to inline into these callers.
        members.callers.forEach { if (!deoptimize(it)) DebugLog.w(TAG, "caller stays optimized: $it") }

        members.smoothEdges.hook("miplay_cast_edges") {
            before { param ->
                HookFailurePolicy.open(TAG, "black edges", Unit) {
                    val full = param.args[5] as Int
                    // Zero for sources narrower than the stream, whose bars are above and below.
                    if (generationRetired || full <= 0) return@open
                    val empty = minOf(param.args[0] as Int, param.args[1] as Int) >= full - EDGE_TOLERANCE_PX
                    emptyChecks = if (empty) minOf(emptyChecks + 1, EMPTY_CHECKS) else 0
                    val side = if (emptyChecks == EMPTY_CHECKS) full else 0
                    param.result = members.newEdges.newInstance(side, side, 0, 0)
                }
            }
        }
        members.chooseScale.hook("miplay_cast_scale") {
            before { param ->
                HookFailurePolicy.open(TAG, "mirror scale", Unit) {
                    if (generationRetired) return@open
                    val (sourceWidth, sourceHeight, streamWidth, streamHeight) = List(4) { param.args[it] as Int }
                    val renderer = param.thisObject
                    val landscape = members.landscape.invoke(renderer, members.rendererContext.get(renderer)) as Boolean
                    // Filling a display narrower than the stream would cut its top and bottom instead.
                    if (!landscape) param.args[4] = sourceWidth * streamHeight > streamWidth * sourceHeight
                }
            }
        }
        members.updateMode.hook("miplay_cast_mode") {
            after { param ->
                HookFailurePolicy.open(TAG, "mirror mode", Unit) {
                    if (generationRetired) return@open
                    val server = param.thisObject
                    val mode = param.args[0] as Int
                    request = Request(server, mode)
                    apply(members, server, appMode = mode == MODE_APP)
                }
            }
        }
        members.startRender.hook("miplay_cast_render_start") {
            after { param ->
                HookFailurePolicy.open(TAG, "render start", Unit) {
                    val pending = request?.takeIf { it.mode == MODE_APP && !generationRetired } ?: return@open
                    val server = pending.server.get() ?: return@open
                    if (members.renderOf(server) !== param.thisObject) return@open
                    members.renderMode.invoke(param.thisObject, MODE_APP)
                    apply(members, server, appMode = true)
                }
            }
        }
        DebugLog.hookRegistered(TAG, "MiPlay cast fit ready")
    }

    /** A cast may already be running when the switch turns on or a new generation loads. */
    override fun recoverHotReloadHosts() = refreshLivingCast(appLayout = true)

    override fun onPrepareHotReload() = refreshLivingCast(appLayout = false)

    private fun refreshLivingCast(appLayout: Boolean) {
        val members = host ?: return
        HostAccess.onMain {
            val server = members.livingServer() ?: return@onMain
            val render = members.renderOf(server) ?: return@onMain
            if (members.mode.getInt(render) == MODE_APP) apply(members, server, appLayout)
        }
    }

    private fun apply(members: Host, server: Any, appMode: Boolean) {
        val render = members.renderOf(server) ?: return
        val display = members.display.invoke(server) as? VirtualDisplay ?: return
        val handler = members.handler.get(render) as? Handler ?: return
        val texture = members.surfaceTexture.get(render) as? SurfaceTexture ?: return
        val width = (if (appMode) members.streamWidth else members.sourceWidth).getInt(render)
        val height = (if (appMode) members.streamHeight else members.sourceHeight).getInt(render)
        // WindowManager places mirrored content by the buffer size it reads during the resize.
        texture.setDefaultBufferSize(width, height)
        display.resize(width, height, members.density.invoke(server) as Int)
        // The render thread owns the scale: a frame of the previous mode may still be drawing.
        handler.post {
            HookFailurePolicy.open(TAG, "render scale", Unit) {
                val renderer = members.textureRender.get(render) ?: return@open
                // App mode never recomputes the scale, so it would keep the mirror's last one.
                if (members.mode.getInt(render) != MODE_APP) return@open
                if (appMode) {
                    val scale = members.scale.get(renderer) as FloatArray
                    scale[0] = 1f
                    scale[5] = 1f
                } else {
                    members.fitScale.invoke(renderer)
                }
            }
        }
        DebugLog.i(TAG, "cast display ${width}x$height app=$appMode")
    }

    /** MiPlay keeps these names on the verified build; any missing or retyped member rejects all. */
    internal class Host(private val loader: ClassLoader) {
        private val server = load("$MIRROR.MirrorServer")
        private val capture = load("$MIRROR.CaptureService")
        private val encoder = load("$MIRROR.ScreenEncoder")
        private val render = load("$MIRROR.glec.EGLRender")
        private val texture = load("$MIRROR.glec.STextureRender")
        private val smoother = load("$MIRROR.glec.BlackEdgeSmoother")
        private val edges = load("$MIRROR.glec.BlackEdgeSmoother\$BlackEdge")
        private val service = load(SERVICE)
        private val int = Int::class.javaPrimitiveType!!
        private val bool = Boolean::class.javaPrimitiveType!!
        private val void = Void.TYPE

        private val serviceServer = field(service, "mMirrorServer", server)
        private val serverCapture = field(server, "capture", capture)
        private val captureEncoder = field(capture, "mscreenEncoder", encoder)
        private val encoderRender = field(encoder, "mEglRender", render)

        val handler = field(render, "mHandler", Handler::class.java)
        val surfaceTexture = field(render, "mSurfaceTexture", SurfaceTexture::class.java)
        val textureRender = field(render, "mTextureRender", texture)
        val mode = field(render, "mMirrorMode", int)
        val sourceWidth = field(render, "mSrcWidth", int)
        val sourceHeight = field(render, "mSrcHeight", int)
        val streamWidth = field(render, "mTextureWidth", int)
        val streamHeight = field(render, "mTextureHeight", int)
        val scale = field(texture, "mScaleMatrix", FloatArray::class.java)

        val display = method(server, "getVirtualDisplay", VirtualDisplay::class.java)
        val density = method(server, "getScreenDensity", int)
        val updateMode = method(server, "updateMirrorMode", void, int)
        val renderMode = method(render, "updateMirrorMode", void, int)
        val startRender = method(render, "start", void)
        val newEdges: Constructor<*> = edges.getDeclaredConstructor(int, int, int, int).apply { isAccessible = true }
        /** `smooth(left, right, top, bottom, scale, fullSideWidth)`. */
        val smoothEdges = method(smoother, "smooth", edges, *Array(6) { int })
        val rendererContext = field(texture, "mContext", Context::class.java)
        val landscape = method(texture, "isScreenLandscape", bool, Context::class.java)
        /** `getScale(sourceWidth, sourceHeight, streamWidth, streamHeight, fill)`. */
        val chooseScale = method(texture, "getScale", Float::class.javaPrimitiveType!!, int, int, int, int, bool)
        val fitScale = method(texture, "applySelfAdaptionScaleWithBlackCheck", void)

        val callers: List<Method> = buildList {
            add(encoder.declaredMethods.single { it.name == "streamScreen" })
            add(fitScale)
            add(method(texture, "applyVideoSelfAdaptionMode", void, bool, int, int))
            add(method(texture, "drawFrame", void, bool))
            // Anonymous class: the service binder.
            add(anonymous(service, "updateMirrorMode", int))
        }

        fun renderOf(server: Any): Any? = serverCapture.get(server)
            ?.let(captureEncoder::get)
            ?.let(encoderRender::get)

        fun livingServer(): Any? {
            val type = Class.forName("android.app.ActivityThread")
            val thread = HostAccess.requirePublicMethod(type, "currentActivityThread", accessible = false).invoke(null)
            val services = HostAccess.requireDeclaredField(type, "mServices", accessible = true).get(thread) as Map<*, *>
            return services.values.filterIsInstance<Service>().firstOrNull(service::isInstance)?.let(serviceServer::get)
        }

        private fun load(name: String): Class<*> = HostClass.forName(name, loader)

        private fun field(owner: Class<*>, name: String, type: Class<*>): Field =
            HostAccess.requireDeclaredField(owner, name, accessible = true).also {
                check(type.isAssignableFrom(it.type)) { "${owner.name}.$name is ${it.type.name}" }
            }

        private fun method(owner: Class<*>, name: String, result: Class<*>, vararg parameters: Class<*>): Method =
            HostAccess.requireDeclaredMethod(owner, name, *parameters, accessible = true).also {
                check(it.returnType == result) { "${owner.name}.$name returns ${it.returnType.name}" }
            }

        private fun anonymous(owner: Class<*>, name: String, parameter: Class<*>): Method =
            (1..20).mapNotNull { loadHostClassOrNull("${owner.name}$$it", loader) }
                .firstNotNullOfOrNull { type ->
                    type.declaredMethods.singleOrNull { it.name == name && it.parameterTypes.contentEquals(arrayOf(parameter)) }
                } ?: error("${owner.name} has no anonymous $name")
    }
}
