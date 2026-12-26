package com.takekazex.hypertweak.ui.page.game

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.GameEnhanceCutoffs
import com.takekazex.hypertweak.settings.contract.GameEnhanceKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import com.takekazex.hypertweak.ui.components.AppSelectionPage
import com.takekazex.hypertweak.ui.components.scope.MissingScopeCard
import com.takekazex.hypertweak.ui.page.glass.DockSlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Per-game temperature cutoff and 60→120 input override for frame interpolation and super-resolution. */
@Composable
fun GameEnhancePage(onBack: () -> Unit, onNavigateToGames: () -> Unit) {
    val settingsStore = LocalAppSettingsStore.current
    fun readCutoffs() = GameEnhanceCutoffs.parse(settingsStore.getString(GameEnhanceKeys.KEY_CUTOFFS, ""))
    fun readDoubleRate() = settingsStore.getStringSet(GameEnhanceKeys.KEY_DOUBLE_RATE_GAMES, emptySet())
    var cutoffs by remember { mutableStateOf(readCutoffs()) }
    var doubleRateGames by remember { mutableStateOf(readDoubleRate()) }
    // The game picker edits the list while this page stays composed below it.
    LifecycleResumeEffect(settingsStore) {
        cutoffs = readCutoffs()
        doubleRateGames = readDoubleRate()
        onPauseOrDispose {}
    }
    AppScrollPage(
        title = stringResource(R.string.game_enhance_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.icon_back),
    ) {
        MissingScopeCard(GameEnhanceKeys.PACKAGE)
        AppSection(title = stringResource(R.string.game_enhance_section)) {
            ArrowPreference(
                title = stringResource(R.string.game_enhance_games_title),
                summary = if (cutoffs.isEmpty()) {
                    stringResource(R.string.game_enhance_games_summary)
                } else {
                    pluralStringResource(R.plurals.app_selection_count, cutoffs.size, cutoffs.size)
                },
                onClick = onNavigateToGames,
            )
        }
        cutoffs.keys.sorted().forEach { game ->
            key(game) {
                GameCutoffSection(
                    game = game,
                    cutoff = cutoffs.getValue(game),
                    doubleRate = game in doubleRateGames,
                    onCutoffChange = { cutoff ->
                        cutoffs = cutoffs + (game to cutoff)
                        settingsStore.putString(GameEnhanceKeys.KEY_CUTOFFS, GameEnhanceCutoffs.format(cutoffs))
                    },
                    onDoubleRateChange = { enabled ->
                        doubleRateGames = if (enabled) doubleRateGames + game else doubleRateGames - game
                        settingsStore.putStringSet(GameEnhanceKeys.KEY_DOUBLE_RATE_GAMES, doubleRateGames)
                    },
                )
            }
        }
    }
}

@Composable
private fun GameCutoffSection(
    game: String,
    cutoff: Int,
    doubleRate: Boolean,
    onCutoffChange: (Int) -> Unit,
    onDoubleRateChange: (Boolean) -> Unit,
) {
    val never = cutoff == GameEnhanceCutoffs.NEVER
    // The slider keeps its temperature while "never" is on, so switching back restores it.
    var temperature by remember { mutableStateOf(if (never) GameEnhanceCutoffs.DEFAULT else cutoff) }
    AppSection(title = appLabel(game)) {
        SwitchPreference(
            checked = never,
            onCheckedChange = { onCutoffChange(if (it) GameEnhanceCutoffs.NEVER else temperature) },
            title = stringResource(R.string.game_enhance_never_title),
            summary = stringResource(R.string.game_enhance_never_summary),
        )
        DockSlider(
            title = stringResource(R.string.game_enhance_cutoff_title),
            value = temperature,
            range = GameEnhanceCutoffs.RANGE,
            defaultValue = GameEnhanceCutoffs.DEFAULT,
            unit = "°C",
            onChange = {
                temperature = it
                onCutoffChange(it)
            },
            summary = stringResource(R.string.game_enhance_cutoff_summary, GameEnhanceCutoffs.RECOVERY_GAP),
            enabled = !never,
        )
        SwitchPreference(
            checked = doubleRate,
            onCheckedChange = onDoubleRateChange,
            title = stringResource(R.string.game_enhance_double_rate_title),
            summary = stringResource(R.string.game_enhance_double_rate_summary),
        )
    }
}

@Composable
private fun appLabel(packageName: String): String {
    val packageManager = LocalContext.current.packageManager
    val label by produceState(packageName, packageName) {
        value = withContext(Dispatchers.IO) {
            // An uninstalled game keeps its entry and shows its package name.
            runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
            }.getOrDefault(packageName)
        }
    }
    return label
}

@Composable
fun GameEnhanceGamesPage(onBack: () -> Unit) {
    val settingsStore = LocalAppSettingsStore.current
    val initial = remember {
        GameEnhanceCutoffs.parse(settingsStore.getString(GameEnhanceKeys.KEY_CUTOFFS, ""))
    }
    AppSelectionPage(
        title = stringResource(R.string.game_enhance_games_title),
        hint = stringResource(R.string.game_enhance_games_hint),
        initialSelected = initial.keys,
        onSelectionChange = { selected ->
            val cutoffs = selected.associateWith { initial[it] ?: GameEnhanceCutoffs.DEFAULT }
            settingsStore.putString(GameEnhanceKeys.KEY_CUTOFFS, GameEnhanceCutoffs.format(cutoffs))
            val doubleRate = settingsStore.getStringSet(GameEnhanceKeys.KEY_DOUBLE_RATE_GAMES, emptySet())
            val pruned = doubleRate.intersect(selected)
            if (pruned.size != doubleRate.size) {
                settingsStore.putStringSet(GameEnhanceKeys.KEY_DOUBLE_RATE_GAMES, pruned)
            }
        },
        onBack = onBack,
    )
}
