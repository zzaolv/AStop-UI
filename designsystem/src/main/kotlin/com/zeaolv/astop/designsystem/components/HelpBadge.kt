package com.zeaolv.astop.designsystem.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.PressIndication
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme

/** [HelpBadge] 用到的本地化文案，由应用在根部提供（设计系统不带字符串资源）。 */
data class HelpLabels(val badge: String, val close: String)

val LocalHelpLabels = staticCompositionLocalOf { HelpLabels(badge = "Help", close = "OK") }

/**
 * 标题右上角的次方上标式 "?" 角标，视觉紧凑贴近文字右上角，同时保留扩展点击热区； 点击弹出说明对话框（单按钮位于右侧黄金分割区且紧凑缩放）。
 *
 * @param title 对话框标题（通常是所属设置项的标题）。
 * @param text 说明正文。
 */
@Composable
fun HelpBadge(title: String, text: String, modifier: Modifier = Modifier) {
    val labels = LocalHelpLabels.current
    var open by remember { mutableStateOf(false) }
    val description = "${labels.badge}: $title"
    Box(
        modifier =
            modifier
                .offset(x = 1.dp, y = (-3).dp)
                .layout { measurable, constraints ->
                    val touchPx = HELP_BADGE_TOUCH.roundToPx()
                    val placeable =
                        measurable.measure(
                            constraints.copy(
                                minWidth = touchPx,
                                maxWidth = touchPx,
                                minHeight = touchPx,
                                maxHeight = touchPx,
                            )
                        )
                    val layoutW = HELP_BADGE_LAYOUT_W.roundToPx()
                    val layoutH = HELP_BADGE_LAYOUT_H.roundToPx()
                    layout(layoutW, layoutH) {
                        placeable.place(
                            x = (layoutW - placeable.width) / 2,
                            y = (layoutH - placeable.height) / 2,
                        )
                    }
                }
                .size(HELP_BADGE_TOUCH)
                .pressable(
                    onClick = { open = true },
                    indication = PressIndication.Highlight,
                    shape = CircleShape,
                )
                .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = AStopIcons.help.outline,
            contentDescription = null,
            tint = AStopTheme.colors.onSurfaceVariant.copy(alpha = 0.78f),
            modifier = Modifier.size(HELP_BADGE_ICON),
        )
    }
    if (open) {
        AStopDialog(
            onDismissRequest = { open = false },
            title = title,
            text = { Text(text) },
            confirmButton = { PrimaryButton(labels.close, { open = false }, compact = true) },
        )
    }
}

private val HELP_BADGE_LAYOUT_W = 15.dp
private val HELP_BADGE_LAYOUT_H = 14.dp
private val HELP_BADGE_TOUCH = 28.dp
private val HELP_BADGE_ICON = 11.dp
