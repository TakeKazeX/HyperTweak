package com.takekazex.hypertweak.hook.rules.systemui.controlcenter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams
import android.widget.SeekBar
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.DynamicHooker
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes.Element
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes.Size
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/**
 * Control Center Sizes (控制中心尺寸), OS4 `miui.systemui.plugin` main panel.
 *
 * An item's width is its `MainPanelListItem.getSpanSize()`, clamped by the adapter to
 * `[1, spanCount]`; its height is the item view's own layout height. [ControlCenterLayoutHooker]
 * places the items in two dimensions from these sizes (a stock `GridLayoutManager` would stretch
 * every item of a row to the tallest one). Each element is changed the way its host view can
 * draw it (presets in [ControlCenterSizes]):
 *
 * - big cards: span only. One column also reports the host's own shrink card style
 *   (`QSRecord.getShrinkCardStyle`), which the card view applies on every bind;
 * - brightness/volume: span, plus the item size the host fixes in
 *   `ToggleSliderViewHolder.updateSize()`. The inner `VerticalSeekBar` is rotated 270°, so it
 *   follows the item's laid-out size with width and height swapped;
 * - media: 4×1 switches `getType()` to the host's own wide layout type; 4×2 widens the square
 *   layout to the full row;
 * - device center: span only (its height is the host's mode animation);
 * - chosen quick switches: `QSRecord.getType()` returns a module-private item type that
 *   `QSListController.createViewHolder` answers with the same card view/holder pair
 *   `QSCardsController` builds for real cards.
 *
 * Settings apply live: [refreshSettings] reparses the committed snapshot and calls
 * `notifyDataSetChanged()` on every panel adapter seen, which invalidates the span caches and
 * rebinds every holder. Holders whose size the host resets (configuration changes) are restamped
 * after the host's `updateSize()`. "Follow system" and disable restore the host size through the
 * same `updateSize()`. Attached ONLY from `SystemUIPluginHooker` with the plugin class loader.
 */
class ControlCenterCardResizeHooker : DynamicHooker() {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingEnabled by hookSetting(false) { Preferences.getBoolean(SystemUiSettingsKeys.KEY_CC_RESIZE_ENABLED, false) }
    private val settingCardSizes by hookSetting("") { Preferences.getString(SystemUiSettingsKeys.KEY_CC_CARD_SIZES, "") }
    private val settingTileCardSpecs by hookSetting("") { Preferences.getString(SystemUiSettingsKeys.KEY_CC_TILE_CARD_SPECS, "") }
    private val settingMedia by hookSetting("") { Preferences.getString(SystemUiSettingsKeys.KEY_CC_SIZE_MEDIA, "") }
    private val settingBrightness by hookSetting("") { Preferences.getString(SystemUiSettingsKeys.KEY_CC_SIZE_BRIGHTNESS, "") }
    private val settingVolume by hookSetting("") { Preferences.getString(SystemUiSettingsKeys.KEY_CC_SIZE_VOLUME, "") }
    private val settingDevice by hookSetting("") { Preferences.getString(SystemUiSettingsKeys.KEY_CC_SIZE_DEVICE, "") }

    private companion object {
        const val TAG = "ControlCenterResize"
        const val PKG = "miui.systemui.controlcenter"
        const val LIST_ITEM = "$PKG.panel.main.recyclerview.MainPanelListItem"
        const val ADAPTER = "$PKG.panel.main.recyclerview.MainPanelAdapter"
        const val ITEM_HOLDER = "$PKG.panel.main.recyclerview.MainPanelItemViewHolder"
        const val SLIDER_HOLDER = "$PKG.panel.main.recyclerview.ToggleSliderViewHolder"
        const val VIEW_HOLDER = "androidx.recyclerview.widget.RecyclerView\$ViewHolder"
        const val RECORD = "$PKG.panel.main.qs.QSRecord"
        const val LIST_CONTROLLER = "$PKG.panel.main.qs.QSListController"
        const val CARD_HOLDER = "$PKG.panel.main.qs.QSCardViewHolder"
        const val BRIGHTNESS = "$PKG.panel.main.brightness.BrightnessSliderController"
        const val VOLUME = "$PKG.panel.main.volume.VolumeSliderController"
        const val MEDIA = "$PKG.panel.main.media.MediaPlayerController"
        const val MEDIA_HOLDER = "$MEDIA\$MediaPlayerViewHolder"
        const val DEVICE = "$PKG.panel.main.devicecenter.entry.DeviceCenterEntryController"
        const val CARD_BINDING = "$PKG.databinding.QsCardItemViewBinding"
        const val CARD_ICON = "$PKG.qs.tileview.QSCardItemIconView"
        const val ITEM_VIEW = "$PKG.qs.tileview.QSItemView"
        const val DIMENS = "$PKG.R\$dimen"

        /**
         * Module-private adapter item type for quick switches drawn as cards. Outside every stock
         * type, so `QSListController.createViewHolder` would return null for it and RecyclerView
         * keeps these holders in their own recycle pool.
         */
        const val TYPE_TILE_AS_CARD = 4242
    }

    /** Parsed committed settings; null while the feature is off. */
    private class Config(
        val cards: Map<String, Size>,
        val tileCards: Set<String>,
        val brightness: Size?,
        val volume: Size?,
        val media: Size?,
        val device: Size?,
    )

    /** Host members resolved once per plugin class loader. */
    private class Host(
        val itemView: Field,
        val holderItem: Field,
        val recordSpec: Method,
        val recordIsCard: Method,
        val record: Class<*>,
        val brightness: Class<*>?,
        val volume: Class<*>?,
        val media: Class<*>?,
        val sliderHolder: Class<*>?,
        val sliderUpdateSize: Method?,
        val sliderSeekBar: Method?,
        val mediaHolder: Class<*>?,
        val mediaUpdateSize: Method?,
        val mediaWideType: Int?,
        val notifyDataSetChanged: Method,
        val adapter: Class<*>,
        val sliderBinding: Method?,
    )

    /** Item size this hook last wrote onto a host view, so host resets can be undone. */
    private class Stamp(val width: Int, val height: Int)

    @Volatile private var config: Config? = null
    @Volatile private var retiring = false
    private var host: Host? by generationState { null }

    private val mainHandler = generationMainHandler()

    /** Panel adapters seen in this generation → the settings revision last applied to them. */
    private val adapters = generationMainResource(WeakHashMap<Any, Int>()) { it.clear() }

    /** Item views carrying a size from this hook. Main thread only. */
    private val stamps = generationMainResource(WeakHashMap<View, Stamp>()) { it.clear() }
    private val sliders = instanceTracker()

    /** Slider item views → listener keeping the rotated seek bar at the item size. */
    private val sliderListeners = generationMainResource(WeakHashMap<View, View.OnLayoutChangeListener>()) { map ->
        map.forEach { (view, listener) -> view.removeOnLayoutChangeListener(listener) }
        map.clear()
    }

    @Volatile private var revision = 0

    init {
        hostRecovery(HostRecoveryPhase.ADAPTER_POLICY) { scope ->
            val resolved = host ?: return@hostRecovery
            val adapterClass = resolved.adapter
            // Panel RecyclerViews survive module upgrades in the plugin window; adopt the ones
            // whose adapter belongs to this plugin loader.
            scope.views.forEach { view ->
                val getter = HostAccess.publicMethod(view.javaClass, "getAdapter", accessible = false) ?: return@forEach
                val adapter = runCatching { getter.invoke(view) }.getOrNull() ?: return@forEach
                if (adapterClass.isInstance(adapter)) HostAccess.onMain {
                    adapters.putIfAbsent(adapter, 0)
                    val panel = view as? android.view.ViewGroup ?: return@onMain
                    val childHolder = HostAccess.method(panel, "getChildViewHolder", View::class.java) ?: return@onMain
                    HookFailurePolicy.open(TAG, "recover sliders", Unit) {
                        for (i in 0 until panel.childCount) {
                            val holder = childHolder.invoke(panel, panel.getChildAt(i)) ?: continue
                            if (resolved.sliderHolder?.isInstance(holder) == true) applySize(resolved, holder)
                        }
                    }
                }
            }
            refreshSettings()
        }
    }

    override fun onHook() {
        retiring = false
        config = buildConfig()
        val resolved = resolveHost() ?: return
        host = resolved
        installSpanHooks(resolved)
        installRecordHooks(resolved)
        installHorizontalSliderHooks()
        installTileCardHolderHook()
        installBindHooks(resolved)
        installHostSizeHooks(resolved)
        DebugLog.d(TAG, "hooks installed mediaWide=${resolved.mediaWideType != null} " +
            "slider=${resolved.sliderUpdateSize != null} media=${resolved.mediaUpdateSize != null}")
    }

    // ─── Settings ─────────────────────────────────────────────────────────────

    private fun buildConfig(): Config? {
        if (!settingEnabled) return null
        return Config(
            cards = ControlCenterSizes.parseCardSizes(settingCardSizes),
            tileCards = ControlCenterSizes.parseSpecs(settingTileCardSpecs),
            brightness = ControlCenterSizes.resolve(Element.SLIDER, settingBrightness),
            volume = ControlCenterSizes.resolve(Element.SLIDER, settingVolume),
            media = ControlCenterSizes.resolve(Element.MEDIA, settingMedia),
            device = ControlCenterSizes.resolve(Element.DEVICE, settingDevice),
        )
    }

    private fun live(): Config? = if (retiring) null else config

    /**
     * Accepted-snapshot refresh: reparses the settings and rebinds every panel adapter seen in
     * this generation. Adapters first seen later catch up on their next panel open.
     */
    fun refreshSettings() {
        if (retiring) return
        config = buildConfig()
        ++revision
        // Hot reload restores state, recovers hosts and applies settings back to back; one
        // pending pass serves them all.
        mainHandler.removeCallbacks(applyPass)
        mainHandler.post(applyPass)
    }

    private val applyPass = Runnable {
        if (!retiring) {
            host?.let { resolved ->
                sliders.snapshot().forEach { holder ->
                    HookFailurePolicy.open(TAG, "refresh slider", Unit) { applySize(resolved, holder) }
                }
            }
            val target = revision
            val refreshed = adapters.keys.toList().count { adapter -> refreshAdapter(adapter, target) }
            // Holders rebind on the next layout; the stamp lines that follow show the result.
            DebugLog.i(TAG, "settings applied enabled=${config != null} adapters=$refreshed")
            config?.takeIf { cfg -> cfg.cards.values.any { it.cols == 1 } }?.let {
                DebugLog.d(TAG, "one-column cards: host compact style=${newCardStyle()}")
            }
        }
    }

    /** Invalidates the adapter's span caches and rebinds its holders. Main thread only. */
    private fun refreshAdapter(adapter: Any, target: Int): Boolean {
        val notify = host?.notifyDataSetChanged ?: return false
        adapters[adapter] = target
        return HookFailurePolicy.open(TAG, "adapter refresh", false) {
            notify.invoke(adapter)
            true
        }
    }

    // ─── Host contract ────────────────────────────────────────────────────────

    private fun resolveHost(): Host? {
        val listItem = LIST_ITEM.toClassOrNull()
        val adapter = ADAPTER.toClassOrNull()
        val itemHolder = ITEM_HOLDER.toClassOrNull()
        val viewHolder = VIEW_HOLDER.toClassOrNull()
        val record = RECORD.toClassOrNull()
        if (listItem == null || adapter == null || itemHolder == null || viewHolder == null || record == null) {
            DebugLog.hookSkipped(TAG, "main panel contract",
                "listItem=${listItem != null} adapter=${adapter != null} holder=${itemHolder != null} " +
                    "viewHolder=${viewHolder != null} record=${record != null}")
            return null
        }
        val itemView = runCatching { HostAccess.requirePublicField(viewHolder, "itemView", accessible = false) }
            .getOrNull()?.takeIf { it.type == View::class.java }
        // MainPanelItemViewHolder keeps exactly one MainPanelListItem: the bound item.
        val holderItem = HostSelect.field(itemHolder) {
            where("MainPanelListItem instance field") { !Modifier.isStatic(it.modifiers) && it.type == listItem }
        }
        val spec = HostSelect.method(record) { name("getSpec"); paramCount(0); returns(String::class.java) }
        val isCard = HostSelect.method(record) { name("isCard"); paramCount(0); returns(Boolean::class.javaPrimitiveType) }
        val notify = runCatching { adapter.getMethod("notifyDataSetChanged") }.getOrNull()
        if (itemView == null || holderItem == null || spec == null || isCard == null || notify == null) {
            DebugLog.hookSkipped(TAG, "main panel members",
                "itemView=${itemView != null} item=${holderItem != null} spec=${spec != null} " +
                    "isCard=${isCard != null} notify=${notify != null}")
            return null
        }
        if (!listItem.isAssignableFrom(record)) {
            DebugLog.hookSkipped(TAG, RECORD, "not a MainPanelListItem")
            return null
        }
        fun item(name: String): Class<*>? = name.toClassOrNull()?.takeIf { listItem.isAssignableFrom(it) }
            ?: null.also { DebugLog.hookSkipped(TAG, name, "missing or not a MainPanelListItem") }

        val sliderHolder = SLIDER_HOLDER.toClassOrNull()?.takeIf { itemHolder.isAssignableFrom(it) }
        val sliderUpdateSize = sliderHolder?.let { cls ->
            HostSelect.method(cls) { name("updateSize"); paramCount(0); returns(Void.TYPE) }
        }
        val sliderSeekBar = sliderHolder?.let { cls ->
            HostSelect.method(cls) {
                name("getSlider"); paramCount(0)
                where("returns SeekBar") { SeekBar::class.java.isAssignableFrom(it.returnType) }
            }
        }
        val mediaHolder = MEDIA_HOLDER.toClassOrNull()?.takeIf { itemHolder.isAssignableFrom(it) }
        val mediaUpdateSize = mediaHolder?.let { cls ->
            HostSelect.method(cls) { name("updateSize"); paramCount(0); returns(Void.TYPE) }
        }
        val media = item(MEDIA)
        val mediaWideType = media?.let { cls ->
            runCatching {
                cls.getDeclaredField("TYPE_MEDIA_WIDE").takeIf { Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
                    ?.getInt(null)
            }.getOrNull()
        }
        return Host(
            itemView = itemView,
            holderItem = holderItem,
            recordSpec = spec,
            recordIsCard = isCard,
            record = record,
            brightness = item(BRIGHTNESS),
            volume = item(VOLUME),
            media = media,
            sliderHolder = sliderHolder,
            sliderUpdateSize = sliderUpdateSize,
            sliderSeekBar = sliderSeekBar,
            mediaHolder = mediaHolder,
            mediaUpdateSize = mediaUpdateSize,
            mediaWideType = mediaWideType,
            notifyDataSetChanged = notify,
            adapter = adapter,
            sliderBinding = sliderHolder?.let { cls -> HostSelect.method(cls) { name("getBinding"); paramCount(0) } },
        )
    }

    private fun spanGetter(cls: Class<*>): Method? =
        HostSelect.method(cls) { name("getSpanSize"); paramCount(0); returns(Int::class.javaPrimitiveType) }

    private fun typeGetter(cls: Class<*>): Method? =
        HostSelect.method(cls) { name("getType"); paramCount(0); returns(Int::class.javaPrimitiveType) }

    // ─── Spans and item types ────────────────────────────────────────────────

    private fun installSpanHooks(host: Host) {
        fun hookSpan(cls: Class<*>?, label: String, size: (Config) -> Size?) {
            val getter = cls?.let(::spanGetter) ?: run {
                DebugLog.hookSkipped(TAG, "$label#getSpanSize", "not found")
                return
            }
            getter.hook {
                before { param ->
                    val cfg = live() ?: return@before
                    size(cfg)?.let { param.result = it.cols }
                }
            }
        }
        hookSpan(host.brightness, "brightness") { it.brightness }
        hookSpan(host.volume, "volume") { it.volume }
        // Without the host's wide layout a 4×1 span would leave the square player stranded.
        hookSpan(host.media, "media") { cfg -> cfg.media?.takeUnless { it == WIDE_MEDIA && host.mediaWideType == null } }
        hookSpan(DEVICE.toClassOrNull(), "device") { it.device }

        val mediaType = host.media?.let(::typeGetter)
        val wide = host.mediaWideType
        if (mediaType != null && wide != null) {
            mediaType.hook {
                before { param ->
                    if (live()?.media == WIDE_MEDIA) param.result = wide
                }
            }
        } else {
            DebugLog.hookSkipped(TAG, "media wide layout", "type=${mediaType != null} wide=${wide != null}")
        }
    }

    /** Card spans, the one-column shrink style and quick switches drawn as cards. */
    private fun installRecordHooks(host: Host) {
        fun cardSize(cfg: Config, record: Any): Size? {
            if (host.recordIsCard.invoke(record) != true) return null
            val spec = (host.recordSpec.invoke(record) as? String)?.lowercase() ?: return null
            return cfg.cards[spec]
        }
        fun tileAsCard(cfg: Config, record: Any): Boolean {
            if (cfg.tileCards.isEmpty() || host.recordIsCard.invoke(record) == true) return false
            val spec = (host.recordSpec.invoke(record) as? String)?.lowercase() ?: return false
            return spec in cfg.tileCards
        }
        spanGetter(host.record)?.hook {
            before { param ->
                val cfg = live() ?: return@before
                HookFailurePolicy.open(TAG, "record span", Unit) {
                    val size = cardSize(cfg, param.thisObject)
                    when {
                        size != null -> param.result = size.cols
                        tileAsCard(cfg, param.thisObject) -> param.result = Element.CARD.stock.cols
                    }
                }
            }
        } ?: DebugLog.hookSkipped(TAG, "QSRecord#getSpanSize", "not found")

        HostSelect.method(host.record) { name("getShrinkCardStyle"); paramCount(0); returns(Boolean::class.javaPrimitiveType) }?.hook {
            before { param ->
                val cfg = live() ?: return@before
                HookFailurePolicy.open(TAG, "card shrink style", Unit) {
                    cardSize(cfg, param.thisObject)?.let { param.result = it.cols == 1 }
                }
            }
        } ?: DebugLog.hookSkipped(TAG, "QSRecord#getShrinkCardStyle", "not found")

        typeGetter(host.record)?.hook {
            before { param ->
                val cfg = live() ?: return@before
                HookFailurePolicy.open(TAG, "tile card type", Unit) {
                    if (tileAsCard(cfg, param.thisObject)) param.result = TYPE_TILE_AS_CARD
                }
            }
        } ?: DebugLog.hookSkipped(TAG, "QSRecord#getType", "not found")
    }

    /**
     * Answers [TYPE_TILE_AS_CARD] in `QSListController.createViewHolder` with the pair
     * `QSCardsController.createViewHolder` builds: `QsCardItemViewBinding.inflate(..., false)`,
     * `root.init(QSCardItemIconView(context, sysUIContext, null))`, `QSCardViewHolder(root)`.
     * It answers whether or not the feature is on: the adapter may still ask for a type it saw
     * before a disable, and an unanswered type throws in the host. If the card cannot be built,
     * the host's own small tile is built instead.
     */
    private fun installTileCardHolderHook() {
        val controller = LIST_CONTROLLER.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, LIST_CONTROLLER, "not found")
            return
        }
        val create = HostSelect.method(controller) {
            name("createViewHolder"); params(ViewGroup::class.java, Int::class.javaPrimitiveType)
        }
        val cardHolder = CARD_HOLDER.toClassOrNull()
        val onTextMode = cardHolder?.let { cls -> HostSelect.method(cls) { name("onTextModeChanged"); paramCount(2) } }
        val textModeType = onTextMode?.parameterTypes?.firstOrNull()
        val textMode = textModeType?.let { type ->
            HostSelect.field(controller) { where("TextMode field") { !Modifier.isStatic(it.modifiers) && it.type == type } }
        }
        val sysUiContext = HostSelect.field(controller) { name("sysUIContext") }
        if (create == null || cardHolder == null) {
            DebugLog.hookSkipped(TAG, "tile card holder", "create=${create != null} holder=${cardHolder != null}")
            return
        }
        create.hook {
            before { param ->
                if (param.args[1] != TYPE_TILE_AS_CARD) return@before
                val parent = param.args[0] as? ViewGroup ?: return@before
                val holder = HookFailurePolicy.open(TAG, "build tile card", null) {
                    buildCardHolder(parent, sysUiContext?.get(param.thisObject) as? Context ?: parent.context, cardHolder)
                }
                if (holder != null) param.result = holder else param.args[1] = stockTileType()
            }
        }
        if (onTextMode == null || textMode == null) {
            DebugLog.hookSkipped(TAG, "tile card text mode", "setter=${onTextMode != null} field=${textMode != null}")
            return
        }
        // The list only forwards 无字模式 to its tile holders; converted cards get it here.
        HostSelect.method(controller) { name("onBindViewHolder"); paramCount(2) }?.hook {
            after { param ->
                val holder = param.args[0] ?: return@after
                if (!cardHolder.isInstance(holder)) return@after
                HookFailurePolicy.open(TAG, "tile card text mode bind", Unit) {
                    onTextMode.invoke(holder, textMode.get(param.thisObject) ?: return@open, false)
                }
            }
        }
        HostSelect.method(controller) { name("applyPayload"); paramCount(3) }?.hook {
            after { param ->
                val holder = param.args[0] ?: return@after
                val payload = param.args[2] ?: return@after
                if (!cardHolder.isInstance(holder) || !textModeType.isInstance(payload)) return@after
                HookFailurePolicy.open(TAG, "tile card text mode change", Unit) {
                    onTextMode.invoke(holder, textMode.get(param.thisObject) ?: return@open, true)
                }
            }
        }
    }

    /** The host's own tile item type, read from the record class; the stock value otherwise. */
    private fun stockTileType(): Int =
        runCatching { RECORD.toClass().getDeclaredField("ITEM_TYPE_TILE").getInt(null) }.getOrDefault(8453)

    private fun buildCardHolder(parent: ViewGroup, sysUiContext: Context, holderClass: Class<*>): Any {
        val binding = CARD_BINDING.toClass()
        val inflated = HostAccess.requirePublicMethod(binding, "inflate",
            LayoutInflater::class.java, ViewGroup::class.java, Boolean::class.javaPrimitiveType, accessible = false)
            .invoke(null, LayoutInflater.from(parent.context), parent, false)
        val root = HostAccess.requirePublicMethod(binding, "getRoot", accessible = false).invoke(inflated) as View
        val iconClass = CARD_ICON.toClass()
        val icon = iconClass.getConstructor(Context::class.java, Context::class.java, android.util.AttributeSet::class.java)
            .newInstance(root.context, sysUiContext, null)
        HostAccess.requirePublicMethod(root.javaClass, "init", iconClass, accessible = false).invoke(root, icon)
        return holderClass.getConstructor(ITEM_VIEW.toClass()).newInstance(root)
    }

    // ─── Item sizes ──────────────────────────────────────────────────────────

    /**
     * After every full bind (payload binds without a size change reach the host `updateSize`
     * hooks instead): records the adapter and applies or releases the slider/media size.
     */
    private fun installBindHooks(host: Host) {
        val adapter = host.adapter
        val itemHolder = host.holderItem.declaringClass
        HostSelect.method(adapter) { name("onBindViewHolder"); params(itemHolder, Int::class.javaPrimitiveType) }?.hook {
            after { param ->
                val holder = param.args[0] ?: return@after
                HookFailurePolicy.open(TAG, "bind size", Unit) {
                    adapters.putIfAbsent(param.thisObject, revision)
                    applySize(host, holder)
                }
            }
        } ?: DebugLog.hookSkipped(TAG, "MainPanelAdapter#onBindViewHolder", "not found")

        // Opening the panel: an adapter first seen after a settings change catches up once.
        HostSelect.method(adapter) {
            name("changeItemVisible"); paramCount(3)
            where("boolean params") { it.parameterTypes.all { type -> type == Boolean::class.javaPrimitiveType } }
        }?.hook {
            after { param ->
                val self = param.thisObject
                val target = revision
                val applied = adapters[self]
                if (applied == target) return@after
                if (applied == null && live() == null) {
                    adapters[self] = target
                    return@after
                }
                mainHandler.post { if (!retiring) refreshAdapter(self, target) }
            }
        } ?: DebugLog.hookSkipped(TAG, "MainPanelAdapter#changeItemVisible", "not found")
    }

    /** Re-applies a stamped size after the host resets it (configuration changes). */
    private fun installHostSizeHooks(host: Host) {
        listOfNotNull(host.sliderUpdateSize, host.mediaUpdateSize).forEach { method ->
            method.hook {
                after { param ->
                    if (retiring) return@after
                    HookFailurePolicy.open(TAG, "host size reset", Unit) {
                        val view = host.itemView.get(param.thisObject) as? View ?: return@open
                        val stamp = stamps[view] ?: return@open
                        writeSize(view, stamp)
                    }
                }
            }
        }
    }

    private fun applySize(host: Host, holder: Any) {
        val view = host.itemView.get(holder) as? View ?: return
        val item = host.holderItem.get(holder)
        val cfg = live()
        when {
            host.sliderHolder?.isInstance(holder) == true -> {
                val size = when {
                    item == null || cfg == null -> null
                    host.brightness?.isInstance(item) == true -> cfg.brightness
                    host.volume?.isInstance(item) == true -> cfg.volume
                    else -> null
                }
                applySlider(host, holder, view, size)
            }
            host.mediaHolder?.isInstance(holder) == true -> {
                val size = cfg?.media?.takeIf { host.media?.isInstance(item) == true }
                applyMedia(host, holder, view, size)
            }
        }
    }

    private fun applySlider(host: Host, holder: Any, view: View, size: Size?) {
        sliders.add(holder)
        restoreLegacyFill(host, holder, view)
        if (size == null || size == Element.SLIDER.stock) {
            release(host, host.sliderUpdateSize, holder, view)
            return
        }
        val res = view.resources
        val oneRow = dimen(res, "control_center_universal_1_row_size")
        val twoRows = dimen(res, "control_center_universal_2_rows_size")
        if (oneRow <= 0 || twoRows <= 0) return
        val stamp = Stamp(
            width = if (size.cols > 1) LayoutParams.MATCH_PARENT else oneRow,
            height = if (size.rows > 1) twoRows else oneRow,
        )
        noteStamp(view, "slider", size, stamp)
        writeSize(view, stamp)
        val seekBar = host.sliderSeekBar?.invoke(holder) as? SeekBar ?: return
        setHorizontal(host, holder, seekBar, ControlCenterSizes.isHorizontal(size))
        if (sliderListeners[view] == null) {
            val ref = WeakReference(seekBar)
            val listener = View.OnLayoutChangeListener { item, l, t, r, b, _, _, _, _ ->
                val bar = ref.get() ?: return@OnLayoutChangeListener
                if (stamps[item] == null) return@OnLayoutChangeListener
                // Rotated 270° the bar's own width is the item's height; horizontal it is not.
                val horizontal = horizontalBars.containsKey(bar)
                val w = if (horizontal) r - l else b - t
                val h = if (horizontal) b - t else r - l
                val lp = bar.layoutParams ?: return@OnLayoutChangeListener
                if (w > 0 && h > 0 && (lp.width != w || lp.height != h)) {
                    item.post {
                        if (stamps[item] == null) return@post
                        lp.width = w
                        lp.height = h
                        bar.layoutParams = lp
                    }
                }
            }
            view.addOnLayoutChangeListener(listener)
            sliderListeners[view] = listener
        }
    }

    // ─── Horizontal slider ───────────────────────────────────────────────────

    /** Seek bars drawn horizontally (values unused). Main thread only. */
    private val horizontalBars = generationMainResource(WeakHashMap<SeekBar, Boolean>()) { it.clear() }

    /**
     * Fill outline of a horizontal slider: from the start edge to the progress, with the same
     * corner radius the host's vertical outline uses (`min(progressRadius, track radius)`). It
     * keeps what it replaced so the vertical slider can be restored exactly.
     */
    private class HorizontalFill(
        val original: android.view.ViewOutlineProvider?,
        val bar: SeekBar,
        val track: View?,
        val progressRadius: () -> Float,
        val rotation: Float,
        val iconGravity: Int,
        val iconMarginStart: Int,
        val iconMarginBottom: Int,
    ) : android.view.ViewOutlineProvider() {
        override fun getOutline(view: View, outline: android.graphics.Outline) {
            val max = bar.max.takeIf { it > 0 } ?: return
            val fraction = (bar.progress - bar.min).toFloat() / (max - bar.min).coerceAtLeast(1)
            val right = (fraction.coerceIn(0f, 1f) * view.width).toInt()
            val trackRadius = (track?.background as? android.graphics.drawable.GradientDrawable)?.cornerRadius
            val radius = progressRadius().let { r -> if (trackRadius != null) minOf(r, trackRadius) else r }
            outline.setRoundRect(0, 0, right, view.height, radius)
        }
    }

    private fun bindingView(binding: Any, name: String): View? =
        HostAccess.cached(binding.javaClass, "ccResize:$name", Field::class.java) {
            runCatching { binding.javaClass.getField(name) }.getOrNull()?.takeIf { View::class.java.isAssignableFrom(it.type) }
        }?.get(binding) as? View

    // Older class loaders left their outline on the living view. Each wrapper captured
    // this slider and its previous provider, even when an earlier reload had already wrapped it.
    private fun restoreLegacyFill(host: Host, holder: Any, view: View) {
        val binding = host.sliderBinding?.invoke(holder) ?: return
        val progress = bindingView(binding, "progress") ?: return
        var provider = progress.outlineProvider ?: return
        if (provider is HorizontalFill || provider.javaClass.classLoader === holder.javaClass.classLoader) return
        val bar = host.sliderSeekBar?.invoke(holder) as? SeekBar ?: return
        while (provider.javaClass.classLoader !== holder.javaClass.classLoader) {
            val fields = provider.javaClass.declaredFields
            val slider = fields.singleOrNull { it.type == SeekBar::class.java } ?: return
            if (HostAccess.read(provider, slider.name) !== bar) return
            val previous = fields.singleOrNull { it.type == android.view.ViewOutlineProvider::class.java } ?: return
            provider = HostAccess.read(provider, previous.name) as? android.view.ViewOutlineProvider ?: return
        }
        val icon = bindingView(binding, "icon") ?: return
        val lp = icon.layoutParams as? android.widget.FrameLayout.LayoutParams ?: return
        // toggle_slider_item_view.xml supplies these defaults only at inflation.
        bar.rotation = 270f
        progress.outlineProvider = provider
        progress.invalidateOutline()
        lp.gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
        lp.marginStart = 0
        lp.bottomMargin = dimen(view.resources, "toggle_slider_icon_bottom_margin")
        icon.layoutParams = lp
        DebugLog.i(TAG, "restored inherited slider@${System.identityHashCode(bar)} rotation=${bar.rotation}")
    }

    private fun setHorizontal(host: Host, holder: Any, bar: SeekBar, horizontal: Boolean) {
        val binding = host.sliderBinding?.invoke(holder) ?: return
        val progress = bindingView(binding, "progress") ?: return
        val icon = bindingView(binding, "icon")
        val iconLp = icon?.layoutParams as? android.widget.FrameLayout.LayoutParams
        val current = progress.outlineProvider as? HorizontalFill
        if (horizontal == (current != null)) return
        if (horizontal) {
            val radius = HostSelect.method(holder.javaClass, "ccResize:progressRadius") {
                name("getProgressRadius"); paramCount(0); returns(Float::class.javaPrimitiveType)
            }
            val fill = HorizontalFill(
                original = progress.outlineProvider,
                bar = bar,
                track = bindingView(binding, "progressBg"),
                progressRadius = { (radius?.invoke(holder) as? Float) ?: 0f },
                rotation = bar.rotation,
                iconGravity = iconLp?.gravity ?: 0,
                iconMarginStart = iconLp?.marginStart ?: 0,
                iconMarginBottom = iconLp?.bottomMargin ?: 0,
            )
            bar.rotation = 0f
            horizontalBars[bar] = true
            progress.outlineProvider = fill
            if (icon != null && iconLp != null) {
                // The host keeps the icon at the bottom edge; horizontally it sits at the start.
                iconLp.gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                iconLp.marginStart = fill.iconMarginBottom
                iconLp.bottomMargin = 0
                icon.layoutParams = iconLp
            }
        } else {
            val fill = current ?: return
            bar.rotation = fill.rotation
            horizontalBars.remove(bar)
            progress.outlineProvider = fill.original
            if (icon != null && iconLp != null) {
                iconLp.gravity = fill.iconGravity
                iconLp.marginStart = fill.iconMarginStart
                iconLp.bottomMargin = fill.iconMarginBottom
                icon.layoutParams = iconLp
            }
        }
        progress.invalidateOutline()
        DebugLog.d(TAG, "slider@${System.identityHashCode(bar)} horizontal=$horizontal")
    }

    /**
     * The host's overscroll stretch moves the slider vertically; a horizontal slider skips it.
     * Its touch needs nothing: the relative-drag injector works in the bar's own x axis.
     */
    private fun installHorizontalSliderHooks() {
        val dragAnim = "$PKG.widget.VerticalSeekBarDragAnim".toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, "VerticalSeekBarDragAnim", "not found")
            return
        }
        HostSelect.method(dragAnim) {
            name("dispatchTouchEvent"); params(SeekBar::class.java, android.view.MotionEvent::class.java)
        }?.hook {
            before { param ->
                val bar = param.args[0] as? SeekBar ?: return@before
                if (horizontalBars.containsKey(bar)) param.result = null
            }
        } ?: DebugLog.hookSkipped(TAG, "VerticalSeekBarDragAnim#dispatchTouchEvent", "not found")

        // The panel's GestureDispatcher asks helpers innermost first whether a gesture is theirs;
        // the slider's helper keeps the base check (direction == vertical). A horizontal bar
        // claims horizontal gestures instead, so dragging it no longer switches pages, and
        // leaves vertical ones to the panel scroll.
        val helper = "$PKG.windowview.GestureDispatcher\$GestureHelper".toClassOrNull()
        val check = helper?.let { cls ->
            HostSelect.method(cls) {
                name("check"); params(Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
                returns(Boolean::class.javaPrimitiveType)
            }
        }
        val view = helper?.let { cls -> HostSelect.method(cls) { name("getView"); paramCount(0); returns(View::class.java) } }
        if (check == null || view == null) {
            DebugLog.hookSkipped(TAG, "slider gesture direction", "check=${check != null} view=${view != null}")
            return
        }
        check.hook {
            before { param ->
                if (horizontalBars.isEmpty()) return@before
                val bar = view.invoke(param.thisObject) as? SeekBar ?: return@before
                if (horizontalBars.containsKey(bar)) param.result = param.args[0] != true
            }
        }
    }

    private fun applyMedia(host: Host, holder: Any, view: View, size: Size?) {
        // 4×1 is the host's own wide layout (item type), not a stamped square.
        if (size != FULL_MEDIA) {
            release(host, host.mediaUpdateSize, holder, view)
            return
        }
        val twoRows = dimen(view.resources, "control_center_universal_2_rows_size")
        if (twoRows <= 0) return
        val stamp = Stamp(LayoutParams.MATCH_PARENT, twoRows)
        noteStamp(view, "media", size, stamp)
        writeSize(view, stamp)
    }

    /** Hands a previously stamped view back to the host's own size. */
    private fun release(host: Host, updateSize: Method?, holder: Any, view: View) {
        if (stamps.remove(view) == null) return
        sliderListeners.remove(view)?.let(view::removeOnLayoutChangeListener)
        if (host.sliderHolder?.isInstance(holder) == true) {
            (host.sliderSeekBar?.invoke(holder) as? SeekBar)?.let { setHorizontal(host, holder, it, false) }
        }
        updateSize?.invoke(holder)
        DebugLog.d(TAG, "released ${view.javaClass.simpleName}@${System.identityHashCode(view)} to host size")
    }

    private fun noteStamp(view: View, element: String, size: Size, stamp: Stamp) {
        val previous = stamps.put(view, stamp)
        if (previous?.width != stamp.width || previous.height != stamp.height) {
            DebugLog.d(TAG, "stamped $element ${size.token}@${System.identityHashCode(view)} w=${stamp.width} h=${stamp.height}")
        }
    }

    private fun writeSize(view: View, stamp: Stamp) {
        val lp = view.layoutParams ?: return
        if (lp.width == stamp.width && lp.height == stamp.height) return
        lp.width = stamp.width
        lp.height = stamp.height
        view.layoutParams = lp
    }

    /** `VoWiFiHelper.getUseNewCardStyle()`: whether the host draws its compact one-column card. */
    private fun newCardStyle(): Boolean? = runCatching {
        val helper = "$PKG.utils.VoWiFiHelper".toClass()
        val instance = helper.getDeclaredField("INSTANCE").get(null)
        helper.getMethod("getUseNewCardStyle").invoke(instance) as? Boolean
    }.getOrNull()

    private val dimenIds = HashMap<String, Int>()

    private fun dimen(res: android.content.res.Resources, name: String): Int {
        val id = dimenIds.getOrPut(name) {
            runCatching { DIMENS.toClass().getDeclaredField(name).getInt(null) }.getOrDefault(0)
        }
        return if (id != 0) res.getDimensionPixelSize(id) else 0
    }

    // ─── Hot reload ──────────────────────────────────────────────────────────

    override fun saveHotReloadState(): Any = HostAccess.onMain {
        listOf(adapters.keys.toList(), stamps.map { (view, stamp) -> listOf(view, stamp.width, stamp.height) })
    }

    override fun restoreHotReloadState(state: Any?) {
        val saved = state as? List<*> ?: return
        val adapterClass = host?.adapter
        HostAccess.onMain {
            (saved.getOrNull(0) as? List<*>)?.filterNotNull()
                ?.filter { adapterClass?.isInstance(it) == true }
                ?.forEach { adapters.putIfAbsent(it, 0) }
            (saved.getOrNull(1) as? List<*>)?.forEach { entry ->
                val values = entry as? List<*> ?: return@forEach
                val view = values.getOrNull(0) as? View ?: return@forEach
                val width = values.getOrNull(1) as? Int ?: return@forEach
                val height = values.getOrNull(2) as? Int ?: return@forEach
                stamps[view] = Stamp(width, height)
            }
        }
        refreshSettings()
    }

    override fun onPrepareHotReload() {
        retiring = true
        val resolved = host ?: return
        HostAccess.onMain {
            sliders.snapshot().forEach { holder ->
                HookFailurePolicy.open(TAG, "retire slider", Unit) {
                    val bar = resolved.sliderSeekBar?.invoke(holder) as? SeekBar ?: return@open
                    setHorizontal(resolved, holder, bar, false)
                }
            }
        }
    }
}

private val WIDE_MEDIA = Size(4, 1)
private val FULL_MEDIA = Size(4, 2)
