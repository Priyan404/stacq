package com.stacq.ptu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle

/** Small letters shown as capitals. */
private val Capitals = VisualTransformation { TransformedText(AnnotatedString(it.text.map(Char::uppercaseChar).joinToString("")), OffsetMapping.Identity) }

@Composable
fun Field(
    hint: String, value: String, onChange: (String) -> Unit, fills: ContentType? = null,
    secret: Boolean = false, last: Boolean = false,
    caps: KeyboardCapitalization = KeyboardCapitalization.Words,
    focus: FocusRequester? = null, most: Int = 200, onDone: () -> Unit = {},
) {
    val c = Theme.colors
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(c.card, RoundedRectangle(20.dp))
            .border(2.dp, if (focused) c.pen else Color.Transparent, RoundedRectangle(20.dp))
            .padding(horizontal = 18.dp),
        Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Label(hint, color = c.muted)
        // A filled-in field is continued from its end.
        var held by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
        BasicTextField(
            if (held.text == value) held else held.copy(value, TextRange(value.length)),
            { typed ->
                // What is typed is never changed on the way, or fast typing would lose letters. It only stops at the limit.
                val before = held.text
                val text = typed.text.take(most)
                held = if (text == typed.text) typed else TextFieldValue(text, TextRange(typed.selection.end.coerceAtMost(most)))
                if (text != value || text != before) onChange(text)
            },
            Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier).onFocusChanged { focused = it.isFocused }.semantics {
                contentDescription = hint
                if (fills != null) contentType = fills
            },
            textStyle = Type.body.copy(color = c.ink), singleLine = true, cursorBrush = SolidColor(c.pen),
            visualTransformation = if (secret) PasswordVisualTransformation() else if (caps == KeyboardCapitalization.Characters) Capitals else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = if (secret) KeyboardType.Password else if (fills != null) KeyboardType.Email else KeyboardType.Text,
                capitalization = if (fills == null) caps else KeyboardCapitalization.None,
                imeAction = if (last && fills == null) ImeAction.Done else if (last) ImeAction.Go else ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(
                onGo = { onDone() },
                onDone = {
                    // With somewhere to go next, the keyboard may be wanted there.
                    if (focus == null) defaultKeyboardAction(ImeAction.Done)
                    onDone()
                },
            ),
        )
    }
}
