package com.takekazex.hypertweak.ui.page.platform

import com.takekazex.hypertweak.ui.chrome.AppTextField
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.CommunitySettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.components.MiuixExpandableContent
import com.takekazex.hypertweak.ui.components.dialog.CenteredDialog
import top.yukonga.miuix.kmp.basic.*
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference

@Composable
internal fun CommunitySection() {
    val store = LocalAppSettingsStore.current
    var block by remember { mutableStateOf(store.getBoolean(CommunitySettingsKeys.KEY_COMMUNITY_BLOCK_DETECTION, false)) }
    var modify by remember { mutableStateOf(store.getBoolean(CommunitySettingsKeys.KEY_COMMUNITY_DEVICE_MODIFY, false)) }
    var model by remember { mutableStateOf(store.getString(CommunitySettingsKeys.KEY_COMMUNITY_MODEL, "")) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val draft = rememberTextFieldState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value
    val debugRevision by com.takekazex.hypertweak.util.diagnostics.DebugSettingsEvents.revision.collectAsStateWithLifecycle()
    LaunchedEffect(lifecycle, debugRevision) {
        if (lifecycle == Lifecycle.State.RESUMED) {
            block = store.getBoolean(CommunitySettingsKeys.KEY_COMMUNITY_BLOCK_DETECTION, false)
            modify = store.getBoolean(CommunitySettingsKeys.KEY_COMMUNITY_DEVICE_MODIFY, false)
            model = store.getString(CommunitySettingsKeys.KEY_COMMUNITY_MODEL, "")
        }
    }
    AppSection(title = stringResource(R.string.community_title)) {
        Column {
            SwitchPreference(checked = block, onCheckedChange = {
                store.putBoolean(CommunitySettingsKeys.KEY_COMMUNITY_BLOCK_DETECTION, it); block = it
            }, title = stringResource(R.string.community_block), summary = stringResource(R.string.community_block_summary))
            SwitchPreference(checked = modify, onCheckedChange = {
                store.putBoolean(CommunitySettingsKeys.KEY_COMMUNITY_DEVICE_MODIFY, it); modify = it
            }, title = stringResource(R.string.community_modify), summary = stringResource(R.string.community_modify_summary))
            MiuixExpandableContent(visible = modify) {
                ArrowPreference(
                    title = stringResource(R.string.community_model),
                    summary = model.ifBlank { stringResource(R.string.community_model_empty) },
                    enabled = modify,
                    onClick = {
                        draft.setTextAndPlaceCursorAtEnd(model)
                        editing = true
                    }
                )
            }
        }
    }
    CenteredDialog(show = editing, title = stringResource(R.string.community_model),
        summary = stringResource(R.string.community_model_empty), onDismissRequest = { editing = false }) {
        AppTextField(
            state = draft,
            lineLimits = TextFieldLineLimits.SingleLine,
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TextButton(text = stringResource(R.string.scale_cancel), modifier = Modifier.weight(1f), onClick = { editing = false })
            TextButton(text = stringResource(R.string.scale_ok), modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary(), onClick = {
                    model = draft.text.toString().trim()
                    store.putString(CommunitySettingsKeys.KEY_COMMUNITY_MODEL, model)
                    editing = false
                })
        }
    }
}
