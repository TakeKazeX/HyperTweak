package com.takekazex.hypertweak.hook.rules.module

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.orSkip
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.UserHandle
import android.view.View
import android.widget.ImageView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.platform.ResourceLookup
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.query.enums.StringMatchType
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.util.concurrent.ConcurrentHashMap
import android.graphics.Bitmap
import android.graphics.Path

object SettingsHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingShowInSettings

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingShowInSettings by hookSetting(false) { Preferences.getBoolean(PlatformSettingsKeys.KEY_SHOW_IN_SETTINGS, false) }
    private val settingPosition by hookSetting(PlatformSettingsKeys.SHOW_IN_SETTINGS_POSITION_TOP) {
        Preferences.getInt(PlatformSettingsKeys.KEY_SHOW_IN_SETTINGS_POSITION, PlatformSettingsKeys.SHOW_IN_SETTINGS_POSITION_TOP)
    }

    private var retired by generationState { false }

    private const val HEADER_ID = 10777L
    private val headerFieldCache = generationResource(ConcurrentHashMap<Class<*>, Map<String, Field>>()) { it.clear() }
    private val headerConstructorCache = generationResource(ConcurrentHashMap<Class<*>, Constructor<*>?>()) { it.clear() }
    private val iconBitmapCache = generationResource(ConcurrentHashMap<Long, Bitmap>()) { it.clear() }

    /** `header_icon_size` dimen id, resolved once per process instead of per header bind. */
    private var headerIconSizeResId by generationState { 0 }

    private data class ResolvedClasses(
        val miuiSettings: Class<*>,
        val headerAdapter: Class<*>?,
        val header: Class<*>?,
    )

    override fun onHook() {
        retired = false
        prepareCachedDexTargets(
            name = "settings_entry",
            resolve = {
                val clzMiuiSettings = resolveAppClass(
                    "com.android.settings.MiuiSettings",
                    mapOf("MiuiSettings" to { bridge ->
                        bridge.findClass {
                            searchPackages("com.android.settings")
                            matcher { className("MiuiSettings", StringMatchType.EndsWith) }
                        }.singleOrNull()?.name
                    })
                ) ?: return@prepareCachedDexTargets null
                val clzHeaderAdapter = resolveAppClass(
                    "com.android.settings.MiuiSettings\$HeaderAdapter",
                    mapOf("HeaderAdapter" to { bridge ->
                        bridge.findClass {
                            searchPackages("com.android.settings")
                            matcher { className("MiuiSettings\$HeaderAdapter", StringMatchType.EndsWith) }
                        }.singleOrNull()?.name
                    })
                )
                val clzHeader = resolveAppClass(
                    "com.android.settingslib.miuisettings.preference.PreferenceActivity\$Header",
                    mapOf("PreferenceActivityHeader" to { bridge ->
                        bridge.findClass {
                            searchPackages("com.android.settingslib.miuisettings.preference")
                            matcher { className("PreferenceActivity\$Header", StringMatchType.EndsWith) }
                        }.singleOrNull()?.name
                    })
                )
                ResolvedClasses(clzMiuiSettings, clzHeaderAdapter, clzHeader)
            },
            install = ::install
        )
    }

    private fun install(resolved: ResolvedClasses) {
        val clzMiuiSettings = resolved.miuiSettings
        val clzHeaderAdapter = resolved.headerAdapter
        val clzHeader = resolved.header

        // 1. Hook updateHeaderList to inject our custom entry in MiuiSettings
        HostSelect.method(clzMiuiSettings) {
            name("updateHeaderList")
            params(List::class.java)
        }?.hook {
            // Outermost, so entries other modules add to this list are already there to join.
            priority(XposedInterface.PRIORITY_HIGHEST)
            after { param ->
                @Suppress("UNCHECKED_CAST")
                val list = param.args[0] as? MutableList<Any?> ?: return@after
                val activity = param.thisObject as? Activity ?: return@after

                val showInSettings = !retired && settingShowInSettings
                if (!showInSettings) {
                    HookFailurePolicy.open("SettingsHooker", "hide module header", Unit) {
                        val iterator = list.iterator()
                        while (iterator.hasNext()) {
                            val head = iterator.next() ?: continue
                            val idField = headerField(head.javaClass, "id")
                            if (idField?.get(head) == HEADER_ID) {
                                iterator.remove()
                            }
                        }
                    }
                    return@after
                }

                try {
                    // Rebuild placement on every native list update, including existing hosts
                    // after hot reload. An entry from the previous layout must not retain group 0.
                    list.removeAll { head ->
                        head?.let { headerField(it.javaClass, "id")?.get(it) } == HEADER_ID
                    }
                    val rows = list.map { head ->
                        val type = (head ?: return@after).javaClass
                        SettingsHeaderPlacement.Row(
                            id = (headerField(type, "id")?.get(head) as? Number ?: return@after).toLong(),
                            group = headerField(type, "groupId")?.get(head) as? Int ?: return@after,
                        )
                    }
                    fun rowId(name: String): Long =
                        ResourceLookup.identifier(activity.resources, name, "id", "com.android.settings").toLong()
                    val placement = if (settingPosition == PlatformSettingsKeys.SHOW_IN_SETTINGS_POSITION_BOTTOM) {
                        SettingsHeaderPlacement.bottom(rows, rowId("application_settings"))
                    } else {
                        SettingsHeaderPlacement.top(rows, rowId("my_device"))
                    } ?: return@after

                    // Instantiate new Header object
                    val headerCtor = clzHeader?.let { type ->
                        headerConstructorCache.computeIfAbsent(type) {
                            runCatching { type.getDeclaredConstructor().apply { isAccessible = true } }.getOrNull()
                        }
                    }
                    val header = headerCtor?.newInstance()

                    if (header != null) {
                        headerField(header.javaClass, "id")?.set(header, HEADER_ID)
                        // ProxyHeaderViewAdapter.getItemViewGroup reads this native field to join
                        // adjacent rows into a card.
                        val groupField = headerField(header.javaClass, "groupId") ?: return@after
                        groupField.setInt(header, placement.group)

                        val intent = Intent().apply {
                            putExtra("isDisplayHomeAsUpEnabled", true)
                            setClassName("com.takekazex.hypertweak", "com.takekazex.hypertweak.MainActivity")
                        }
                        headerField(header.javaClass, "intent")?.set(header, intent)
                        headerField(header.javaClass, "title")?.set(header, "HyperTweak")
                        headerField(header.javaClass, "iconRes")?.set(header, 0)

                        val bundle = Bundle().apply {
                            val ctorUserHandle = UserHandle::class.java.getDeclaredConstructor(Int::class.java).apply { isAccessible = true }
                            val users = arrayListOf(ctorUserHandle.newInstance(0))
                            putParcelableArrayList("header_user", users)
                        }
                        HostAccess.requireDeclaredField(header.javaClass, "extras", accessible = true).set(header, bundle)

                        list.add(placement.index, header)
                    }
                } catch (t: Throwable) {
                    // Ignore
                }
            }
        }

        // 2. Hook setIcon in HeaderAdapter to set our custom icon from module resources
        clzHeaderAdapter?.let { HostSelect.method(it) {
            name("setIcon")
        } }.orSkip("SettingsHooker", "clzHeaderAdapter#setIcon")?.hook {
            intercept { chain ->
                val param = chain.args
                val headerViewHolder = param[0]
                val header = param[1]

                try {
                    val identifier = header?.let { headerField(it.javaClass, "id")?.get(it) } as? Long
                    if (identifier == HEADER_ID) {
                        val iconField = headerViewHolder?.let { headerField(it.javaClass, "icon") }
                        val iconView = iconField?.get(headerViewHolder) as? ImageView
                        if (iconView != null) {
                            iconView.visibility = View.VISIBLE
                            val moduleIcon = Icon.createWithResource("com.takekazex.hypertweak", R.mipmap.ic_launcher).loadDrawable(iconView.context)
                            if (moduleIcon != null) {
                                val headerIconSizeResId = resolveHeaderIconSizeResId(iconView.context)
                                val size = if (headerIconSizeResId != 0) {
                                    iconView.context.resources.getDimensionPixelSize(headerIconSizeResId)
                                } else {
                                    val density = iconView.context.resources.displayMetrics.density
                                    (24 * density).toInt()
                                }

                                // Keep the system icon slot width so this title aligns with
                                // every other header; only scale the bitmap inside that slot.
                                iconView.scaleType = ImageView.ScaleType.FIT_CENTER

                                // Render the drawable onto a bitmap of exact size for a clean look
                                val density = iconView.resources.displayMetrics.densityDpi
                                val cacheKey = (density.toLong() shl 32) or size.toLong()
                                val bitmap = iconBitmapCache.computeIfAbsent(cacheKey) {
                                    createMaskedIconBitmap(moduleIcon, size)
                                }
                                iconView.setImageBitmap(bitmap)
                            }
                        }
                        return@intercept null
                    }
                } catch (t: Throwable) {
                    // Ignore
                }
                chain.proceed()
            }
        }
    }

    fun refreshSettings(): Boolean = com.takekazex.hypertweak.hook.rules.settings.GoogleServicesSettingsHooker.refreshSettings()

    override fun recoverHotReloadHosts() { refreshSettings() }
    override fun onPrepareHotReload() { retired = true; refreshSettings() }

    private fun headerField(type: Class<*>, name: String): Field? {
        val fields = headerFieldCache.computeIfAbsent(type) {
            type.declaredFields.associateBy { field ->
                field.isAccessible = true
                field.name
            }
        }
        return fields[name]
    }

    private fun resolveHeaderIconSizeResId(context: android.content.Context): Int {
        var cached = headerIconSizeResId
        if (cached != 0) return cached
        cached = try {
            ResourceLookup.identifier(context.resources, "header_icon_size", "dimen", "com.android.settings")
        } catch (t: Throwable) {
            0
        }
        headerIconSizeResId = cached
        return cached
    }

    private fun createMaskedIconBitmap(drawable: android.graphics.drawable.Drawable, size: Int): Bitmap {
        return createBitmap(size, size).also { bitmap ->
            val canvas = android.graphics.Canvas(bitmap)
            val mask = Path().apply {
                addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW)
            }
            canvas.withClip(mask) {
                drawable.setBounds(0, 0, size, size)
                drawable.draw(canvas)
            }
        }
    }
}
