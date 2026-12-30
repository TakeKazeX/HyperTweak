package com.takekazex.hypertweak.settings.contract

/** The surface whose icon list is being filtered. */
enum class IconSurface {
    STATUS_BAR,
    CONTROL_CENTER,
    UNKNOWN
}

/** Stable wire values shared by the settings page and runtime policy. */
enum class IconSlotMode(val value: Int) {
    FOLLOW_SYSTEM(0),
    SHOW_EVERYWHERE(1),
    STATUS_BAR_ONLY(2),
    CONTROL_CENTER_ONLY(3),
    HIDE_EVERYWHERE(4);

    companion object {
        fun from(value: Int): IconSlotMode = entries.firstOrNull { it.value == value }
            ?: FOLLOW_SYSTEM
    }
}

data class IndexedIconSlot(val index: Int, val slot: String, val ordinal: Int)

/**
 * Values consumed by [IconSlotPolicy]. This is deliberately a plain data object so the policy can
 * be tested without Android, Preferences, or a host class loader.
 */
data class IconSlotPolicyConfig(
    val position: Int = POSITION_SYSTEM,
    val customOrderEntries: Set<String> = emptySet(),
    val reorderHidden: Boolean = false,
    val slotModes: Map<String, Int> = emptyMap(),
    val extraHiddenSlots: Set<String> = emptySet(),
    val enabledModuleSlots: Set<String> = emptySet(),
    val leftSlots: Set<String> = emptySet(),
    /**
     * Stacked bars keep their 4G/5G text in the native `mobile` holders, so the label's side is the
     * order of the two slots: true puts the bars after `mobile`, leaving the label on their left.
     */
    val stackedTypeLeading: Boolean = false
) {
    companion object {
        const val POSITION_SYSTEM = 0
        const val POSITION_WIFI_BEFORE_MOBILE = 1
        const val POSITION_CUSTOM = 2
        const val POSITION_MOBILE_BEFORE_WIFI = 3
    }
}

/**
 * Pure status-bar slot policy. It owns neither a View nor the host's mutable lists; callers pass a
 * snapshot in and receive a new stable list. Keeping this boundary pure is important because the
 * same policy is used for classic manager block lists, modern container ignored slots, and tests.
 */
object IconSlotPolicy {
    fun normalizeReloadOrder(
        nativeOrder: List<String>, currentOrder: List<String>, config: IconSlotPolicyConfig,
        statusBarHostBlocked: List<String> = emptyList()
    ): List<String> = normalizeOrder(
        (nativeOrder.filter { it in currentOrder } + currentOrder).distinct(), config, statusBarHostBlocked
    )

    /** Empty stacked catalog entry exists in every style; no view exists until it has a holder. */
    fun normalizeHostCatalog(
        nativeOrder: List<String>, currentOrder: List<String>, config: IconSlotPolicyConfig,
        statusBarHostBlocked: List<String> = emptyList()
    ): List<String> =
        normalizeReloadOrder(nativeOrder, currentOrder,
            config.copy(enabledModuleSlots = config.enabledModuleSlots + SLOT_STACKED_SIGNAL), statusBarHostBlocked)

    const val SLOT_MOBILE = "mobile"
    const val SLOT_STACKED_SIGNAL = "hypertweak_stacked_mobile_icon"
    const val LEGACY_STACKED_SIGNAL = "stacked_mobile_icon"
    const val SLOT_WIFI = "wifi"
    const val SLOT_DEMO_WIFI = "demo_wifi"
    const val SLOT_ROTATION_LOCK = "hypertweak_rotation_lock"
    const val SLOT_AIRPLANE = "airplane"
    const val SLOT_NETWORK_SPEED = "network_speed"

    val moduleSlots: Set<String> = setOf(SLOT_STACKED_SIGNAL, SLOT_ROTATION_LOCK)

    val configurableSlots: List<String> = listOf(
        SLOT_ROTATION_LOCK,
        "handle", "network_speed", "mute", "micphone", "headset", "mikey", "privacy_mode",
        "nfc", "gps", "missed_call", "managed_profile", "second_space", "ime", "cast",
        "location", "stealth", "tty", "alarm_clock", "vpn", "ethernet", "handle_battery",
        "bluetooth", "bluetooth_handsfree_battery", "hotspot", "sound_box_group", "stereo",
        "sound_box_screen", "sound_box", "wireless_headset", "zen", "volume", "dist_compute",
        "camera", "glasses", "car", "tv", "pc", "pad", "phone", "hd", "airplane",
        SLOT_STACKED_SIGNAL,
        "mobile", "demo_mobile", "no_sim", "wifi", "demo_wifi"
    )

    /** The fake QS row follows the collapsed status bar and must retain its native single row. */
    fun ownsTwoLineControlCenterRow(location: String?): Boolean = location == "QS"

    /** OS4 uses layoutFrom 6 for QS and 5 for its collapsed QS_FAKE mirror. */
    fun ownsTwoLineControlCenterRow(layoutFrom: Int?): Boolean = layoutFrom == 6

    /** Only a host one-row capacity decision may be overridden by the two-row layout. */
    fun shouldRestoreTwoLineOverflow(
        visibleState: Int,
        hiddenBySpace: Boolean,
        inIslandState: Int,
        iconVisible: Boolean,
        iconBlocked: Boolean,
        ignored: Boolean,
        removing: Boolean,
        gone: Boolean
    ): Boolean = visibleState == 2 && hiddenBySpace && inIslandState == 20 &&
        iconVisible && !iconBlocked && !ignored && !removing && !gone

    /** The stacked replacement draws only the bars; its 5G text is the native mobile label. */
    val STACKED_SLOTS = listOf(SLOT_STACKED_SIGNAL)

    val SIGNAL_SLOTS: List<String> = STACKED_SLOTS

    /** Networks and the requested alarm/hotspot/location/NFC indicators stay in the upper row. */
    val CONTROL_CENTER_UPPER_ROW_SLOTS: Set<String> = linkedSetOf(
        "mobile", "demo_mobile", "stacked_mobile", SLOT_WIFI, SLOT_DEMO_WIFI,
        "network_speed", "airplane", "ethernet", "no_sim",
        "alarm_clock", "hotspot", "location", "gps", "nfc",
        *SIGNAL_SLOTS.toTypedArray()
    )

    fun controlCenterRow(slot: String, overrides: Set<String> = emptySet()): Int {
        // Per-frame handover path: look the slot up in a table parsed once per override set.
        if (overrides.isNotEmpty()) rowTable(overrides)[slot]?.let { return it }
        return if (slot in CONTROL_CENTER_UPPER_ROW_SLOTS) 1 else 2
    }

    private class RowTable(val source: Set<String>, val rows: Map<String, Int>)
    @Volatile private var lastRowTable: RowTable? = null

    /** A slot listed for exactly one row moves there; both or neither keep the default. */
    private fun rowTable(overrides: Set<String>): Map<String, Int> {
        lastRowTable?.takeIf { it.source === overrides }?.let { return it.rows }
        val first = HashSet<String>()
        val second = HashSet<String>()
        overrides.forEach {
            when {
                it.startsWith("1:") -> first += it.substring(2)
                it.startsWith("2:") -> second += it.substring(2)
            }
        }
        val rows = HashMap<String, Int>()
        (first + second).forEach { slot ->
            val one = slot in first
            if (one != slot in second) rows[slot] = if (one) 1 else 2
        }
        return rows.also { lastRowTable = RowTable(overrides, it) }
    }

    fun withControlCenterRow(overrides: Set<String>, slot: String, row: Int): Set<String> {
        require(row in 1..2)
        val next = overrides.filterNot { it == "1:$slot" || it == "2:$slot" }.toMutableSet()
        if (row != controlCenterRow(slot)) next += "$row:$slot"
        return next
    }

    /**
     * Network, SIM and airplane slots the compact control-center carrier block draws on its own
     * (the airplane in its label); the row page does not offer them because their row choice has
     * no visible effect there.
     */
    val CONTROL_CENTER_CARRIER_SLOTS: Set<String> = linkedSetOf(
        SLOT_MOBILE, "demo_mobile", "stacked_mobile", "no_sim", SLOT_WIFI, SLOT_DEMO_WIFI, SLOT_AIRPLANE,
        *SIGNAL_SLOTS.toTypedArray()
    )

    /** The slots whose control-center row the user can choose, in [catalog] order. */
    fun controlCenterRowSlots(catalog: List<String>): List<String> =
        catalog.filterNot { it in CONTROL_CENTER_CARRIER_SLOTS }

    const val CC_ROW_MODE_CUSTOM = 0
    const val CC_ROW_MODE_FIRST = 1
    const val CC_ROW_MODE_SECOND = 2

    /**
     * The row table for [mode]. A uniform mode is derived from [custom] on every read and never
     * written back, so returning to the custom mode restores the user's per-slot choices.
     */
    fun effectiveControlCenterRows(mode: Int, custom: Set<String>): Set<String> = when (mode) {
        CC_ROW_MODE_FIRST, CC_ROW_MODE_SECOND ->
            withAllControlCenterRows(custom, controlCenterRowSlots(configurableSlots), mode)
        else -> custom
    }

    /** Moves every slot in [slots] to [row]; entries for other slots are kept. */
    fun withAllControlCenterRows(overrides: Set<String>, slots: List<String>, row: Int): Set<String> {
        var next = overrides
        slots.forEach { next = withControlCenterRow(next, it, row) }
        return next
    }

    fun isTwoLineUpperSlot(slot: String, overrides: Set<String> = emptySet()): Boolean =
        controlCenterRow(slot, overrides) == 1

    private val nativeMobileSlots = setOf("mobile", "demo_mobile", "stacked_mobile")

    /** Migrated left icons and host mobile holders keep their existing motion owners. */
    fun ownsLowerRowMotion(slot: String, leftOwnedSlots: Set<String>, overrides: Set<String> = emptySet()): Boolean =
        slot !in nativeMobileSlots && !isTwoLineUpperSlot(slot, overrides) && slot !in leftOwnedSlots

    val MODULE_SLOTS: List<String> = STACKED_SLOTS + SLOT_ROTATION_LOCK

    /**
     * The host has no native rule for the module rotation icon, so its [IconSlotMode.FOLLOW_SYSTEM]
     * default is control-center only. Placing it left is the explicit request to draw it in the
     * status bar; an explicit slot mode still wins either way. If the left clone cannot be built,
     * the icon falls back to the right cluster instead of disappearing (see [ownedSlotsFor]).
     */
    fun rotationLockShowsOnStatusBar(mode: IconSlotMode, leftSelected: Boolean): Boolean = when (mode) {
        IconSlotMode.FOLLOW_SYSTEM -> leftSelected
        IconSlotMode.SHOW_EVERYWHERE, IconSlotMode.STATUS_BAR_ONLY -> true
        else -> false
    }

    fun rotationLockBlocked(
        location: String?, hostBlocked: Boolean, snapshot: IconTunerSnapshot,
        owned: Set<String>, minimalism: Boolean
    ): Boolean {
        val policy = snapshot.policy
        val mode = modeFor(SLOT_ROTATION_LOCK, policy.slotModes, policy.extraHiddenSlots)
        val leftSelected = SLOT_ROTATION_LOCK in policy.leftSlots
        val allowed = when (location) {
            "QS" -> mode != IconSlotMode.HIDE_EVERYWHERE && mode != IconSlotMode.STATUS_BAR_ONLY
            "HOME" -> rotationLockShowsOnStatusBar(mode, leftSelected)
            // The collapsed mirror is part of the control center's block-list surface.
            "QS_FAKE" -> mode != IconSlotMode.STATUS_BAR_ONLY && rotationLockShowsOnStatusBar(mode, leftSelected)
            "KEYGUARD" -> rotationLockShowsOnStatusBar(
                mode, leftSelected && snapshot.leftMode == IconTunerContract.LEFT_MODE_HOME_AND_LOCKSCREEN
            )
            else -> false
        }
        return !allowed || SLOT_ROTATION_LOCK in owned ||
            (hostBlocked && (mode == IconSlotMode.FOLLOW_SYSTEM || minimalism))
    }

    /**
     * These are preference-name aliases, not slot aliases in the host list. The first name is the
     * independent HyperTweak key; the following names are the shared/source keys used only when
     * the independent key is absent.
     */
    fun preferenceSlotAliases(slot: String): List<String> = when (slot) {
        SLOT_STACKED_SIGNAL -> listOf(SLOT_STACKED_SIGNAL, LEGACY_STACKED_SIGNAL)
        SLOT_DEMO_WIFI -> listOf(SLOT_DEMO_WIFI, SLOT_WIFI)
        "gps" -> listOf("gps", "location")
        "network_speed" -> listOf("network_speed", "net_speed")
        "bluetooth_handsfree_battery" -> listOf(
            "bluetooth_handsfree_battery",
            "bluetooth_battery"
        )
        else -> listOf(slot)
    }

    /** Maps verified OS4 StatusBarLocation names without guessing unknown future values. */
    fun surfaceForHostLocation(locationName: String?): IconSurface = when (locationName) {
        "HOME", "KEYGUARD" -> IconSurface.STATUS_BAR
        "QS", "QS_FAKE", "SHADE_CARRIER_GROUP" -> IconSurface.CONTROL_CENTER
        else -> IconSurface.UNKNOWN
    }

    /**
     * Slots the left container renders itself, for one host `StatusBarLocation`.
     *
     * Left placement only takes icons out of the row that draws them next to the home clock. The
     * control center draws its own rows (`QS`, and the shade header's `QS_FAKE` mirror of the real
     * bar) in its own layout, where the icons belong on the right, so nothing is taken from them —
     * that is what makes the moved icons appear on the right once the shade is open. `KEYGUARD` is
     * taken only when the lockscreen half of the scope is on, which is exactly when its own left
     * container exists ([keyguardOwned] is empty otherwise), so 主屏状态栏 mode leaves the lockscreen
     * untouched.
     *
     * Pure so the per-location rule is unit-tested; the live sets come from `LeftRenderer`.
     */
    fun ownedSlotsFor(
        location: String?,
        homeOwned: Set<String>,
        keyguardOwned: Set<String>
    ): Set<String> = when (location) {
        "HOME" -> homeOwned
        "KEYGUARD" -> keyguardOwned
        else -> emptySet()
    }

    /**
     * Folds [ownedSlots] — the slots the left container renders itself — into a merged block list.
     * They must be blocked wherever that row would otherwise draw them, otherwise the moved icon is
     * rendered a second time. Returns [blocked] unchanged when there is nothing to add.
     */
    fun withOwnedSlots(blocked: List<String>, ownedSlots: Iterable<String>): List<String> {
        val extra = ownedSlots.filter { it.isNotBlank() && it !in blocked }
        if (extra.isEmpty()) return blocked
        return blocked + extra.distinct()
    }

    /**
     * Parses XiaomiHelper's legacy StringSet entries. A malformed entry is ignored, while the
     * caller's collection order is retained for equal indexes so sorting remains stable.
     */
    fun parseLegacyOrder(entries: Iterable<String>): List<IndexedIconSlot> = entries
        .mapIndexedNotNull { ordinal, raw ->
            val separator = raw.indexOf(':')
            if (separator <= 0 || separator == raw.lastIndex) return@mapIndexedNotNull null
            if (raw.indexOf(':', separator + 1) >= 0) return@mapIndexedNotNull null
            val index = raw.substring(0, separator).trim().toIntOrNull()
                ?: return@mapIndexedNotNull null
            val slot = raw.substring(separator + 1).trim()
            if (index < 0 || slot.isEmpty()) null
            else IndexedIconSlot(index, slot, ordinal)
        }
        .sortedWith(compareBy<IndexedIconSlot> { it.index }.thenBy { it.ordinal })

    /**
     * Expands the stored custom order into the full list the settings page renders: the slots the
     * user placed, in their stored index order, followed by every [catalog] slot that was not
     * placed. An entry naming a slot outside [catalog] cannot be drawn, so it is skipped here and
     * stays untouched in the stored set; [applyCustomOrder] still honors it against the host list.
     */
    fun displayOrder(entries: Iterable<String>, catalog: List<String>): List<String> {
        val placed = parseLegacyOrder(entries).map { it.slot }.filter { it in catalog }.distinct()
        val placedSlots = placed.toSet()
        return placed + catalog.filterNot { it in placedSlots }
    }

    /**
     * Wire form of a displayed order: `index:slot` for every position, exactly what
     * [parseLegacyOrder] reads back. [displayOrder] is its inverse for the same [catalog].
     */
    fun orderEntries(slots: List<String>): Set<String> = slots
        .mapIndexedNotNull { index, slot ->
            if (slot.isBlank()) null else "$index:$slot"
        }
        .toCollection(LinkedHashSet())

    /** Keep hidden editor entries at their existing positions when replacing the visible order. */
    fun editedOrderEntries(displayed: List<String>, previous: Set<String>): Set<String> {
        val merged = displayed.toMutableList()
        val placed = parseLegacyOrder(previous).map { it.slot }.distinct()
        placed.forEachIndexed { index, slot ->
            if (slot !in displayed) merged.add(index.coerceAtMost(merged.size), slot)
        }
        return orderEntries(merged)
    }

    /** Splits an extra-hidden list on every separator the settings UI and the hook accept. */
    fun parseSlotList(value: String): List<String> = value
        .split(',', ' ', '\uFF0C')
        .asSequence()
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinct()
        .toList()

    /**
     * Folds the legacy extra-hidden list (`icon_ext_blocked`) into the per-slot modes.
     *
     * An entry in that list means [IconSlotMode.HIDE_EVERYWHERE], which the per-slot dropdown also
     * offers, so the list is not a second feature: it is a default for those slots. It used to be
     * passed as `extraHiddenSlots`, which [modeFor] tests *before* the configured mode, so a slot
     * listed there could not be unhidden from the settings page at all — every mode chosen in the
     * dropdown was overruled. Folding with `putIfAbsent` keeps the old hiding behavior for anyone
     * who still has the key while letting an explicit mode win.
     */
    fun foldExtraHiddenIntoModes(
        modes: Map<String, Int>,
        extraHidden: Iterable<String>
    ): Map<String, Int> {
        val folded = LinkedHashMap(modes)
        var changed = false
        extraHidden.forEach { slot ->
            if (slot.isNotBlank() && folded.putIfAbsent(slot, IconSlotMode.HIDE_EVERYWHERE.value) == null) {
                changed = true
            }
        }
        return if (changed) folded else modes
    }

    /**
     * Returns the first explicitly configured alias, with [extraHiddenSlots] taking precedence.
     *
     * That precedence is a forced-hide input for callers that need one; the settings snapshot must
     * NOT pass the legacy `icon_ext_blocked` list here — it would again outrank the slot dropdown.
     * `IconTunerOptions.snapshot` folds that list into the modes instead
     * ([foldExtraHiddenIntoModes]), so it stays editable from the settings page.
     */
    fun modeFor(
        slot: String,
        configuredModes: Map<String, Int>,
        extraHiddenSlots: Set<String> = emptySet()
    ): IconSlotMode {
        if (extraHiddenSlots.contains(slot)) return IconSlotMode.HIDE_EVERYWHERE
        val configured = preferenceSlotAliases(slot).firstNotNullOfOrNull(configuredModes::get)
        return IconSlotMode.from(configured ?: 0)
    }

    /** A replacement can narrow the cellular group's scope but cannot make a hidden group visible. */
    fun blocksSlot(slot: String, surface: IconSurface, config: IconSlotPolicyConfig): Boolean {
        if (blocksMode(modeFor(slot, config.slotModes, config.extraHiddenSlots), surface)) return true
        return when (slot) {
            SLOT_STACKED_SIGNAL -> blocksSlot(SLOT_MOBILE, surface, config)
            else -> false
        }
    }

    private fun blocksMode(mode: IconSlotMode, surface: IconSurface): Boolean = when (mode) {
        IconSlotMode.HIDE_EVERYWHERE -> true
        IconSlotMode.STATUS_BAR_ONLY -> surface == IconSurface.CONTROL_CENTER
        IconSlotMode.CONTROL_CENTER_ONLY -> surface == IconSurface.STATUS_BAR
        else -> false
    }

    /**
     * Builds the host block/ignored list for one surface. Unknown locations are fail-open for the
     * two one-surface modes; explicit show/hide modes remain deterministic.
     */
    fun blockedFor(
        surface: IconSurface,
        systemSlots: List<String>,
        config: IconSlotPolicyConfig
    ): List<String> {
        val result = LinkedHashSet<String>()
        systemSlots.forEach { slot ->
            if (slot.isNotBlank()) result += slot
        }

        val candidates = LinkedHashSet<String>().apply {
            addAll(result)
            addAll(config.slotModes.keys)
            addAll(config.extraHiddenSlots)
            addAll(STACKED_SLOTS)
        }
        candidates.forEach { slot ->
            when (modeFor(slot, config.slotModes, config.extraHiddenSlots)) {
                IconSlotMode.FOLLOW_SYSTEM -> Unit
                IconSlotMode.SHOW_EVERYWHERE -> result.remove(slot)
                IconSlotMode.STATUS_BAR_ONLY -> when (surface) {
                    IconSurface.STATUS_BAR -> result.remove(slot)
                    IconSurface.CONTROL_CENTER -> result += slot
                    IconSurface.UNKNOWN -> Unit
                }
                IconSlotMode.CONTROL_CENTER_ONLY -> when (surface) {
                    IconSurface.STATUS_BAR -> result += slot
                    IconSurface.CONTROL_CENTER -> result.remove(slot)
                    IconSurface.UNKNOWN -> Unit
                }
                IconSlotMode.HIDE_EVERYWHERE -> result += slot
            }
            if (slot in STACKED_SLOTS && blocksSlot(slot, surface, config)) result += slot
        }
        return result.toList()
    }

    /**
     * Returns the block list for the compact two-line control-center header.
     *
     * MIUI's CONTROL_CENTER_BLOCK_LIST is the list for its single top status row and contains
     * device slots such as wireless_headset. Once the header has a real second row, those defaults
     * must no longer be treated as user visibility choices: the host list is replaced by the
     * module's explicit per-slot policy, which still respects every configured hide/one-surface
     * mode. The first-row exceptions remain visible in the native row and are moved vertically by
     * SlotMaskApplier.
     */
    fun blockedForTwoLineControlCenter(
        config: IconSlotPolicyConfig
    ): List<String> = blockedFor(
        IconSurface.CONTROL_CENTER,
        emptyList(),
        config
    )

    /** Final visibility decision for a control-center slot in the two-line layout. */
    fun classicBlockedForTwoLineControlCenter(
        slot: String,
        hostBlocked: Boolean,
        config: IconSlotPolicyConfig,
        owned: Set<String>,
        minimalism: Boolean = false
    ): Boolean {
        if (minimalism) return hostBlocked
        if (slot in owned) return true
        return slot in blockedFor(IconSurface.CONTROL_CENTER, emptyList(), config)
    }

    /** Apply the same choice after the host unions observer, tuner and manager hide lists. */
    fun classicBlocked(slot: String, surface: IconSurface, hostBlocked: Boolean,
        config: IconSlotPolicyConfig, owned: Set<String>, minimalism: Boolean = false): Boolean {
        if (minimalism) return hostBlocked
        return slot in owned || slot in blockedFor(surface, if (hostBlocked) listOf(slot) else emptyList(), config)
    }

    /**
     * Normalizes one config list in place conceptually, but returns a fresh list and never mutates
     * the host's Slot objects. Module slots are added only for enabled features.
     */
    fun normalizeOrder(
        systemSlots: List<String>,
        config: IconSlotPolicyConfig,
        statusBarHostBlocked: List<String> = emptyList()
    ): List<String> {
        var normalized = addEnabledModuleSlots(systemSlots, config.enabledModuleSlots)
        normalized = when (config.position) {
            IconSlotPolicyConfig.POSITION_WIFI_BEFORE_MOBILE -> moveWifiBeforeMobile(normalized)
            IconSlotPolicyConfig.POSITION_CUSTOM -> applyCustomOrder(normalized, config.customOrderEntries)
            IconSlotPolicyConfig.POSITION_MOBILE_BEFORE_WIFI -> moveMobileBeforeWifi(normalized)
            else -> normalized
        }
        if (SLOT_STACKED_SIGNAL in config.enabledModuleSlots) {
            normalized = anchorStackedSignal(normalized, config.stackedTypeLeading)
        }
        return if (config.reorderHidden) {
            reorderHidden(normalized, hiddenSlots(config, statusBarHostBlocked), SIGNAL_SLOTS.toSet())
        } else {
            normalized
        }
    }

    /** Hidden items precede visible items, with signal slots kept in their original group. */
    fun reorderHidden(
        slots: List<String>,
        hiddenSlots: Set<String>,
        signalSlots: Set<String> = SIGNAL_SLOTS.toSet()
    ): List<String> {
        val unique = stableUnique(slots)
        val hidden = unique.filter { it in hiddenSlots && it !in signalSlots }
        val remaining = unique.filterNot { it in hidden }
        return hidden + remaining
    }

    /**
     * Slots the home status bar does not show: the host's own status-bar block list
     * ([statusBarHostBlocked], MIUI `RIGHT_BLOCK_LIST`) resolved through the per-slot modes, plus
     * left-placed slots. A control-center-only slot or a host-hidden slot such as `nfc` therefore
     * moves ahead of slots that are visible on the status bar, which is the order the control
     * center then draws.
     */
    fun hiddenSlots(
        config: IconSlotPolicyConfig,
        statusBarHostBlocked: List<String> = emptyList()
    ): Set<String> {
        val hidden = LinkedHashSet<String>()
        hidden += config.extraHiddenSlots
        hidden += blockedFor(IconSurface.STATUS_BAR, statusBarHostBlocked, config)
        hidden += config.leftSlots
        return hidden
    }

    private fun addEnabledModuleSlots(
        systemSlots: List<String>,
        enabledModuleSlots: Set<String>
    ): List<String> {
        val result = stableUnique(systemSlots)
        if (SLOT_ROTATION_LOCK in enabledModuleSlots) {
            // Keep the default position used by the host when it first encounters this slot.
            result.remove(SLOT_ROTATION_LOCK)
            result.add(0, SLOT_ROTATION_LOCK)
        }
        val enabledSignals = SIGNAL_SLOTS.filter { it in enabledModuleSlots }
        if (enabledSignals.isNotEmpty()) {
            // Reload carries existing module holders after native slots. Re-anchor those too;
            // adding only missing slots makes repeated reloads split/reverse the signal group.
            result.removeAll(enabledSignals.toSet())
            val mobileIndex = result.indexOfFirst { it == SLOT_MOBILE || it == "demo_mobile" }
            result.addAll(if (mobileIndex >= 0) mobileIndex else result.size, enabledSignals)
        }
        return result
    }

    /**
     * Keeps the stacked bars beside the `mobile` group on the side the type-position setting picks.
     * A custom order may have separated the two; it no longer decides where the label lands.
     */
    private fun anchorStackedSignal(slots: List<String>, typeLeading: Boolean): List<String> {
        val result = stableUnique(slots)
        result.remove(SLOT_STACKED_SIGNAL)
        val anchor = if (SLOT_MOBILE in result) SLOT_MOBILE else "demo_mobile"
        val index = result.indexOf(anchor)
        if (index < 0) return slots
        result.add(if (typeLeading) index + 1 else index, SLOT_STACKED_SIGNAL)
        return result
    }

    private fun moveWifiBeforeMobile(slots: List<String>): List<String> {
        val unique = stableUnique(slots)
        val wifi = unique.filter { it == SLOT_WIFI || it == SLOT_DEMO_WIFI }
        if (wifi.isEmpty()) return unique
        val withoutWifi = ArrayList(unique.filterNot { it in wifi })
        // A generated stacked/single slot is part of the mobile group even though the stock
        // config does not contain it. Keep the whole group together when Wi-Fi is fronted.
        val mobileIndex = withoutWifi.indexOfFirst {
            it == SLOT_MOBILE || it == "demo_mobile" || it in SIGNAL_SLOTS
        }
        withoutWifi.addAll(if (mobileIndex >= 0) mobileIndex else withoutWifi.size, wifi)
        return withoutWifi
    }

    private fun moveMobileBeforeWifi(slots: List<String>): List<String> {
        val unique = stableUnique(slots)
        val mobile = unique.filter { it == SLOT_MOBILE || it == "demo_mobile" ||
            it == "stacked_mobile" || it in SIGNAL_SLOTS }
        if (mobile.isEmpty() || unique.none { it == SLOT_WIFI || it == SLOT_DEMO_WIFI }) return unique
        val remaining = ArrayList(unique.filterNot { it in mobile })
        val wifiIndex = remaining.indexOfFirst { it == SLOT_WIFI || it == SLOT_DEMO_WIFI }
        remaining.addAll(wifiIndex, mobile)
        return remaining
    }

    private fun applyCustomOrder(slots: List<String>, entries: Iterable<String>): List<String> {
        val unique = stableUnique(slots)
        val known = unique.toSet()
        val selected = LinkedHashSet<String>()
        parseLegacyOrder(entries).forEach { entry ->
            if (entry.slot in known) selected += entry.slot
        }
        return selected.toList() + unique.filterNot(selected::contains)
    }

    private fun stableUnique(slots: List<String>): ArrayList<String> {
        val result = ArrayList<String>(slots.size)
        val seen = HashSet<String>()
        slots.forEach { slot ->
            if (slot.isNotBlank() && seen.add(slot)) result += slot
        }
        return result
    }
}
