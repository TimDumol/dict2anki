package com.tim.d2a.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import kotlin.reflect.KProperty

// A String view of the actual editor state for business logic and explicit resets.
// There is no second String state to synchronize back into the editor.
internal operator fun TextFieldState.getValue(owner: Any?, property: KProperty<*>): String = text.toString()
internal operator fun TextFieldState.setValue(owner: Any?, property: KProperty<*>, value: String) {
    if (text.toString() != value) setTextAndPlaceCursorAtEnd(value)
}

/** State-based Foundation input with the Material 3 decoration available in our Compose version. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FormTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    shape: Shape = OutlinedTextFieldDefaults.shape,
    secure: Boolean = false,
    showSecret: Boolean = false,
) {
    val interactions = remember { MutableInteractionSource() }
    val colors = OutlinedTextFieldDefaults.colors()
    val textColor = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
    // Match Material's label clearance and expose one accessible editable node.
    val fieldModifier = modifier
        .semantics(mergeDescendants = true) {}
        .then(if (label != null) Modifier.padding(top = 8.dp) else Modifier)
        .defaultMinSize(
        minWidth = OutlinedTextFieldDefaults.MinWidth,
        minHeight = OutlinedTextFieldDefaults.MinHeight,
    )
    val decoration: @Composable (innerTextField: @Composable () -> Unit) -> Unit = { inner ->
        OutlinedTextFieldDefaults.DecorationBox(
            value = state.text.toString(), innerTextField = inner, enabled = enabled,
            singleLine = singleLine || secure,
            visualTransformation = if (secure && !showSecret) PasswordVisualTransformation() else VisualTransformation.None,
            interactionSource = interactions, label = label, placeholder = placeholder,
            leadingIcon = leadingIcon, trailingIcon = trailingIcon, colors = colors,
            container = {
                OutlinedTextFieldDefaults.Container(
                    enabled = enabled, isError = false, interactionSource = interactions,
                    colors = colors, shape = shape,
                )
            },
        )
    }
    if (secure) {
        BasicSecureTextField(
            state = state, modifier = fieldModifier, enabled = enabled,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor),
            keyboardOptions = keyboardOptions, onKeyboardAction = onKeyboardAction,
            interactionSource = interactions, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            textObfuscationMode = if (showSecret) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
            decorator = { inner -> decoration(inner) },
        )
    } else {
        BasicTextField(
            state = state, modifier = fieldModifier, enabled = enabled,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor),
            keyboardOptions = keyboardOptions, onKeyboardAction = onKeyboardAction,
            lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(minLines, maxLines),
            interactionSource = interactions, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorator = { inner -> decoration(inner) },
        )
    }
}
