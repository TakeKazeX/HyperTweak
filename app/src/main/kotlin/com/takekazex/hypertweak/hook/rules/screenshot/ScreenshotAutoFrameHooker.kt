package com.takekazex.hypertweak.hook.rules.screenshot

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.settings.contract.ScreenshotSettingsKeys
import com.takekazex.hypertweak.hook.base.cachedDeclaredMethod
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.dex.DexRuntime
import com.takekazex.hypertweak.hook.base.dex.DexFeature
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.net.Uri
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import java.io.File
import java.lang.reflect.Field
import java.util.WeakHashMap
import androidx.core.graphics.scale

/** Native frame composition at the full-screen save boundary, leaving capture/scroll bitmaps alone. */
object ScreenshotAutoFrameHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingScreenshotAutoFrameEnabled

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingScreenshotAutoFrameEnabled by hookSetting(false) { Preferences.getBoolean(ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME, false) }
    private val settingScreenshotEditorMode by hookSetting(0) { ScreenshotSettingsKeys.editorMode(Preferences.getInt(ScreenshotSettingsKeys.KEY_SCREENSHOT_FRAME_EDITOR_MODE, 0)) }

    private const val TAG = "ScreenshotAutoFrame"
    private const val RECEIPTS = "hypertweak_screenshot_frames"
    private data class Source(val type: Int, val displayId: Int, val owner: java.lang.ref.WeakReference<Any>? = null)
    private data class Transformation(val data: Any, val original: Bitmap, val framed: Bitmap, val source: File)
    private data class Preview(val original: Bitmap, val bitmap: Bitmap)
    private val previews = generationMainResource(WeakHashMap<Any, Preview>()) { it.clear() }
    private val renderedSources = generationMainResource(WeakHashMap<Bitmap, File>()) { it.clear() }
    private val sources = generationMainResource(WeakHashMap<Any, Source>()) { it.clear() }
    private val enrolled = generationMainResource(WeakHashMap<Any, Source>()) { it.clear() }
    private val transformations = generationMainResource(WeakHashMap<Any, Transformation>()) { it.clear() }
    private val saveSources = ThreadLocal<ArrayDeque<Source>>()
    @Volatile
    private var retired = false
    init { generationCleanup { retired = true } }
    private var frameAccess: NativeScreenshotFrameAccess? by generationState { null }

    override fun onHook() {
        retired = false
        if (hookParam.processName !in setOf("com.miui.screenshot", "com.miui.screenshot:photo_editor")) return
        val apk = hookParam.appInfo?.sourceDir ?: return
        val cached = resolveFrame(apk, cacheOnly = true)
        if (cached != null) installDexContract { installFrame(cached) }
        else prepareDexTargets("screenshot.frame", resolve = { resolveFrame(apk, cacheOnly = false) }, install = ::installFrame)
    }

    private object FrameFeature : DexFeature {
        override val id = "screenshot.frame"
        override val schema = 1
    }
    private fun resolveFrame(apk: String, cacheOnly: Boolean): NativeScreenshotFrameAccess? = DexRuntime.resolve(
        feature = FrameFeature, apkPath = apk, cacheDir = dexCacheDirectory, cacheOnly = cacheOnly,
        compute = { session ->
            val requests = requireNotNull(session.dexKit { bridge ->
                bridge.findMethod { matcher {
                    returnType("void")
                    paramTypes("com.miui.screenshot.core.domain.ScreenshotData", "java.util.function.Consumer", null)
                } }.map { it.descriptor }
            }) { "Screenshot frame candidate backend unavailable" }
            DebugLog.d(TAG, "cold request candidates=${requests.size}")
            ScreenshotFrameResolver(DexRuntime.operands(apk), requests).resolve().encode()
        },
        decode = { values, _ -> ScreenshotFrameResolver.decode(values, classLoader)?.let {
            NativeScreenshotFrameAccess(classLoader, it)
        } },
    )

    private fun installFrame(access: NativeScreenshotFrameAccess) {
        access.saveCallChain.forEach { member ->
            check(deoptimize(member)) { "Cannot prepare native save call chain: $member" }
        }
        // A preparation publication rolls back its new handles if any safeguard fails.
        // Saving stays native until every editor safeguard is installed.
        installEditorHooks(access)
        if (isMainProcess) installSaveHooks(access)
        frameAccess = access
        DebugLog.hookRegistered(TAG, "native frame/save/editor contract")
    }

    private fun installSaveHooks(access: NativeScreenshotFrameAccess) {
        deoptimize(access.thumbnailReady)
        access.thumbnailReady.hook("screenshot_frame_native_thumbnail") {
            after { param ->
                val preview = synchronized(previews) { previews[param.thisObject] } ?: return@after
                boundary("restore native framed thumbnail") { access.updatePreview(param.thisObject, preview.original, preview.bitmap) }
            }
        }
        access.request.hook("screenshot_frame_source") {
            before { param ->
                val owner = param.thisObject
                // Invalidate first so a failed new request cannot inherit a previous enrollment.
                synchronized(sources) { sources.remove(owner) }
                synchronized(previews) { previews.remove(owner) }
                if (retired) return@before
                boundary("read capture source") {
                    val request = param.args.firstOrNull() ?: return@boundary
                    val source = Source((access.requestType.invoke(request) as Number).toInt(),
                        (access.displayId.invoke(request) as Number).toInt(), java.lang.ref.WeakReference(owner))
                    synchronized(sources) { sources[owner] = source }
                    DebugLog.d(TAG, "capture source type=${source.type} display=${source.displayId}")
                }
            }
        }
        access.save.hook("screenshot_frame_full_save") {
            before { param ->
                val source = synchronized(sources) { sources[param.thisObject] } ?: Source(-1, -1)
                val stack = saveSources.get() ?: ArrayDeque<Source>().also(saveSources::set)
                stack.addLast(source)
            }
            after {
                saveSources.get()?.let { stack ->
                    if (stack.isNotEmpty()) stack.removeLast()
                    if (stack.isEmpty()) saveSources.remove()
                }
            }
        }
        access.taskConstructor.hook("screenshot_frame_save_task") {
            after { param ->
                val task = param.thisObject
                val source = saveSources.get()?.lastOrNull() ?: return@after
                if (!retired && source.type == 1 && source.displayId == 0) {
                    synchronized(enrolled) { enrolled[task] = source }
                    DebugLog.d(TAG, "full-screen save task enrolled")
                }
            }
        }
        access.write.hook("screenshot_frame_receipt") {
            after { param ->
                val task = param.thisObject
                if (synchronized(transformations) { !transformations.containsKey(task) }) return@after
                boundary("record saved frame") {
                    val notify = access.notify.get(task) ?: return@boundary
                    if (access.success.get(notify) != true) return@boundary
                    val data = (param.args.getOrNull(1) as? Array<*>)?.singleOrNull() ?: return@boundary
                    val context = access.context.get(data) as? Context ?: return@boundary
                    publish(context, access.uri.get(notify) as? Uri, synchronized(transformations) { transformations[task]?.source })
                    DebugLog.d(TAG, "native framed PNG saved")
                }
            }
        }
        access.worker.hook("screenshot_frame_worker") {
            before { param ->
                val task = param.thisObject
                val source = synchronized(enrolled) { enrolled.remove(task) } ?: return@before
                if (retired) return@before
                val enabled = settingScreenshotAutoFrameEnabled
                DebugLog.d(TAG, "screenshot save settings enabled=$enabled")
                if (!enabled) return@before
                boundary("compose native screenshot frame") {
                    val data = (param.args.firstOrNull() as? Array<*>)?.singleOrNull() ?: return@boundary
                    val original = access.bitmap.get(data) as? Bitmap ?: return@boundary
                    val context = access.context.get(data) as? Context ?: return@boundary
                    if (original.isRecycled) return@boundary
                    val display = (context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
                        ?.getDisplay(0) ?: return@boundary
                    val size = Point()
                    @Suppress("DEPRECATION")
                    display.getRealSize(size)
                    if (!ScreenshotFramePolicy.eligible(source.type, source.displayId, original.width,
                            original.height, size.x, size.y)) return@boundary
                    val receiptDirectory = File(context.filesDir, RECEIPTS)
                    check(receiptDirectory.isDirectory || receiptDirectory.mkdirs()) {
                        "Cannot prepare editor frame receipts"
                    }
                    val composeStarted = System.nanoTime()
                    val framed = access.render(original) ?: run {
                        DebugLog.w(TAG, "native frame material unavailable or incompatible; saving original")
                        return@boundary
                    }
                    val composeMs = (System.nanoTime() - composeStarted) / 1_000_000
                    try {
                        boundary("prepare native framed thumbnail") { source.owner?.get()?.let { owner ->
                            val copy = framed.scale(400, (framed.height * 400f / framed.width).toInt())
                            synchronized(previews) { previews[owner] = Preview(original, copy) }
                            (access.thumbnail.get(owner) as? android.view.View)?.post {
                                boundary("update native screenshot preview") { access.updatePreview(owner, original, copy) }
                            }
                        } }
                        val preserveStarted = System.nanoTime()
                        val raw = sourceStore(context).capture { original.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        DebugLog.d(TAG, "frame prepare=${composeMs}ms original=${(System.nanoTime() - preserveStarted) / 1_000_000}ms")
                        synchronized(transformations) { transformations[task] = Transformation(data, original, framed, raw) }
                        mutateSave(task, data, framed, access)
                    } catch (error: Throwable) {
                        synchronized(transformations) { transformations.remove(task) }
                        boundary("restore preview after frame setup failure") {
                            source.owner?.get()?.let { owner ->
                                synchronized(previews) { previews.remove(owner) }
                                (access.thumbnail.get(owner) as? android.view.View)?.post {
                                    boundary("restore original screenshot preview") { access.updatePreview(owner, original, original) }
                                }
                            }
                        }
                        framed.recycle()
                        throw error
                    }
                }
            }
            after { param ->
                val task = param.thisObject
                val change = synchronized(transformations) { transformations.remove(task) } ?: return@after
                boundary("release frame save bitmap") {
                    // The host/controller still owns the original and may be starting a long capture.
                    if (access.bitmap.get(change.data) === change.framed) access.bitmap.set(change.data, change.original)
                    if (!change.framed.isRecycled) change.framed.recycle()
                }
            }
        }
    }

    /** Roll back all fields on setup failure, before the host creates any file or MediaStore row. */
    private fun mutateSave(task: Any, data: Any, framed: Bitmap, access: NativeScreenshotFrameAccess) {
        val notify = access.notify.get(task) ?: error("Missing native save metadata")
        val writes = listOf(
            Triple(access.bitmap, data, framed),
            Triple(access.format, data, Bitmap.CompressFormat.PNG),
            Triple(access.taskWidth, task, framed.width),
            Triple(access.taskHeight, task, framed.height),
            Triple(access.fileTemplate, task, "Screenshot_%s_%s.png"),
            Triple(access.width, notify, framed.width),
            Triple(access.height, notify, framed.height),
        )
        val originals = writes.map { (field, owner, _) -> field.get(owner) }
        try {
            writes.forEach { (field, owner, value) -> field.set(owner, value) }
        } catch (error: Throwable) {
            writes.forEachIndexed { index, (field, owner, _) ->
                runCatching { field.set(owner, originals[index]) }.onFailure(error::addSuppressed)
            }
            throw error
        }
    }

    private fun sourceStore(context: Context) = ScreenshotFrameSources(File(context.filesDir, "hypertweak_screenshot_sources"))

    private fun installEditorHooks(access: NativeScreenshotFrameAccess) {
        val manager = classLoader.loadClass("com.miui.gallery.editor.photo.scribbles.ScreenImageManager")
        val source = HostAccess.requireDeclaredField(manager, "mSource", accessible = true)
        val context = HostAccess.requireDeclaredField(manager, "mContext", accessible = true)
        val sessions = ScreenshotEditorSessions {
            settingScreenshotEditorMode.also { DebugLog.d(TAG, "screenshot editor session mode=$it") }
        }
        val saveAsPng = HostAccess.requireDeclaredMethod(manager, "setNeedSaveAsPng", Boolean::class.javaPrimitiveType, accessible = false)
        val rawFiles = WeakHashMap<Any, File>()
        val identities = WeakHashMap<Any, ScreenshotMediaIdentity>()
        val initialized = WeakHashMap<Any, Boolean>()
        val open = HostAccess.requireDeclaredMethod(manager, "openInputStream", accessible = true)
        val initialize = HostAccess.requireDeclaredMethod(manager, "initializePreview", accessible = false)
        val release = HostAccess.requireDeclaredMethod(manager, "release", accessible = false)
        val activity = classLoader.loadClass("com.miui.gallery.editor.photo.screen.home.ScreenEditorActivity")
        val viewModel = HostAccess.requireDeclaredField(activity, "mViewModel", accessible = true)
        val model = classLoader.loadClass("com.miui.gallery.editor.photo.scribbles.ScreenEditorViewModel")
        val getShell = HostAccess.requireDeclaredMethod(model, "getShellManager", accessible = false)
        val shell = classLoader.loadClass("com.miui.gallery.editor.photo.scribbles.ScreenShellManager")
        val imageManagerField = HostAccess.requireDeclaredField(activity, "mScreenImageManager", accessible = true)
        val portrait = HostAccess.requireDeclaredField(shell, "mIsRightRatio", accessible = true)
        val checkEnabled = HostAccess.requireDeclaredMethod(shell, "checkShellFuncEnabled", Context::class.java, accessible = false)
        val operation = HostAccess.requireDeclaredField(shell, "mScreenShellOperation", accessible = true)
        val shellOperation = classLoader.loadClass("com.miui.gallery.editor.photo.screen.shell.IScreenShellOperation")
        val baseline = HostAccess.requireDeclaredMethod(shellOperation, "updateLastShellStatus", accessible = false)
        val doShell = shell.declaredMethods.single { it.name == "doShell" && it.parameterCount == 1 }
        val fragment = classLoader.loadClass("com.miui.gallery.editor.photo.scribbles.ImageEditorFragment")
        val ready = HostAccess.requireDeclaredMethod(fragment, "setPreviewBitmap", Bitmap::class.java, accessible = false)
        val getActivity = HostAccess.requirePublicMethod(fragment, "getActivity", accessible = false)
        val export = classLoader.loadClass("com.miui.gallery.editor.photo.app.ExportTask")
        val exportContext = classLoader.loadClass("com.miui.gallery.editor.photo.app.ExportContext")
        val exportData = classLoader.loadClass("com.miui.gallery.editor.photo.app.ExportSaveData")
        val image = HostAccess.requireDeclaredField(exportData, "image", accessible = true)
        val notify = HostAccess.requireDeclaredField(export, "mNotifyMediaStoreData", accessible = true)
        val onExport = HostAccess.requireDeclaredMethod(export, "onExport", exportContext, exportData, accessible = false)
        val renderData = classLoader.loadClass("com.miui.gallery.editor.photo.screen.core.ScreenRenderData")
        val drawEntry = classLoader.loadClass("com.miui.gallery.editor.photo.screen.core.ScreenDrawEntry")
        val render = HostAccess.requireDeclaredMethod(renderData, "apply", Bitmap::class.java, Boolean::class.javaPrimitiveType, accessible = false)
        val draw = HostAccess.requireDeclaredMethod(drawEntry, "apply", Bitmap::class.java, Boolean::class.javaPrimitiveType, accessible = false)
        val shellEntry = HostAccess.requireDeclaredField(renderData, "mScreenShellEntry", accessible = true)
        val renderJob = ThreadLocal<Any>()
        val rawRender = WeakHashMap<Any, File>()
        listOf(initialize, open, ready, onExport, render, draw, checkEnabled).forEach { check(deoptimize(it)) }

        fun identify(owner: Any): ScreenshotMediaIdentity? {
            synchronized(identities) { identities[owner] }?.let { return it }
            val host = context.get(owner) as? Context ?: return null
            val uri = source.get(owner) as? Uri ?: return null
            val identity = ScreenshotMediaIdentity.read(host, uri) ?: return null
            val receipt = ScreenshotFrameReceipts(File(host.filesDir, RECEIPTS))
            if (!receipt.contains(identity.key, identity.stamp) &&
                !access.matchesSavedFrame(identity.width, identity.height, identity.mime)) return null
            synchronized(identities) { identities[owner] = identity }
            return identity
        }
        initialize.hook("screenshot_frame_editor_original") {
            before { param ->
                if (retired) return@before
                boundary("restore native editable original") {
                    val owner = param.thisObject
                    if (sessions.mode(owner) != 0) return@boundary
                    if (synchronized(rawFiles) { rawFiles.containsKey(owner) }) return@boundary
                    val identity = identify(owner) ?: return@boundary
                    val host = context.get(owner) as? Context ?: return@boundary
                    val store = sourceStore(host)
                    val cached = store.find(identity)
                    val raw = cached ?: run {
                        val uri = source.get(owner) as Uri
                        val framed = host.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
                            ?: return@boundary
                        try {
                            val restored = access.recoverOriginal(framed)
                            try { store.capture { restored.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                            finally { if (restored !== framed) restored.recycle() }
                        } finally { framed.recycle() }
                    }
                    synchronized(rawFiles) { rawFiles[owner] = raw }
                    DebugLog.d(TAG, "editable original ready cached=${cached != null}")
                }
            }
        }
        open.hook("screenshot_frame_editor_original_stream") {
            before { param ->
                val file = synchronized(rawFiles) { rawFiles[param.thisObject] } ?: return@before
                boundary("read editable screenshot") { param.result = file.inputStream() }
            }
        }
        ready.hook("screenshot_frame_editor_native_default") {
            after { param ->
                if (retired) return@after
                boundary("enable native removable frame") {
                    val host = getActivity.invoke(param.thisObject) as? Activity ?: return@boundary
                    if (!activity.isInstance(host)) return@boundary
                    val imageManager = imageManagerField.get(host) ?: return@boundary
                    if (synchronized(rawFiles) { !rawFiles.containsKey(imageManager) }) return@boundary
                    if (synchronized(initialized) { initialized.put(imageManager, true) == true }) return@boundary
                    val vm = viewModel.get(host) ?: return@boundary
                    val nativeShell = getShell.invoke(vm) ?: return@boundary
                    portrait.setBoolean(nativeShell, true)
                    checkEnabled.invoke(nativeShell, host)
                    doShell.invoke(nativeShell, host)
                    operation.get(nativeShell)?.let { baseline.invoke(it) }
                    DebugLog.d(TAG, "native editable frame enabled")
                }
            }
        }
        // Capture the annotated, unframed draw result, before the native shell applies once.
        render.hook("screenshot_frame_editor_render") {
            before { param -> if (shellEntry.get(param.thisObject) != null) renderJob.set(param.thisObject) }
            after { param ->
                val job = renderJob.get() ?: return@after
                renderJob.remove()
                val raw = synchronized(rawRender) { rawRender.remove(job) } ?: return@after
                (param.result as? Bitmap)?.let { synchronized(renderedSources) { renderedSources[it] = raw } }
            }
        }
        draw.hook("screenshot_frame_editor_draw_source") {
            after { param ->
                val job = renderJob.get() ?: return@after
                val bitmap = param.result as? Bitmap ?: return@after
                boundary("preserve edited unframed screenshot") {
                    val host = hookParam.appContext ?: classLoader.loadClass("com.miui.gallery.util.StaticContext")
                        .cachedDeclaredMethod("sGetAndroidContext", accessible = false).invoke(null) as? Context ?: return@boundary
                    val raw = sourceStore(host).capture { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    synchronized(rawRender) { rawRender[job] = raw }
                }
            }
        }
        onExport.hook("screenshot_frame_editor_export") {
            after { param ->
                if (param.result != true) return@after
                boundary("bind edited original") {
                    val data = param.args.getOrNull(1) ?: return@boundary
                    val bitmap = image.get(data) as? Bitmap ?: return@boundary
                    val raw = synchronized(renderedSources) { renderedSources.remove(bitmap) } ?: return@boundary
                    val owner = param.args.firstOrNull()?.takeIf(manager::isInstance) ?: return@boundary
                    val host = context.get(owner) as? Context ?: return@boundary
                    val info = notify.get(param.thisObject) ?: return@boundary
                    publish(host, access.uri.get(info) as? Uri, raw)
                }
            }
        }
        checkEnabled.hook("screenshot_frame_editor_flattened") {
            before { param ->
                if (retired) return@before
                boundary("keep framed screenshot directly editable") {
                    val host = param.args.firstOrNull()?.takeIf(activity::isInstance) ?: return@boundary
                    val imageManager = imageManagerField.get(host) ?: return@boundary
                    if (sessions.mode(imageManager) != 1) return@boundary
                    val editorContext = context.get(imageManager) as? Context ?: return@boundary
                    val uri = source.get(imageManager) as? Uri ?: return@boundary
                    val identity = ScreenshotMediaIdentity.read(editorContext, uri) ?: return@boundary
                    val receipts = ScreenshotFrameReceipts(File(editorContext.filesDir, RECEIPTS))
                    if (!receipts.contains(identity.key, identity.stamp) &&
                        !access.matchesSavedFrame(identity.width, identity.height, identity.mime)) return@boundary
                    // Keep the saved composite as the editor source. A separate native shell layer
                    // hides the crop handles and would add a second frame on export.
                    // Let the host publish its disabled state to the toolbar's LiveData observers.
                    saveAsPng.invoke(imageManager, true)
                    portrait.setBoolean(param.thisObject, false)
                    DebugLog.d(TAG, "framed screenshot opened for whole-image cropping")
                }
            }
        }
        release.hook("screenshot_frame_editor_release") {
            after { param ->
                sessions.release(param.thisObject)
                synchronized(rawFiles) { rawFiles.remove(param.thisObject) }
                synchronized(identities) { identities.remove(param.thisObject) }
                synchronized(initialized) { initialized.remove(param.thisObject) }
            }
        }
    }

    private fun publish(context: Context, uri: Uri?, original: File? = null) {
        if (uri == null) return
        val identity = ScreenshotMediaIdentity.read(context, uri) ?: error("Saved frame MediaStore identity unavailable")
        val receipts = ScreenshotFrameReceipts(File(context.filesDir, RECEIPTS))
        original?.let { sourceStore(context).bind(identity, it) }
        receipts.publish(identity.key, identity.stamp)
    }

    private inline fun boundary(action: String, block: () -> Unit) {
        runCatching(block).onFailure { DebugLog.w(TAG, action, it) }
    }

    @Synchronized override fun onPrepareHotReload() {
        retired = true
        frameAccess?.close()

        synchronized(previews) { previews.clear() }
        synchronized(sources) { sources.clear() }
        synchronized(enrolled) { enrolled.clear() }
        // In-flight worker callbacks own their generated bitmap until native writing finishes.
    }
}
