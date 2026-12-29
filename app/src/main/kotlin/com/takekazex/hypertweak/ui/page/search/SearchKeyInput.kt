package com.takekazex.hypertweak.ui.page.search

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/**
 * Gives the text fields in [content] a search key and reports its presses to [onSearch]. For upstream
 * inputs that fix their own IME action and expose no callback; the field still handles the key itself.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SearchKeyInput(onSearch: () -> Unit, content: @Composable () -> Unit) {
    val currentOnSearch by rememberUpdatedState(onSearch)
    // One instance for the whole lifetime: a new interceptor restarts the input session.
    val interceptor = remember {
        PlatformTextInputInterceptor { request, nextHandler ->
            nextHandler.startInputMethod(SearchKeyRequest(request) { currentOnSearch() })
        }
    }
    InterceptPlatformTextInput(interceptor, content)
}

private class SearchKeyRequest(
    private val request: PlatformTextInputMethodRequest,
    private val onSearch: () -> Unit,
) : PlatformTextInputMethodRequest {
    override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
        val connection = request.createInputConnection(outAttributes)
        outAttributes.imeOptions =
            (outAttributes.imeOptions and EditorInfo.IME_MASK_ACTION.inv()) or EditorInfo.IME_ACTION_SEARCH
        return object : InputConnectionWrapper(connection, false) {
            override fun performEditorAction(editorAction: Int): Boolean {
                onSearch()
                return super.performEditorAction(editorAction)
            }
        }
    }
}
