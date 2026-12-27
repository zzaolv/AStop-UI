package com.zeaolv.astop.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopDialog
import com.zeaolv.astop.designsystem.components.AStopTextField
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.ColorMath
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Spacing

/**
 * 自定义主题色取色对话框：色相 / 饱和度 / 明度滑块 + 十六进制输入 + 预览（Compose 自绘）；滑块与输入都实时更新预览，点保存才回调 [onConfirm]（不透明 ARGB）。
 *
 * @param initialColor 当前自定义色，或当前主色。
 */
@Composable
fun ColorPickerDialog(initialColor: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val start = remember { ColorMath.argbToHsv(initialColor) }
    var hue by remember { mutableFloatStateOf(start.h) }
    var sat by remember { mutableFloatStateOf(start.s) }
    var value by remember { mutableFloatStateOf(start.v) }
    var hex by remember { mutableStateOf(ColorMath.formatHex(initialColor)) }
    val argb = ColorMath.hsvToArgb(hue, sat, value)
    val hexValid = ColorMath.parseHex(hex) != null

    fun syncHex() {
        hex = ColorMath.formatHex(ColorMath.hsvToArgb(hue, sat, value))
    }

    AStopDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.color_picker_title),
        dismissButton = { TextButton(stringResource(R.string.action_cancel), onDismiss) },
        confirmButton = {
            TextButton(
                stringResource(R.string.action_save),
                { onConfirm(argb) },
                enabled = hexValid,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Md)) {
                Box(
                    Modifier.fillMaxWidth()
                        .height(44.dp)
                        .clip(Radii.medium)
                        .background(Color(argb))
                        .border(0.5.dp, AStopTheme.colors.outline, Radii.medium)
                )
                PickerSlider(
                    label = stringResource(R.string.color_picker_hue),
                    fraction = hue / 360f,
                    brush =
                        Brush.horizontalGradient(
                            (0..6).map { Color(ColorMath.hsvToArgb(it * 60f, 1f, 1f)) }
                        ),
                    thumbColor = Color(ColorMath.hsvToArgb(hue, 1f, 1f)),
                    onChange = {
                        hue = it * 360f
                        syncHex()
                    },
                )
                PickerSlider(
                    label = stringResource(R.string.color_picker_saturation),
                    fraction = sat,
                    brush =
                        Brush.horizontalGradient(
                            listOf(
                                Color(ColorMath.hsvToArgb(hue, 0f, value)),
                                Color(ColorMath.hsvToArgb(hue, 1f, value)),
                            )
                        ),
                    thumbColor = Color(argb),
                    onChange = {
                        sat = it
                        syncHex()
                    },
                )
                PickerSlider(
                    label = stringResource(R.string.color_picker_brightness),
                    fraction = value,
                    brush =
                        Brush.horizontalGradient(
                            listOf(Color.Black, Color(ColorMath.hsvToArgb(hue, sat, 1f)))
                        ),
                    thumbColor = Color(argb),
                    onChange = {
                        value = it
                        syncHex()
                    },
                )
                AStopTextField(
                    value = hex,
                    onValueChange = { raw ->
                        val cleaned = raw.removePrefix("#").take(8)
                        hex = cleaned
                        ColorMath.parseHex(cleaned)?.let {
                            val hsv = ColorMath.argbToHsv(it)
                            // 灰色的色相无意义，保留当前色相，避免滑块跳动
                            if (hsv.s > 0f && hsv.v > 0f) hue = hsv.h
                            sat = hsv.s
                            value = hsv.v
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.color_picker_hex),
                    isError = !hexValid,
                    supportingText =
                        if (hexValid) null else stringResource(R.string.color_picker_hex_invalid),
                    keyboardOptions =
                        KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
            }
        },
    )
}

private val THUMB_RADIUS = 12.dp

/** [fraction] 0..1；点按与拖动都回调 [onChange]。 */
@Composable
private fun PickerSlider(
    label: String,
    fraction: Float,
    brush: Brush,
    thumbColor: Color,
    onChange: (Float) -> Unit,
) {
    val colors = AStopTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
        Text(label, style = AStopTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Canvas(
            Modifier.fillMaxWidth()
                .height(28.dp)
                .pointerInput(Unit) {
                    val pad = THUMB_RADIUS.toPx()
                    fun frac(x: Float) = ((x - pad) / (size.width - 2f * pad)).coerceIn(0f, 1f)
                    detectTapGestures { onChange(frac(it.x)) }
                }
                .pointerInput(Unit) {
                    val pad = THUMB_RADIUS.toPx()
                    detectDragGestures { change, _ ->
                        change.consume()
                        onChange(
                            ((change.position.x - pad) / (size.width - 2f * pad)).coerceIn(0f, 1f)
                        )
                    }
                }
        ) {
            val trackH = 12.dp.toPx()
            val top = (size.height - trackH) / 2f
            val radius = trackH / 2f
            drawRoundRect(
                brush = brush,
                topLeft = Offset(0f, top),
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(radius, radius),
            )
            val thumbR = THUMB_RADIUS.toPx()
            val cx = fraction.coerceIn(0f, 1f) * (size.width - 2f * thumbR) + thumbR
            drawCircle(Color.White, radius = thumbR, center = Offset(cx, size.height / 2f))
            drawCircle(
                thumbColor,
                radius = thumbR - 3.dp.toPx(),
                center = Offset(cx, size.height / 2f),
            )
        }
    }
}
