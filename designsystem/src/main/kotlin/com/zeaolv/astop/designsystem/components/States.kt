package com.zeaolv.astop.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Spacing

/** 轨道 / 软底的不透明度。 */
private const val TRACK_ALPHA = 0.14f

/** 入场动效：淡入 + 轻微上移与放大，弹簧收尾；"移除动画"时直接显示。动画值在绘制阶段读取。 */
@Composable
private fun Modifier.stateEntrance(): Modifier {
    val reduced = AStopTheme.motion.reduced
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) {
        if (reduced) {
            progress.snapTo(1f)
        } else {
            progress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 300f))
        }
    }
    return graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * 12.dp.toPx()
        val s = 0.96f + 0.04f * p
        scaleX = s
        scaleY = s
    }
}

/** 空态与错误态共用的版式。 */
@Composable
private fun StatePlaceholder(
    title: String,
    modifier: Modifier,
    body: String?,
    icon: ImageVector?,
    iconTint: Color,
    action: (@Composable () -> Unit)?,
) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .stateEntrance()
                .padding(vertical = Spacing.Xxl, horizontal = Spacing.Xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        // 调用方传 fillMaxSize 时内容垂直居中
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs, Alignment.CenterVertically),
    ) {
        if (icon != null) {
            Box(
                modifier =
                    Modifier.size(64.dp)
                        .clip(CircleShape)
                        .background(iconTint.copy(alpha = TRACK_ALPHA)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(32.dp),
                )
            }
            Spacer(Modifier.height(Spacing.Sm))
        }
        Text(
            text = title,
            style = typography.title,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
        )
        if (body != null) {
            Text(
                text = body,
                style = typography.body,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (action != null) {
            Spacer(Modifier.height(Spacing.Sm))
            action()
        }
    }
}

/** 空态：软色圆底图标 + 标题 + 正文 + 可选操作，居中，带入场动效。 */
@Composable
fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    icon: ImageVector? = null,
    action: (@Composable () -> Unit)? = null,
) {
    StatePlaceholder(title, modifier, body, icon, AStopTheme.colors.primary, action)
}

/** 加载态：圆形不确定进度（沿用 Material，循环动画由其自身管理）+ 可选说明，居中，带入场动效。 */
@Composable
fun LoadingState(modifier: Modifier = Modifier, message: String? = null) {
    val colors = AStopTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .stateEntrance()
                .padding(vertical = Spacing.Xxl, horizontal = Spacing.Xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.Md, Alignment.CenterVertically),
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(28.dp),
            color = colors.primary,
            strokeWidth = 3.dp,
            trackColor = Color.Transparent,
            strokeCap = StrokeCap.Round,
        )
        if (message != null) {
            Text(
                text = message,
                style = AStopTheme.typography.body,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 线性进度条：胶囊轨道 + 圆头进度。[progress]（0..1）在绘制阶段读取，变化只重绘不重组。 */
@Composable
fun AStopLinearProgress(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = AStopTheme.colors.primary,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(progress().coerceIn(0f, 1f), 0f..1f)
                }
                .drawBehind {
                    drawRect(color.copy(alpha = TRACK_ALPHA))
                    val fraction = progress().coerceIn(0f, 1f)
                    if (fraction > 0f) {
                        // 进度太小时至少画出一个圆头，避免看不见
                        val width = (size.width * fraction).coerceAtLeast(size.height)
                        drawRoundRect(
                            color = color,
                            size = Size(width, size.height),
                            cornerRadius = CornerRadius(size.height / 2f),
                        )
                    }
                }
    )
}

/** 占位块底色的不透明度、呼吸到的最低值与半个周期。 */
private const val SKELETON_ALPHA = 0.08f
private const val SKELETON_DIM = 0.5f
private const val SKELETON_BREATH_MS = 900

/** 占位文字条占行高的比例。 */
private const val SKELETON_LINE_RATIO = 0.65f

/** 加载占位块：柔色底 + 轻微明暗呼吸，"移除动画"时静止。动画值在绘制阶段读取。 */
@Composable
fun SkeletonBlock(modifier: Modifier = Modifier, shape: Shape = Radii.extraSmall) {
    val color = AStopTheme.colors.onSurface.copy(alpha = SKELETON_ALPHA)
    val pulse: State<Float>? =
        if (AStopTheme.motion.reduced) {
            null
        } else {
            rememberInfiniteTransition(label = "skeleton")
                .animateFloat(
                    initialValue = 1f,
                    targetValue = SKELETON_DIM,
                    animationSpec =
                        infiniteRepeatable(tween(SKELETON_BREATH_MS), RepeatMode.Reverse),
                    label = "skeletonAlpha",
                )
        }
    Box(modifier.graphicsLayer { alpha = pulse?.value ?: 1f }.background(color, shape))
}

/** 一行文字的占位，外框高度等于 [style] 的行高。 */
@Composable
fun SkeletonLine(style: TextStyle, modifier: Modifier = Modifier, widthFraction: Float = 1f) {
    val height = with(LocalDensity.current) { style.lineHeight.toDp() }
    Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.CenterStart) {
        SkeletonBlock(Modifier.fillMaxWidth(widthFraction).height(height * SKELETON_LINE_RATIO))
    }
}

/** 「图标 + 两行文字」的列表占位行，不含卡片；[extra] 追加在两行文字之下。 */
@Composable
fun SkeletonListRow(
    iconSize: Dp,
    modifier: Modifier = Modifier,
    iconShape: Shape = Radii.icon(iconSize),
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    lineSpacing: Dp = 0.dp,
    trailing: (@Composable () -> Unit)? = null,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    val typography = AStopTheme.typography
    Row(modifier.fillMaxWidth(), verticalAlignment = verticalAlignment) {
        SkeletonBlock(Modifier.size(iconSize), iconShape)
        Spacer(Modifier.width(Spacing.Md))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(lineSpacing)) {
            SkeletonLine(typography.titleSmall, widthFraction = 0.45f)
            SkeletonLine(typography.bodySmall, widthFraction = 0.7f)
            extra()
        }
        if (trailing != null) {
            Spacer(Modifier.width(Spacing.Sm))
            trailing()
        }
    }
}

/** 一组占位：读屏只读到 [description]（「正在加载」），为 null 时整组不读。 */
@Composable
fun SkeletonGroup(
    description: String?,
    modifier: Modifier = Modifier,
    spacing: Dp = Spacing.CardGap,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier.fillMaxWidth().clearAndSetSemantics {
                if (description != null) contentDescription = description
            },
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}
