package com.onelock.vault

import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/**
 * Asks the keyboard not to learn anything typed inside [content] (Gboard calls this incognito typing):
 * every text field's request gets IME_FLAG_NO_PERSONALIZED_LEARNING, so usernames, emails and URLs
 * never end up as suggestions in other apps. Password fields already behave this way.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun noPersonalizedLearning(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            val privateRequest = PlatformTextInputMethodRequest { outAttributes ->
                request.createInputConnection(outAttributes).also {
                    outAttributes.imeOptions = outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                }
            }
            nextHandler.startInputMethod(privateRequest)
        },
        content = content,
    )
}
