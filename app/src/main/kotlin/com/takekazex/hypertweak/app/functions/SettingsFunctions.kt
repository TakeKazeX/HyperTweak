package com.takekazex.hypertweak.app.functions

import android.app.PendingIntent
import android.content.Intent
import androidx.appfunctions.AppFunctionAppUnknownException
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionSerializable
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint
import com.takekazex.hypertweak.MainActivity
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.XposedServiceManager
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsReceipts
import com.takekazex.hypertweak.util.diagnostics.DebugSettingsEvents
import com.takekazex.hypertweak.util.logging.DebugLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One value a setting accepts. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class SettingOption(
    /** Value to pass to setSetting. */
    val value: String,
    /** The option's name in the settings page. */
    val label: String,
)

/** A HyperTweak setting with its current value. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class Setting(
    /** Stable ID used by the other functions. */
    val id: String,
    /** Row title. Titles repeat across pages, so use path to tell settings apart. */
    val title: String,
    /** Where the setting is: page > tab or group > title. */
    val path: String,
    /** Explanation shown under the row; may be empty. */
    val description: String,
    /** switch, choice, number, color, or page. A page can only be opened with openSetting. */
    val type: String,
    /** Saved value. For a switch, true means the action named by the title is on. Null for a page, or while the module is disconnected. */
    val value: String?,
    /** Name of the current option, when the setting has options. */
    val valueLabel: String?,
    /** Every accepted value of a choice. Empty for other types. */
    val options: List<SettingOption>,
    /** Accepted input of a number or color. */
    val range: String?,
    /** Other settings that must change before this one has any effect. Null when nothing is missing. */
    val requires: String?,
)

/** The current value of a setting, without its description and options. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class SettingValue(
    /** Stable ID used by the other functions. */
    val id: String,
    /** Where the setting is: page > tab or group > title. */
    val path: String,
    /** Saved value. */
    val value: String,
    /** Name of the current option, when the setting has options. */
    val valueLabel: String?,
)

/** One part of a settings list. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class SettingList(
    /** Settings in page order. */
    val settings: List<SettingValue>,
    /** Number of settings that match, including those not in this part. */
    val total: Int,
    /** Offset of the next part. Null when this is the last one. */
    val nextOffset: Int?,
    /** Names accepted by the page parameter. Only filled when no page was given. */
    val pages: List<String>,
)

/** Result of saving a setting. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class SettingChange(
    /** The setting that was changed. */
    val id: String,
    /** Where the setting is: page > tab or group > title. */
    val path: String,
    /** Value before the change; pass it to setSetting to undo. */
    val previousValue: String,
    /** Value now saved. */
    val value: String,
    /** Name of the saved option, when the setting has options. */
    val valueLabel: String?,
    /**
     * applied: every running host process confirmed it ran the change. unchanged: it already had this value. inactive: saved, but another setting blocks it.
     * restart_required, next_start: works after the host app restarts or starts. unconfirmed: a host has not answered.
     * failed: a host reported an error. saved: no host process has to confirm it.
     */
    val effect: String,
    /** What to tell the user about the effect. */
    val effectDetail: String,
)

/** How to reach a settings page. Nothing has been opened yet. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class SettingLocation(
    /** Path to describe to the user when the page cannot be launched: page > tab or group > title. */
    val path: String,
    /** Launches HyperTweak at the setting and highlights it. The caller has to send it while it is in the foreground. */
    val pendingIntent: PendingIntent,
    /** The same launch as an intent URI, for callers that cannot use pendingIntent. */
    val intentUri: String,
)

@AppFunctionServiceEntryPoint(
    serviceName = "SettingsFunctionService",
    appFunctionXmlFileName = "hypertweak_settings",
)
abstract class SettingsFunctions : AppFunctionService() {
    /**
     * Find HyperTweak settings by what they do. Results include current values and accepted values, so no
     * separate read is needed before setSetting. HyperTweak customizes Xiaomi HyperOS: status bar, control
     * center, lock screen, launcher, notifications, camera and system apps.
     * @param query A few keywords in Chinese or English, for example "hide VoWiFi icon", or an exact ID.
     * @return Up to 10 settings, best match first. Empty when nothing fits; try other words or listSettings.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun searchSettings(query: String): List<Setting> {
        if (query.isBlank()) throw AppFunctionInvalidArgumentException("Empty query. Use listSettings to browse.")
        val catalog = catalog()
        val found = withContext(Dispatchers.Default) { catalog.search(query, SEARCH_LIMIT) }
        // Finding a setting is still useful while the module is disconnected; only the values are missing.
        val values = if (connected()) backend { Preferences.inspectDebugSettings().values } else null
        return found.map { it.setting(values, catalog) }
    }

    /**
     * Browse settings and their current values, 50 at a time. Use it to answer which features are turned on.
     * @param page Only this page, by a name from pages in an earlier result. Null for all pages.
     * @param activeOnly True for switches that are on and other settings changed from their default; null or false for all.
     * @param offset nextOffset of the previous result. Null to start at the beginning.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun listSettings(page: String?, activeOnly: Boolean?, offset: Int?): SettingList {
        val catalog = catalog()
        val pages = catalog.writable.map { it.item.page }.distinct()
        val wanted = page?.trim()?.ifEmpty { null }
        if (wanted != null && pages.none { it.equals(wanted, ignoreCase = true) })
            throw AppFunctionInvalidArgumentException("Unknown page '$wanted'. Pages: ${pages.joinToString()}")
        val start = offset ?: 0
        if (start < 0) throw AppFunctionInvalidArgumentException("offset must not be negative.")
        return backend {
            val values = Preferences.inspectDebugSettings().values
            val matching = catalog.writable.filter {
                (wanted == null || it.item.page.equals(wanted, ignoreCase = true)) &&
                    (activeOnly != true || it.spec!!.active(values))
            }
            val part = matching.drop(start).take(LIST_LIMIT)
            SettingList(part.map { it.brief(values) }, matching.size,
                (start + part.size).takeIf { part.isNotEmpty() && it < matching.size }, if (wanted == null) pages else emptyList())
        }
    }

    /**
     * Read several settings by ID in one call, with their accepted values.
     * @param ids Setting IDs from searchSettings or listSettings.
     * @return Settings in the order of ids.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getSettings(ids: List<String>): List<Setting> {
        val catalog = catalog()
        val rows = ids.distinct().map(catalog::editable)
        return backend {
            val values = Preferences.inspectDebugSettings().values
            rows.map { it.setting(values, catalog) }
        }
    }

    /**
     * Change one HyperTweak setting. Call it only when the user asked for the change. It applies to the
     * running system within about a second; read effect in the result before saying that it works.
     * @param id Setting ID from searchSettings or listSettings.
     * @param value One of the setting's options (value or label), a number in its range, a color, or true or false for a switch.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setSetting(id: String, value: String): SettingChange {
        val catalog = catalog()
        val row = catalog.editable(id)
        val spec = row.spec!!
        val decoded = row.decode(value)
            ?: throw AppFunctionInvalidArgumentException("'$value' is not accepted for $id. Accepted: ${row.accepted}")
        return backend {
            val before = Preferences.inspectDebugSettings()
            if (spec.encode(before.values) == spec.format.encode(decoded)) {
                val saved = spec.encode(before.values)
                val unmet = row.requires(before.values, catalog)
                return@backend SettingChange(id, row.path, saved, saved, row.label(saved),
                    if (unmet == null) "unchanged" else "inactive", "It already had this value." +
                        unmet?.let { " It has no effect until: $it." }.orEmpty())
            }
            var previous = ""
            var hosts = HostProcesses(emptySet(), emptySet())
            var keys = emptySet<String>()
            val (receipt, receipts) = RuntimeSettingsReceipts.collect(RECEIPT_TIMEOUT_MS, commit = {
                val baseline = Preferences.inspectDebugSettings()
                previous = spec.encode(baseline.values)
                val edit = spec.edit(decoded, baseline.values) ?: throw AppFunctionInvalidArgumentException(
                    "'$value' does not fit the current layout or mode of ${row.path}.")
                keys = edit.put.keys + edit.remove
                Preferences.patchDebugSettings(edit.put, edit.remove, baseline.revision, ::requireBackend)
                    .also { hosts = FunctionEffect.hosts(keys) }
            }, revision = { it.revision }, processes = { hosts.current })
            DebugSettingsEvents.refresh()
            val saved = spec.encode(receipt.values)
            val effect = FunctionEffect.of(keys, hosts, receipts, row.requires(receipt.values, catalog))
            SettingChange(id, row.path, previous, saved, row.label(saved), effect.status, effect.detail)
        }
    }

    /**
     * Get a way to open the settings page that holds a setting. This does not open it: launch
     * pendingIntent for the user, or tell them the path.
     * @param id Setting ID from searchSettings or listSettings. Settings of type page work too.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun openSetting(id: String): SettingLocation {
        val row = catalog().find(id)
        // A second copy of the activity would share the in-app navigation target, so replace the old one.
        val intent = Intent(this, MainActivity::class.java).setIdentifier(id).putExtra(EXTRA_SETTING, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return SettingLocation(row.path, PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE),
            intent.toUri(Intent.URI_INTENT_SCHEME))
    }

    private suspend fun catalog() = withContext(Dispatchers.Default) { FunctionCatalog.get(this@SettingsFunctions) }

    private suspend fun connected() =
        withTimeoutOrNull(3000) { XposedServiceManager.connection.first { it != null } } != null

    private fun requireBackend() {
        check(XposedServiceManager.currentService != null && !Preferences.isRemoteBackendUnavailable()) {
            "BACKEND_UNAVAILABLE"
        }
    }

    private suspend fun <T> backend(operation: suspend () -> T): T = withContext(Dispatchers.IO) {
        connected()
        try {
            requireBackend()
            operation()
        } catch (error: AppFunctionInvalidArgumentException) {
            throw error
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            DebugLog.w("AppFunctions", "Settings transaction failed", error)
            throw AppFunctionAppUnknownException("Settings backend unavailable or commit failed. Check module connection.")
        }
    }

    companion object {
        internal const val EXTRA_SETTING = "com.takekazex.hypertweak.OPEN_SETTING"
        private const val SEARCH_LIMIT = 10
        private const val LIST_LIMIT = 50
        private const val RECEIPT_TIMEOUT_MS = 2500L
    }
}
