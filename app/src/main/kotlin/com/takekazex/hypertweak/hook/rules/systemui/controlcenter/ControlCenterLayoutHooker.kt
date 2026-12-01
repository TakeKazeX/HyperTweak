package com.takekazex.hypertweak.hook.rules.systemui.controlcenter

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.DynamicHooker
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.ControlCenterLayout
import com.takekazex.hypertweak.settings.contract.ControlCenterLayout.Box
import com.takekazex.hypertweak.settings.contract.ControlCenterLayout.Cell
import com.takekazex.hypertweak.settings.contract.ControlCenterLayout.Entry
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes.Element
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes.Size
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/**
 * Control-center main panel layout (控制中心编辑卡片 + 控制中心尺寸), OS4 `miui.systemui.plugin`.
 *
 * **Layout.** The panel is a `RecyclerView` with a plain 4-column `GridLayoutManager`, which
 * stretches every item of a row to the tallest one and cannot stack short items beside a taller
 * one. While either feature is on, this hooker lays the panel out itself: before-hooks on the
 * layout manager's `onLayoutChildren`, `scrollVerticallyBy` and the vertical scroll metrics
 * answer for the panel adapters' own layout managers (4 columns only; anything else stays
 * stock). Every item is attached and placed by [ControlCenterLayout.pack] in the order of
 * [ControlCenterLayout.visualOrder]; widths are the host's spans (`SpanSizeLookup.getSpanSize`,
 * where [ControlCenterCardResizeHooker] answers sizes), rows come from the configured sizes. The
 * adapter's own order stays the host's, so DiffUtil and the stock tile mover keep working. The
 * spread-row expand animation buckets holders by `SpanSizeLookup.getSpanGroupIndex`, answered
 * with the item's top grid row. Predictive item animations are off for these layout managers,
 * so added and removed items fade instead of sliding. Any failure leaves the stock layout to run.
 *
 * **Editor.** In the stock 编辑与排序 editor (the panel in `MainPanelController.Mode.EDIT`),
 * the fixed elements are hidden and cannot be dragged:
 * - `available(boolean)` of each fixed controller is forced true in EDIT;
 * - `MainPanelItemViewHolder.getDraggable()` is forced true for their holders in EDIT;
 * - their item views consume touches in EDIT so sliders and buttons stay inert while lifted
 *   (the host listener is restored on every bind out of EDIT and by a sweep when the mode
 *   returns to NORMAL);
 * - the drag callback's `onMove` reorders the stored order ([ControlCenterLayout.move]); two
 *   tiles of the tile grid keep the host's own tile mover. The order is held for the gesture and
 *   written once in `onStopDrag`. Drag reflows apply without item animations: interrupted move
 *   animations of `ControlCenterItemAnimator` leave views at wrong translations.
 *
 * Attached only from `SystemUIPluginHooker` with the plugin class loader.
 */
class ControlCenterLayoutHooker : DynamicHooker() {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingEdit by hookSetting(false) { Preferences.getBoolean(SystemUiSettingsKeys.KEY_CC_EDIT_ENABLED, false) }
    private val settingResize by hookSetting(false) { Preferences.getBoolean(SystemUiSettingsKeys.KEY_CC_RESIZE_ENABLED, false) }
    private val settingOrder by hookSetting("") { Preferences.getString(SystemUiSettingsKeys.KEY_CC_MAIN_CONTENT_ORDER, "") }
    private val settingLegacyCards by hookSetting("") { Preferences.getString(SystemUiSettingsKeys.KEY_CC_TOP_CARD_ORDER, "") }
    private val settingBrightness by hookSetting("") { Preferences.getString(SystemUiSettingsKeys.KEY_CC_SIZE_BRIGHTNESS, "") }
    private val settingVolume by hookSetting("") { Preferences.getString(SystemUiSettingsKeys.KEY_CC_SIZE_VOLUME, "") }
    private val settingMedia by hookSetting("") { Preferences.getString(SystemUiSettingsKeys.KEY_CC_SIZE_MEDIA, "") }

    private companion object {
        const val TAG = "ControlCenterLayout"
        const val PKG = "miui.systemui.controlcenter"
        const val ADAPTER = "$PKG.panel.main.recyclerview.MainPanelAdapter"
        const val ITEM_HOLDER = "$PKG.panel.main.recyclerview.MainPanelItemViewHolder"
        const val VIEW_HOLDER_BASE = "$PKG.panel.main.recyclerview.ControlCenterViewHolder"
        const val RECORD = "$PKG.panel.main.qs.QSRecord"
        const val CARDS = "$PKG.panel.main.qs.QSCardsController"
        const val TILES = "$PKG.panel.main.qs.QSListController"
        const val MEDIA = "$PKG.panel.main.media.MediaPlayerController"
        const val BRIGHTNESS = "$PKG.panel.main.brightness.BrightnessSliderController"
        const val VOLUME = "$PKG.panel.main.volume.VolumeSliderController"
        const val DEVICE = "$PKG.panel.main.devicecenter.entry.DeviceCenterEntryController"
        const val DIMENS = "$PKG.R\$dimen"
        const val RV = "androidx.recyclerview.widget.RecyclerView"
        const val GRID = "androidx.recyclerview.widget.GridLayoutManager"
        const val LINEAR = "androidx.recyclerview.widget.LinearLayoutManager"
        const val COLUMNS = ControlCenterLayout.COLUMNS
        const val INVALID_OFFSET = Int.MIN_VALUE
        const val ANIMATOR_RESTORE_MS = 400L

        /** Elements the editor lifts; tiles keep their own draggable flag. */
        val FIXED = setOf(ControlCenterLayout.CARDS, ControlCenterLayout.MEDIA, ControlCenterLayout.BRIGHTNESS,
            ControlCenterLayout.VOLUME, ControlCenterLayout.DEVICE)
    }

    /** Plugin members resolved once per class loader. */
    private class Host(
        val adapter: Class<*>,
        val layoutManager: Field,
        val contentMap: Field,
        val recyclerView: Field,
        val tileController: Field,
        val adapterMode: Field?,
        val addedTiles: Method,
        val record: Class<*>,
        val recordSpec: Method,
        /** Content controller class → [ControlCenterLayout] kind. */
        val kinds: List<Pair<Class<*>, String>>,
        val changeSpreadRows: Method?,
        val lm: LayoutAccess,
    )

    /** androidx members of the plugin's own RecyclerView copy. */
    private class LayoutAccess(
        val grid: Class<*>,
        val spanCount: Method,
        val spanLookup: Method,
        val lookupSpan: Method,
        val borders: Method,
        val childCount: Method,
        val childAt: Method,
        val position: Method,
        val scrap: Method,
        val addView: Method,
        val decorations: Method,
        val layoutChild: Method,
        val offsetVertical: Method,
        val width: Method,
        val height: Method,
        val padding: List<Method>,
        val viewFor: Method,
        val itemCount: Method,
        val isMeasuring: Method,
        val pendingPosition: Field,
        val pendingOffset: Field,
        val requestLayout: Method,
    )

    /** One adapter's placement, rebuilt when its content map or the layout revision changes. */
    private class Plan(
        val map: Any,
        val revision: Int,
        val entries: List<Entry>,
        val boxes: List<Box>,
        val visual: IntArray,
        val visualIndex: IntArray,
        val cells: List<Cell>,
        val order: List<String>,
    )

    /** Layout state of one panel layout manager. */
    private class Panel(val adapter: Any) {
        var plan: Plan? = null
        var offset = 0
        var content = 0
        var owned = false
        var logged: Plan? = null
    }

    private var host: Host? by generationState { null }
    @Volatile private var retired = false
    @Volatile private var revision = 0

    private val mainHandler = generationMainHandler()
    private val editor = ControlCenterEditorAccess { it.toClassOrNull() }

    /** Layout manager → panel. Main thread only. */
    private val panels = generationMainResource(WeakHashMap<Any, Panel>()) { it.clear() }

    /** Span lookup → its layout manager, for the spread-row answer. Main thread only. */
    private val lookups = generationMainResource(WeakHashMap<Any, Any>()) { it.clear() }

    /** Order of the drag in flight; written in onStopDrag. */
    @Volatile private var pendingOrder: List<String>? = null

    /** Order written this session, until the settings snapshot carries it. */
    @Volatile private var committedOrder: String? = null

    /** Bumped by every consumed move, so a stale animator restore does not fire. */
    @Volatile private var dragGeneration = 0

    private val dimenIds = HashMap<String, Int>()
    private var loggedMeasure = false

    init {
        hostRecovery(HostRecoveryPhase.ADAPTER_POLICY) { scope ->
            val adapterClass = host?.adapter ?: return@hostRecovery
            // Panel RecyclerViews survive module upgrades in the plugin window.
            scope.views.forEach { view ->
                val getter = HostAccess.publicMethod(view.javaClass, "getAdapter", accessible = false) ?: return@forEach
                val adapter = HookFailurePolicy.open(TAG, "recover adapter", null) { getter.invoke(view) } ?: return@forEach
                if (adapterClass.isInstance(adapter)) HostAccess.onMain { register(adapter, "recovery") }
            }
            refreshSettings()
        }
    }

    override fun onHook() {
        retired = false
        val resolved = resolveHost() ?: return
        host = resolved
        installRegistration(resolved)
        installLayoutHooks(resolved)
        installSpreadRowHook(resolved)
        installEditVisibilityHooks(resolved)
        installDraggableHook(resolved)
        installEditTouchHooks(resolved)
        installMoveHooks(resolved)
        DebugLog.d(TAG, "hooks installed kinds=${resolved.kinds.size} spread=${resolved.changeSpreadRows != null}")
    }

    // ─── Settings ─────────────────────────────────────────────────────────────

    private fun engineOn(): Boolean = !retired && (settingEdit || settingResize)

    private fun storedOrder(): List<String> {
        if (!settingEdit) return emptyList()
        pendingOrder?.let { return it }
        committedOrder?.let { return ControlCenterLayout.parseOrder(it) }
        return ControlCenterLayout.parseOrder(settingOrder, settingLegacyCards)
    }

    private fun sliderSize(raw: String): Size? = if (settingResize) ControlCenterSizes.resolve(Element.SLIDER, raw) else null

    /** Relays out every known panel; stock takes back over when the engine is off. */
    fun refreshSettings() {
        if (retired) return
        // The snapshot now carries what this session wrote.
        committedOrder = null
        ++revision
        mainHandler.removeCallbacks(applyPass)
        mainHandler.post(applyPass)
    }

    private val applyPass = Runnable {
        if (!retired) {
            val count = panels.values.toList().count { relayout(it) }
            DebugLog.i(TAG, "settings applied engine=${engineOn()} edit=$settingEdit panels=$count")
        }
    }

    // ─── Host contract ────────────────────────────────────────────────────────

    private fun resolveHost(): Host? {
        val adapter = ADAPTER.toClassOrNull()
        val record = RECORD.toClassOrNull()
        val tiles = TILES.toClassOrNull()
        val grid = GRID.toClassOrNull()
        val linear = LINEAR.toClassOrNull()
        val rv = RV.toClassOrNull()
        val lmBase = "$RV\$LayoutManager".toClassOrNull()
        val recycler = "$RV\$Recycler".toClassOrNull()
        val state = "$RV\$State".toClassOrNull()
        val lookup = "$GRID\$SpanSizeLookup".toClassOrNull()
        if (adapter == null || record == null || tiles == null || grid == null || linear == null || rv == null ||
            lmBase == null || recycler == null || state == null || lookup == null) {
            DebugLog.hookSkipped(TAG, "panel classes", "adapter=${adapter != null} record=${record != null} " +
                "tiles=${tiles != null} grid=${grid != null} rv=${rv != null} lm=${lmBase != null}")
            return null
        }
        fun instanceField(type: Class<*>) = HostSelect.field(adapter) {
            where("${type.simpleName} instance field") { !Modifier.isStatic(it.modifiers) && it.type == type }
        }
        val layoutManager = instanceField(grid)
        val contentMap = instanceField(java.util.LinkedHashMap::class.java)
        val recyclerView = instanceField(rv)
        val tileController = instanceField(tiles)
        val addedTiles = HostSelect.method(tiles) { name("getAddedTiles"); paramCount(0) }
        val recordSpec = HostSelect.method(record) { name("getSpec"); paramCount(0); returns(String::class.java) }
        val access = runCatching {
            val int = Int::class.javaPrimitiveType!!
            LayoutAccess(
                grid = grid,
                spanCount = grid.getMethod("getSpanCount"),
                spanLookup = grid.getMethod("getSpanSizeLookup"),
                lookupSpan = lookup.getMethod("getSpanSize", int),
                borders = grid.getMethod("calculateItemBorders", IntArray::class.java, int, int),
                childCount = lmBase.getMethod("getChildCount"),
                childAt = lmBase.getMethod("getChildAt", int),
                position = lmBase.getMethod("getPosition", View::class.java),
                scrap = lmBase.getMethod("detachAndScrapAttachedViews", recycler),
                addView = lmBase.getMethod("addView", View::class.java),
                decorations = lmBase.getMethod("calculateItemDecorationsForChild", View::class.java, Rect::class.java),
                layoutChild = lmBase.getMethod("layoutDecoratedWithMargins", View::class.java, int, int, int, int),
                offsetVertical = lmBase.getMethod("offsetChildrenVertical", int),
                width = lmBase.getMethod("getWidth"),
                height = lmBase.getMethod("getHeight"),
                padding = listOf("getPaddingLeft", "getPaddingTop", "getPaddingRight", "getPaddingBottom").map { lmBase.getMethod(it) },
                viewFor = recycler.getMethod("getViewForPosition", int),
                itemCount = state.getMethod("getItemCount"),
                isMeasuring = state.getMethod("isMeasuring"),
                pendingPosition = linear.getDeclaredField("mPendingScrollPosition").apply { isAccessible = true },
                pendingOffset = linear.getDeclaredField("mPendingScrollPositionOffset").apply { isAccessible = true },
                requestLayout = lmBase.getMethod("requestLayout"),
            )
        }.onFailure { DebugLog.hookSkipped(TAG, "layout manager members", it.toString()) }.getOrNull()
        if (layoutManager == null || contentMap == null || recyclerView == null || tileController == null ||
            addedTiles == null || recordSpec == null || access == null) {
            DebugLog.hookSkipped(TAG, "adapter members", "lm=${layoutManager != null} map=${contentMap != null} " +
                "rv=${recyclerView != null} tiles=${tileController != null} added=${addedTiles != null} spec=${recordSpec != null}")
            return null
        }
        val content = "$PKG.panel.main.MainPanelContent".toClassOrNull()
        val kinds = listOf(
            CARDS to ControlCenterLayout.CARDS, TILES to ControlCenterLayout.TILES, MEDIA to ControlCenterLayout.MEDIA,
            BRIGHTNESS to ControlCenterLayout.BRIGHTNESS, VOLUME to ControlCenterLayout.VOLUME, DEVICE to ControlCenterLayout.DEVICE,
        ).mapNotNull { (name, kind) ->
            name.toClassOrNull()?.takeIf { content?.isAssignableFrom(it) == true }?.let { it to kind }
        }
        return Host(
            adapter = adapter,
            layoutManager = layoutManager,
            contentMap = contentMap,
            recyclerView = recyclerView,
            tileController = tileController,
            adapterMode = editor.findField(adapter, "mode"),
            addedTiles = addedTiles,
            record = record,
            recordSpec = recordSpec,
            kinds = kinds,
            changeSpreadRows = HostSelect.method(adapter) { name("changeSpreadRows"); paramCount(0) },
            lm = access,
        )
    }

    private fun kindOf(host: Host, content: Any?): String? =
        content?.let { c -> host.kinds.firstOrNull { it.first.isInstance(c) }?.second }

    // ─── Panel registry ───────────────────────────────────────────────────────

    private fun register(adapter: Any, source: String): Panel? {
        val host = host ?: return null
        val lm = host.layoutManager.get(adapter) ?: return null
        panels[lm]?.let { return it }
        val panel = Panel(adapter)
        panels[lm] = panel
        DebugLog.d(TAG, "panel registered via $source adapter=${System.identityHashCode(adapter)}")
        host.lm.spanLookup.invoke(lm)?.let { lookups[it] = lm }
        return panel
    }

    private fun installRegistration(host: Host) {
        // Every refresh of the panel goes through notifyChanged; registering there covers panels
        // created after this generation.
        HostSelect.method(host.adapter) {
            name("notifyChanged"); paramCount(2)
            where("boolean params") { it.parameterTypes.all { p -> p == Boolean::class.javaPrimitiveType } }
        }?.hook {
            before { param -> HookFailurePolicy.open(TAG, "register", Unit) { register(param.thisObject, "notifyChanged") } }
            after { param -> HookFailurePolicy.open(TAG, "mode sweep", Unit) { sweepModeChange(host, param.thisObject) } }
        } ?: DebugLog.hookSkipped(TAG, "MainPanelAdapter#notifyChanged", "not found")
    }

    /** The panel a layout manager callback belongs to, when this hooker lays it out. */
    private fun active(lm: Any?): Panel? {
        if (lm == null || !engineOn()) return null
        val panel = panels[lm] ?: return null
        val host = host ?: return null
        return panel.takeIf { host.lm.spanCount.invoke(lm) == COLUMNS }
    }

    private fun relayout(panel: Panel): Boolean {
        val host = host ?: return false
        val lm = host.layoutManager.get(panel.adapter) ?: return false
        panel.plan = null
        if (!engineOn()) panel.owned = false
        host.lm.requestLayout.invoke(lm)
        host.changeSpreadRows?.invoke(panel.adapter)
        return true
    }

    // ─── Plan ─────────────────────────────────────────────────────────────────

    private fun planFor(host: Host, panel: Panel, lm: Any): Plan? {
        val map = host.contentMap.get(panel.adapter) as? Map<*, *> ?: return null
        panel.plan?.let { if (it.map === map && it.revision == revision) return it }
        val added = (host.tileController.get(panel.adapter)?.let { host.addedTiles.invoke(it) } as? Collection<*>)
            ?.let { java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>()).apply { addAll(it.filterNotNull()) } }
            .orEmpty()
        val entries = ArrayList<Entry>()
        val kinds = ArrayList<String?>()
        map.forEach { (content, items) ->
            val kind = kindOf(host, content)
            (items as? List<*>).orEmpty().forEach { item ->
                val spec = item?.takeIf { host.record.isInstance(it) }?.let { host.recordSpec.invoke(it) as? String }
                val token = when (kind) {
                    null -> null
                    ControlCenterLayout.CARDS -> spec?.let(ControlCenterLayout::card)
                    ControlCenterLayout.TILES -> spec?.takeIf { item in added }?.let(ControlCenterLayout::tile)
                    else -> kind
                }
                val group = kind?.takeIf { it == ControlCenterLayout.CARDS || it == ControlCenterLayout.TILES }
                entries += Entry(token, group)
                kinds += kind
            }
        }
        val lookup = host.lm.spanLookup.invoke(lm)
        val boxes = entries.indices.map { p ->
            val cols = ((host.lm.lookupSpan.invoke(lookup, p) as? Int) ?: COLUMNS).coerceIn(1, COLUMNS)
            Box(cols, rowsOf(kinds[p], cols))
        }
        val order = storedOrder()
        val visual = ControlCenterLayout.visualOrder(entries, order)
        val visualIndex = IntArray(entries.size).also { index -> visual.forEachIndexed { i, p -> index[p] = i } }
        val packed = ControlCenterLayout.pack(visual.map { boxes[it] }, COLUMNS)
        val cells = Array(entries.size) { Cell(0, 0) }
        visual.forEachIndexed { i, p -> cells[p] = packed[i] }
        return Plan(map, revision, entries, boxes, visual, visualIndex, cells.toList(), order).also { panel.plan = it }
    }

    /** Grid rows of an element; a size the span does not carry keeps the stock rows. */
    private fun rowsOf(kind: String?, cols: Int): Int {
        fun rows(size: Size?, stock: Size) = size?.takeIf { it.cols == cols }?.rows ?: stock.rows
        return when (kind) {
            ControlCenterLayout.BRIGHTNESS -> rows(sliderSize(settingBrightness), Element.SLIDER.stock)
            ControlCenterLayout.VOLUME -> rows(sliderSize(settingVolume), Element.SLIDER.stock)
            ControlCenterLayout.MEDIA -> rows(
                if (settingResize) ControlCenterSizes.resolve(Element.MEDIA, settingMedia) else null,
                Element.MEDIA.stock,
            )
            else -> 1
        }
    }

    // ─── Layout ───────────────────────────────────────────────────────────────

    private fun installLayoutHooks(host: Host) {
        val grid = host.lm.grid
        val int = Int::class.javaPrimitiveType
        val recycler = "$RV\$Recycler".toClassOrNull()
        val state = "$RV\$State".toClassOrNull()
        HostSelect.method(grid) { name("onLayoutChildren"); params(recycler, state) }?.hook {
            before { param ->
                val panel = active(param.thisObject) ?: return@before
                val done = HookFailurePolicy.open(TAG, "layout", false) {
                    layoutPanel(host, panel, param.thisObject, param.args[0]!!, param.args[1]!!)
                }
                if (done) param.result = null else panel.owned = false
            }
        } ?: DebugLog.hookSkipped(TAG, "GridLayoutManager#onLayoutChildren", "not found")

        HostSelect.method(grid) { name("scrollVerticallyBy"); params(int, recycler, state) }?.hook {
            before { param ->
                val panel = active(param.thisObject)?.takeIf { it.owned } ?: return@before
                param.result = HookFailurePolicy.open(TAG, "scroll", 0) { scrollPanel(host, panel, param.thisObject, param.args[0] as Int) }
            }
        } ?: DebugLog.hookSkipped(TAG, "GridLayoutManager#scrollVerticallyBy", "not found")

        HostSelect.method(grid) { name("supportsPredictiveItemAnimations"); paramCount(0) }?.hook {
            before { param -> if (active(param.thisObject) != null) param.result = false }
        } ?: DebugLog.hookSkipped(TAG, "GridLayoutManager#supportsPredictiveItemAnimations", "not found")

        // Offset and range are overridden by the grid; the extent only by the linear base.
        listOf(grid to "computeVerticalScrollOffset", grid to "computeVerticalScrollRange",
            "$LINEAR".toClassOrNull() to "computeVerticalScrollExtent").forEach { (cls, name) ->
            val method = cls?.let { c -> HostSelect.method(c) { name(name); params(state) } }
            method?.hook {
                before { param ->
                    val panel = active(param.thisObject)?.takeIf { it.owned } ?: return@before
                    param.result = when (name) {
                        "computeVerticalScrollOffset" -> panel.offset
                        "computeVerticalScrollRange" -> panel.content
                        else -> host.lm.height.invoke(param.thisObject) as Int
                    }
                }
            } ?: DebugLog.hookSkipped(TAG, "scroll metric $name", "not found")
        }
    }

    /** Attaches, measures and places every item. Returns false to leave the stock layout. */
    private fun layoutPanel(host: Host, panel: Panel, lm: Any, recycler: Any, state: Any): Boolean {
        val lmAccess = host.lm
        val count = lmAccess.itemCount.invoke(state) as Int
        val plan = planFor(host, panel, lm) ?: return false
        if (plan.entries.size != count) {
            DebugLog.d(TAG, "layout skipped: items=$count planned=${plan.entries.size}")
            return false
        }
        val measuring = lmAccess.isMeasuring.invoke(state) as Boolean
        val (padLeft, padTop, padRight, padBottom) = lmAccess.padding.map { it.invoke(lm) as Int }
        val width = (lmAccess.width.invoke(lm) as Int) - padLeft - padRight
        val viewport = lmAccess.height.invoke(lm) as Int
        if (width <= 0) return false
        val borders = lmAccess.borders.invoke(null, null, COLUMNS, width) as IntArray
        if (!loggedMeasure) {
            loggedMeasure = true
            DebugLog.d(TAG, "first layout width=$width viewport=$viewport measuring=$measuring items=$count")
        }

        lmAccess.scrap.invoke(lm, recycler)
        val insets = Array(count) { Rect() }
        val views = arrayOfNulls<View>(count)
        val natural = IntArray(count)
        for (p in 0 until count) {
            val view = lmAccess.viewFor.invoke(recycler, p) as View
            lmAccess.addView.invoke(lm, view)
            lmAccess.decorations.invoke(lm, view, insets[p])
            views[p] = view
            val lp = view.layoutParams as ViewGroup.MarginLayoutParams
            val cell = plan.cells[p]
            val cols = plan.boxes[p].cols
            val w = borders[cell.col + cols] - borders[cell.col] - insets[p].left - insets[p].right - lp.leftMargin - lp.rightMargin
            val heightSpec = if (lp.height >= 0) View.MeasureSpec.makeMeasureSpec(lp.height, View.MeasureSpec.EXACTLY)
            else View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            view.measure(View.MeasureSpec.makeMeasureSpec(w.coerceAtLeast(0), View.MeasureSpec.EXACTLY), heightSpec)
            natural[p] = view.measuredHeight + insets[p].top + insets[p].bottom + lp.topMargin + lp.bottomMargin
        }

        val visualCells = plan.visual.map { plan.cells[it] }
        val visualBoxes = plan.visual.map { plan.boxes[it] }
        val visualNatural = IntArray(count) { natural[plan.visual[it]] }
        val unit = unitHeight(views.firstOrNull()?.resources)
            .takeIf { it > 0 } ?: plan.visual.indices.filter { visualBoxes[it].rows == 1 }.maxOfOrNull { visualNatural[it] } ?: 0
        val rows = ControlCenterLayout.rowHeights(visualCells, visualBoxes, visualNatural, unit)
        val tops = IntArray(rows.size + 1).also { t -> for (r in rows.indices) t[r + 1] = t[r] + rows[r] }
        panel.content = padTop + tops[rows.size] + padBottom
        if (!measuring) {
            val pending = lmAccess.pendingPosition.getInt(lm)
            if (pending == 0 && lmAccess.pendingOffset.getInt(lm) == INVALID_OFFSET) panel.offset = 0
            panel.offset = panel.offset.coerceIn(0, (panel.content - viewport).coerceAtLeast(0))
        }
        val origin = padTop - panel.offset

        for (p in 0 until count) {
            val view = views[p]!!
            val lp = view.layoutParams as ViewGroup.MarginLayoutParams
            val cell = plan.cells[p]
            val box = plan.boxes[p]
            val left = padLeft + borders[cell.col]
            val right = padLeft + borders[cell.col + box.cols]
            val boxTop = origin + tops[cell.row]
            val boxHeight = tops[(cell.row + box.rows).coerceAtMost(rows.size)] - tops[cell.row]
            // A fixed-height view keeps its height, centered in a taller box; the rest fill it.
            val height = if (lp.height >= 0 && natural[p] < boxHeight) natural[p] else boxHeight
            val top = boxTop + (boxHeight - height) / 2
            val inset = insets[p]
            view.measure(
                View.MeasureSpec.makeMeasureSpec((right - left - inset.left - inset.right - lp.leftMargin - lp.rightMargin).coerceAtLeast(0), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec((height - inset.top - inset.bottom - lp.topMargin - lp.bottomMargin).coerceAtLeast(0), View.MeasureSpec.EXACTLY),
            )
            lmAccess.layoutChild.invoke(lm, view, left, top, right, top + height)
        }
        panel.owned = true
        // One line per plan: layouts also run for every header height change while expanding.
        if (panel.logged !== plan) {
            panel.logged = plan
            DebugLog.d(TAG) {
                "layout items=$count rows=${rows.joinToString(",")} unit=$unit offset=${panel.offset} " +
                    "content=${panel.content} viewport=$viewport order=${plan.order.joinToString(",")} " +
                    plan.visual.joinToString(" ") { p -> "$p@${plan.cells[p].col},${plan.cells[p].row}:${plan.boxes[p].cols}x${plan.boxes[p].rows}/${natural[p]}" }
            }
        }
        return true
    }

    private fun scrollPanel(host: Host, panel: Panel, lm: Any, dy: Int): Int {
        val viewport = host.lm.height.invoke(lm) as Int
        val target = (panel.offset + dy).coerceIn(0, (panel.content - viewport).coerceAtLeast(0))
        val consumed = target - panel.offset
        if (consumed != 0) host.lm.offsetVertical.invoke(lm, -consumed)
        panel.offset = target
        return consumed
    }

    /** One grid row: the 1-row item size plus the universal margin on both sides. */
    private fun unitHeight(res: android.content.res.Resources?): Int {
        res ?: return 0
        val row = dimen(res, "control_center_universal_1_row_size")
        return if (row > 0) row + 2 * dimen(res, "control_center_universal_margin") else 0
    }

    private fun dimen(res: android.content.res.Resources, name: String): Int {
        val id = dimenIds.getOrPut(name) {
            DIMENS.toClassOrNull()?.let { cls -> HostSelect.field(cls) { name(name); static() } }?.getInt(null) ?: 0
        }
        return if (id != 0) res.getDimensionPixelSize(id) else 0
    }

    /** The expand animation staggers holders by `getSpanGroupIndex`; answer the top grid row. */
    private fun installSpreadRowHook(host: Host) {
        val lookup = "$GRID\$SpanSizeLookup".toClassOrNull() ?: return
        val int = Int::class.javaPrimitiveType
        HostSelect.method(lookup) { name("getSpanGroupIndex"); params(int, int) }?.hook {
            before { param ->
                val lm = lookups[param.thisObject] ?: return@before
                val panel = active(lm) ?: return@before
                val position = param.args[0] as Int
                val plan = HookFailurePolicy.open(TAG, "spread row", null) { planFor(host, panel, lm) } ?: return@before
                if (position in plan.cells.indices) param.result = plan.cells[position].row
            }
        } ?: DebugLog.hookSkipped(TAG, "SpanSizeLookup#getSpanGroupIndex", "not found")
    }

    // ─── Editor: visibility, drag gate, touch blocking ────────────────────────

    private fun editing(): Boolean = !retired && settingEdit

    private fun installEditVisibilityHooks(host: Host) {
        val bool = Boolean::class.javaPrimitiveType
        host.kinds.filter { it.second in FIXED }.forEach { (controller, kind) ->
            HostSelect.method(controller) { name("available"); params(bool); returns(bool) }?.hook {
                after { param ->
                    if (param.result != false || !editing()) return@after
                    HookFailurePolicy.open(TAG, "edit visibility", Unit) {
                        if (editor.isEditMode(param.thisObject)) param.result = true
                    }
                }
            } ?: DebugLog.hookSkipped(TAG, "$kind#available", "not found")
        }
    }

    private fun holderMember(holderCls: Class<*>, name: String): Method? =
        HostSelect.method(holderCls) { name(name); paramCount(0) }

    private fun installDraggableHook(host: Host) {
        val holder = ITEM_HOLDER.toClassOrNull() ?: return
        val mode = editor.findField(holder, "mode")
        val owner = holderMember(holder, "getOwner")
        val getter = HostSelect.method(holder) { name("getDraggable"); paramCount(0); returns(Boolean::class.javaPrimitiveType) }
        if (mode == null || owner == null || getter == null) {
            DebugLog.hookSkipped(TAG, "draggable gate", "mode=${mode != null} owner=${owner != null} getter=${getter != null}")
            return
        }
        // QSRecord.updateDraggable() is the only writer and forces cards false; the fixed
        // elements never get a write at all. getDraggable() is the one gate the drag callback reads.
        getter.hook {
            before { param ->
                if (!editing()) return@before
                HookFailurePolicy.open(TAG, "draggable", Unit) {
                    val holderMode = mode.get(param.thisObject)?.toString() ?: return@open
                    if (holderMode.endsWith("NORMAL")) return@open
                    if (kindOf(host, owner.invoke(param.thisObject)) in FIXED) param.result = true
                }
            }
        }
    }

    @Suppress("ClickableViewAccessibility")
    private fun installEditTouchHooks(host: Host) {
        val holderCls = ITEM_HOLDER.toClassOrNull() ?: return
        val mode = editor.findField(holderCls, "mode")
        val owner = holderMember(holderCls, "getOwner")
        val itemView = editor.findField(holderCls, "itemView")
        if (editor.attachedHoldersField == null) editor.attachedHoldersField = editor.findField(host.adapter, "attachedHolders")
        if (editor.endAnimationMethod == null) {
            editor.endAnimationMethod = VIEW_HOLDER_BASE.toClassOrNull()?.let { HostSelect.method(it) { name("endAnimation"); paramCount(0) } }
        }
        // Leaving EDIT dispatches payload-only binds, so the payload bind must restore too.
        val bind = HostSelect.method(host.adapter) { name("onBindViewHolder"); params(holderCls, null, null) }
        if (mode == null || owner == null || itemView == null || bind == null) {
            DebugLog.hookSkipped(TAG, "edit touch block", "mode=${mode != null} owner=${owner != null} view=${itemView != null} bind=${bind != null}")
            return
        }
        val blocker = View.OnTouchListener { _, _ -> true }
        bind.hook {
            after { param ->
                HookFailurePolicy.open(TAG, "edit touch block", Unit) {
                    val holder = param.args[0] ?: return@open
                    val view = itemView.get(holder) as? View ?: return@open
                    val holderMode = mode.get(holder)?.toString()
                    val block = editing() && holderMode != null && !holderMode.endsWith("NORMAL") &&
                        kindOf(host, owner.invoke(holder)) in FIXED
                    if (block) {
                        if (!editor.originalTouchListeners.containsKey(view)) {
                            editor.originalTouchListeners[view] = editor.currentTouchListener(view) ?: editor.NULL_TOUCH_LISTENER
                        }
                        view.setOnTouchListener(blocker)
                    } else {
                        editor.originalTouchListeners.remove(view)?.let { view.setOnTouchListener(it as? View.OnTouchListener) }
                    }
                }
            }
        }
    }

    /** After a refresh that returned the panel to NORMAL: host listeners back, no stray transforms. */
    private fun sweepModeChange(host: Host, adapter: Any) {
        if (editor.invokeChain(adapter, "getModeChanged") != true) return
        if (host.adapterMode?.get(adapter)?.toString()?.endsWith("NORMAL") != true) return
        val itemView = editor.findField(ITEM_HOLDER.toClass(), "itemView")
        editor.restoreManagedTouchListeners(adapter, itemView)
        editor.clearResidualTransforms(adapter)
    }

    // ─── Editor: moves ────────────────────────────────────────────────────────

    private fun installMoveHooks(host: Host) {
        val callback = editor.findItemTouchCallback(host.adapter)
        val onMove = callback?.let { HostSelect.method(it) { name("onMove"); paramCount(3) } }
        val callbackAdapter = callback?.let { HostSelect.field(it) { where("adapter field") { f -> f.type == host.adapter } } }
        if (onMove == null || callbackAdapter == null) {
            DebugLog.hookSkipped(TAG, "drag callback", "callback=${callback != null} onMove=${onMove != null}")
            return
        }
        val suppress = editor.resolveAnimatorSuppressor(host.adapter)
        val viewHolder = "$RV\$ViewHolder".toClassOrNull()
        val adapterPosition = viewHolder?.let { HostAccess.publicMethod(it, "getAbsoluteAdapterPosition", accessible = false) }
        onMove.hook {
            before { param ->
                if (!editing() || adapterPosition == null) return@before
                HookFailurePolicy.open(TAG, "move", Unit) {
                    val adapter = callbackAdapter.get(param.thisObject) ?: return@open
                    val from = adapterPosition.invoke(param.args[1]) as Int
                    val to = adapterPosition.invoke(param.args[2]) as Int
                    move(host, adapter, from, to, suppress)?.let { param.result = it }
                }
            }
        }

        // onStopDrag fires on every drag end, before the settle animation.
        val helper = "$ADAPTER\$itemTouchHelper\$1".toClassOrNull()
        val stop = helper?.let { HostSelect.method(it) { name("onStopDrag"); paramCount(1) } }
        val helperAdapter = helper?.let { HostSelect.field(it) { where("adapter field") { f -> f.type == host.adapter } } }
        if (stop == null || helperAdapter == null) {
            DebugLog.hookSkipped(TAG, "drag end", "helper=${helper != null} stop=${stop != null}")
            return
        }
        stop.hook {
            after { param ->
                HookFailurePolicy.open(TAG, "commit", Unit) {
                    commit(host, helperAdapter.get(param.thisObject) ?: return@open, suppress)
                }
            }
        }
    }

    /** Null lets the host's callback run; a value answers onMove. */
    private fun move(host: Host, adapter: Any, from: Int, to: Int, suppress: ((Any, Boolean) -> Unit)?): Boolean? {
        val lm = host.layoutManager.get(adapter) ?: return null
        val panel = active(lm) ?: return null
        val plan = planFor(host, panel, lm) ?: return null
        if (from !in plan.entries.indices || to !in plan.entries.indices) return null
        val source = plan.entries[from].token ?: return null
        val target = plan.entries[to].token
            // Chrome or the tile pool: the host decides for tiles; other elements stay put.
            ?: return if (ControlCenterLayout.isTile(source)) null else false
        val order = ControlCenterLayout.effectiveOrder(plan.entries, plan.order)
        val grid = plan.visual.asList().mapNotNull { p ->
            plan.entries[p].takeIf { it.group == ControlCenterLayout.TILES }?.token?.takeIf { it !in order }
        }
        val result = ControlCenterLayout.move(order, grid, source, target, plan.visualIndex[from] < plan.visualIndex[to])
            ?: return null
        pendingOrder = result.order
        ++revision
        ++dragGeneration
        if (!result.thenStock) suppress?.invoke(adapter, true)
        mainHandler.post { if (!retired) relayout(panel) }
        DebugLog.d(TAG, "move $source -> $target stock=${result.thenStock} order=${result.order.joinToString(",")}")
        // The host moves an unpinned tile within its grid; its refresh lays out the new order.
        return if (result.thenStock) null else true
    }

    private fun commit(host: Host, adapter: Any, suppress: ((Any, Boolean) -> Unit)?) {
        val order = pendingOrder ?: return
        val added = (host.tileController.get(adapter)?.let { host.addedTiles.invoke(it) } as? Collection<*>)
            .orEmpty().mapNotNull { (it?.let(host.recordSpec::invoke) as? String)?.let(ControlCenterLayout::tile) }.toSet()
        val value = ControlCenterLayout.writeOrder(ControlCenterLayout.prune(order, added))
        committedOrder = value
        pendingOrder = null
        Preferences.putStringSynchronous(SystemUiSettingsKeys.KEY_CC_MAIN_CONTENT_ORDER, value)
        // The card order now lives in the main order.
        if (settingLegacyCards.isNotEmpty()) Preferences.putStringSynchronous(SystemUiSettingsKeys.KEY_CC_TOP_CARD_ORDER, "")
        Preferences.flush()
        ++revision
        DebugLog.i(TAG, "order saved=$value")
        val lm = host.layoutManager.get(adapter)
        panels[lm]?.let { panel -> mainHandler.post { if (!retired) relayout(panel) } }
        val generation = dragGeneration
        mainHandler.postDelayed({
            if (!retired && dragGeneration == generation) {
                editor.clearResidualTransforms(adapter)
                if (host.adapterMode?.get(adapter)?.toString()?.endsWith("NORMAL") == false) suppress?.invoke(adapter, false)
            }
        }, ANIMATOR_RESTORE_MS)
    }

    // ─── Hot reload ──────────────────────────────────────────────────────────

    override fun saveHotReloadState(): Any = HostAccess.onMain { panels.values.map { it.adapter } }

    override fun restoreHotReloadState(state: Any?) {
        val adapterClass = host?.adapter
        HostAccess.onMain {
            (state as? List<*>)?.filterNotNull()?.filter { adapterClass?.isInstance(it) == true }?.forEach { register(it, "hot reload") }
        }
        refreshSettings()
    }

    override fun onPrepareHotReload() {
        retired = true
        val host = host
        HostAccess.onMain {
            editor.originalTouchListeners.toMap().forEach { (view, listener) ->
                HookFailurePolicy.open(TAG, "retire touch listener", Unit) { view.setOnTouchListener(listener as? View.OnTouchListener) }
            }
            editor.originalTouchListeners.clear()
            pendingOrder = null
            // The stock layout takes the panels back until the next generation registers them.
            panels.values.toList().forEach { panel ->
                HookFailurePolicy.open(TAG, "retire panel", Unit) {
                    editor.clearResidualTransforms(panel.adapter)
                    panel.owned = false
                    host?.layoutManager?.get(panel.adapter)?.let { host.lm.requestLayout.invoke(it) }
                }
            }
        }
    }
}
