package com.zeaolv.astop.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.zeaolv.astop.designsystem.components.AStopTextField
import com.zeaolv.astop.designsystem.theme.Spacing

@Composable
fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    enabled: Boolean = true,
    keyboardType: KeyboardType = if (password) KeyboardType.Password else KeyboardType.Text,
    supportingText: String? = null,
) {
    AStopTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        singleLine = true,
        enabled = enabled,
        visualTransformation =
            if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        supportingText = supportingText,
        modifier = modifier.fillMaxWidth().padding(horizontal = Spacing.Lg, vertical = Spacing.Xs),
    )
}

/** 文本可暂时为空或非法，解析成功才回调 [onValid]；外部值变化（如重置）时同步文本。 */
@Composable
fun IntField(
    value: Int,
    onValid: (Int) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    signed: Boolean = false,
) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    TextField(
        value = text,
        onValueChange = { t ->
            text = t
            t.trim().toIntOrNull()?.let(onValid)
        },
        label = label,
        modifier = modifier,
        enabled = enabled,
        keyboardType = if (signed) KeyboardType.Text else KeyboardType.Number,
    )
}

@Composable
fun DoubleField(
    value: Double,
    onValid: (Double) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    TextField(
        value = text,
        onValueChange = { t ->
            text = t
            t.trim().toDoubleOrNull()?.let(onValid)
        },
        label = label,
        modifier = modifier,
        keyboardType = KeyboardType.Decimal,
    )
}
