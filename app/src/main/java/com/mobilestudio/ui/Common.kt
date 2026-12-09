package com.mobilestudio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobilestudio.DialogState

@Composable
fun StudioTextField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    monospace: Boolean = false,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null
) {
    val c = LocalStudio.current
    Box(
        modifier
            .background(c.bg, RoundedCornerShape(8.dp))
            .border(BorderStroke(1.dp, c.border), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        if (value.isEmpty()) Text(hint, color = c.muted, fontSize = 13.sp)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            modifier = (if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier).fillMaxWidth(),
            textStyle = TextStyle(
                color = c.fg,
                fontSize = 13.sp,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default
            ),
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = imeAction),
            keyboardActions = KeyboardActions(onAny = { onImeAction?.invoke() })
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier.padding(vertical = 8.dp),
        color = LocalStudio.current.muted,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp
    )
}

@Composable
fun ActionChip(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false) {
    val c = LocalStudio.current
    val tint = if (danger) c.danger else c.accent
    Box(
        modifier
            .heightIn(min = 34.dp)
            .background(if (enabled) tint.copy(alpha = 0.16f) else c.panel2, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (enabled) tint else c.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun ToggleChip(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalStudio.current
    Box(
        Modifier
            .background(if (checked) c.accent.copy(alpha = 0.22f) else c.panel2, RoundedCornerShape(8.dp))
            .border(BorderStroke(1.dp, if (checked) c.accent else Color.Transparent), RoundedCornerShape(8.dp))
            .clickable { onChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(label, color = if (checked) c.accent else c.muted, fontSize = 12.sp)
    }
}

@Composable
fun ChoiceRow(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val c = LocalStudio.current
    Row(
        Modifier.fillMaxWidth().background(c.panel2, RoundedCornerShape(8.dp)).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { (key, label) ->
            Box(
                Modifier.weight(1f)
                    .background(if (key == selected) c.accent.copy(alpha = 0.25f) else Color.Transparent, RoundedCornerShape(6.dp))
                    .clickable { onSelect(key) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (key == selected) c.accent else c.muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun Stepper(label: String, value: Int, onChange: (Int) -> Unit, step: Int = 1) {
    val c = LocalStudio.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = c.fg, fontSize = 13.sp, modifier = Modifier.weight(1f))
        ActionChip("-", { onChange(value - step) })
        Text("$value", color = c.fg, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp))
        ActionChip("+", { onChange(value + step) })
    }
}

@Composable
fun StudioDialog(state: DialogState, onDismiss: () -> Unit) {
    val c = LocalStudio.current
    when (state) {
        is DialogState.Input -> {
            var text by remember(state) { mutableStateOf(state.initial) }
            val focus = remember { FocusRequester() }
            LaunchedEffect(state) { runCatching { focus.requestFocus() } }
            val submit = {
                onDismiss()
                state.onSubmit(text)
            }
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = c.panel,
                title = { Text(state.title, color = c.fg, fontSize = 16.sp) },
                text = {
                    StudioTextField(
                        text, { text = it }, state.hint,
                        imeAction = ImeAction.Done, onImeAction = { submit() }, focusRequester = focus
                    )
                },
                confirmButton = { TextButton(onClick = { submit() }) { Text(state.confirm) } },
                dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = c.muted) } }
            )
        }
        is DialogState.Confirm -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = c.panel,
                title = { Text(state.title, color = c.fg, fontSize = 16.sp) },
                text = { Text(state.message, color = c.muted, fontSize = 13.sp) },
                confirmButton = {
                    TextButton(onClick = {
                        onDismiss()
                        state.onConfirm()
                    }) { Text(state.confirm) }
                },
                dismissButton = {
                    Row {
                        if (state.secondary != null) {
                            TextButton(onClick = {
                                onDismiss()
                                state.onSecondary?.invoke()
                            }) { Text(state.secondary, color = c.danger) }
                        }
                        TextButton(onClick = onDismiss) { Text("Cancel", color = c.muted) }
                    }
                }
            )
        }
    }
}
