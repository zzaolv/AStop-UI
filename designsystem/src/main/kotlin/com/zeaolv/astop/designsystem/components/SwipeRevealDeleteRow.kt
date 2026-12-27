package com.zeaolv.astop.designsystem.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import kotlinx.coroutines.launch

/**
 * 左滑露出 + 原地二次点按确认 + 平滑折叠删除的卡片行：
 * 1. 左滑平移前景卡片，同步缩放淡入右侧红色圆形删除钮；轻滑未过阈值自动弹簧回弹；
 * 2. 首次点击删除钮不弹窗，原地将垃圾桶图标弹性形变为白色对勾（确认态）；
 * 3. 再次点击对勾立即执行左滑淡出与竖向折叠动画并触发 [onDelete]；
 * 4. 当外部将 [revealed] 置为 `false`（如滑动其他行或轻点主体）时自动复位并取消确认态。
 */
@Composable
fun SwipeRevealDeleteRow(
    revealed: Boolean,
    onRevealChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
    deleteDescription: String,
    confirmDeleteDescription: String,
    modifier: Modifier = Modifier,
    shape: Shape = Radii.medium,
    revealWidth: Dp = 62.dp,
    deleting: Boolean = false,
    onCardClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = AStopTheme.colors
    val motion = AStopTheme.motion
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val revealPx = with(density) { revealWidth.toPx() }

    val offsetX = remember { Animatable(0f) }
    var armed by remember { mutableStateOf(false) }

    // 外部收起此行时同步回弹并重置确认态
    LaunchedEffect(revealed) {
        if (!revealed) {
            armed = false
            if (offsetX.value != 0f) {
                if (motion.reduced) offsetX.snapTo(0f)
                else offsetX.animateTo(0f, motion.springDefault())
            }
        } else if (offsetX.value > -revealPx * 0.9f) {
            if (motion.reduced) offsetX.snapTo(-revealPx)
            else offsetX.animateTo(-revealPx, motion.springSnappy())
        }
    }

    AnimatedVisibility(
        visible = !deleting,
        modifier = modifier.fillMaxWidth(),
        exit =
            slideOutHorizontally(animationSpec = motion.normal()) { -it / 2 } +
                fadeOut(animationSpec = motion.fast()) +
                shrinkVertically(animationSpec = motion.normal()),
    ) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            // 右侧底层圆形危险删除 / 原地确认按钮
            Box(
                modifier =
                    Modifier.padding(end = 6.dp)
                        .size(ACTION_BUTTON_SIZE)
                        .graphicsLayer {
                            val fraction = (-offsetX.value / revealPx).coerceIn(0f, 1f)
                            val scale = 0.58f + 0.42f * fraction
                            scaleX = scale
                            scaleY = scale
                            alpha = ((fraction - 0.12f) / 0.88f).coerceIn(0f, 1f)
                        }
                        .clip(CircleShape)
                        .background(colors.danger)
                        .pressable(
                            onClick = {
                                if (!armed) {
                                    armed = true
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } else {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    armed = false
                                    onRevealChange(false)
                                    onDelete()
                                }
                            },
                            enabled = revealed || offsetX.value < -revealPx * 0.35f,
                            role = Role.Button,
                            pressedScale = 0.90f,
                        )
                        .semantics {
                            contentDescription =
                                if (armed) confirmDeleteDescription else deleteDescription
                        },
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = armed,
                    transitionSpec = {
                        (scaleIn(initialScale = 0.6f, animationSpec = motion.springSnappy()) +
                            fadeIn(animationSpec = motion.fast())) togetherWith
                            (scaleOut(targetScale = 0.6f, animationSpec = motion.fast()) +
                                fadeOut(animationSpec = motion.fast()))
                    },
                    label = "swipeDeleteIcon",
                ) { isArmed ->
                    Icon(
                        imageVector =
                            if (isArmed) AStopIcons.check.outline else AStopIcons.delete.outline,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // 前景可滑动圆角记录卡片
            val cardModifier =
                Modifier.fillMaxWidth()
                    .graphicsLayer { translationX = offsetX.value }
                    .clip(shape)
                    .pointerInput(revealPx, motion.reduced) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                if (!revealed) onRevealChange(false)
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                val next = offsetX.value + dragAmount
                                // 左滑过展开宽后加橡皮筋阻力，禁止右滑越过 0
                                val damped =
                                    when {
                                        next > 0f -> 0f
                                        next < -revealPx -> -revealPx + (next + revealPx) * 0.25f
                                        else -> next
                                    }
                                if (damped != offsetX.value) {
                                    change.consume()
                                    scope.launch { offsetX.snapTo(damped) }
                                }
                            },
                            onDragEnd = {
                                val shouldOpen = offsetX.value <= -revealPx * OPEN_THRESHOLD
                                if (!shouldOpen) armed = false
                                onRevealChange(shouldOpen)
                                scope.launch {
                                    val target = if (shouldOpen) -revealPx else 0f
                                    if (motion.reduced) offsetX.snapTo(target)
                                    else offsetX.animateTo(target, motion.springSnappy())
                                }
                            },
                            onDragCancel = {
                                val shouldOpen = offsetX.value <= -revealPx * OPEN_THRESHOLD
                                if (!shouldOpen) armed = false
                                onRevealChange(shouldOpen)
                                scope.launch {
                                    val target = if (shouldOpen) -revealPx else 0f
                                    if (motion.reduced) offsetX.snapTo(target)
                                    else offsetX.animateTo(target, motion.springDefault())
                                }
                            },
                        )
                    }
                    .let { base ->
                        if (onCardClick != null) {
                            base.pressable(
                                onClick = {
                                    if (revealed || offsetX.value < -4f) {
                                        armed = false
                                        onRevealChange(false)
                                        scope.launch {
                                            if (motion.reduced) offsetX.snapTo(0f)
                                            else offsetX.animateTo(0f, motion.springDefault())
                                        }
                                    } else {
                                        onCardClick()
                                    }
                                },
                                pressedScale = 0.985f,
                            )
                        } else {
                            base
                        }
                    }

            Box(modifier = cardModifier, content = content)
        }
    }
}

private val ACTION_BUTTON_SIZE = 44.dp
private const val OPEN_THRESHOLD = 0.45f
