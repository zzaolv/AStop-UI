package com.zeaolv.astop.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zeaolv.astop.designsystem.morph.LiquidMorphHost
import com.zeaolv.astop.designsystem.morph.LocalLiquidMorphController
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.tnum

/** 入场起始缩放。 */
private const val DIALOG_START_SCALE = 0.92f

/** 入场内容起始模糊半径（dp）。 */
private const val DIALOG_START_BLUR_DP = 8f

/** 内容是否在对话框自己的窗口里；此时不能取样页面背景。 */
internal val LocalInDialogWindow = staticCompositionLocalOf { false }

/** 对话框是独立窗口，页面的形变宿主画在它下面：断开宿主，让菜单挂到对话框窗口上。 */
@Composable
private fun DialogWindowScope(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalLiquidMorphController provides null,
        LocalInDialogWindow provides true,
        LocalElasticButtons provides true,
        content = content,
    )
}

/**
 * 对话框的窗口、面板与入场动画，由 [AStopDialog] 与 [AStopDetailDialog] 共用。
 *
 * 入场为中心弹簧浮现（缩放 + 淡入），内容同时从模糊变清晰（`motion.springExpressive`）；
 * "移除动画"时直接显示。动画值在绘制阶段读取，不触发重组。同一时间最多一个对话框 / 形变浮层。
 */
@Composable
private fun DialogPanel(
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier,
    maxHeight: Dp = Dp.Unspecified,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AStopTheme.colors
    val motion = AStopTheme.motion
    val progress = remember { Animatable(if (motion.reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (motion.reduced) progress.snapTo(1f)
        else progress.animateTo(1f, motion.springExpressive())
    }
    val panelColor =
        if (colors.isDark) colors.surfaceContainerHigh.copy(alpha = 0.98f)
        else colors.surfaceContainerHigh
    val shape = Radii.dialog
    val dismiss by rememberUpdatedState(onDismissRequest)

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        DialogWindowScope {
            Column(
                modifier =
                    modifier
                        // 四周留白属于对话框窗口，点它也要按点外部关闭
                        .pointerInput(Unit) { detectTapGestures { dismiss() } }
                        .padding(horizontal = Spacing.Xxl, vertical = Spacing.Xl)
                        .pointerInput(Unit) { detectTapGestures {} }
                        .sizeIn(maxWidth = 360.dp, maxHeight = maxHeight)
                        .fillMaxWidth()
                        .graphicsLayer {
                            val p = progress.value
                            val scale = DIALOG_START_SCALE + (1f - DIALOG_START_SCALE) * p
                            scaleX = scale
                            scaleY = scale
                            alpha = p.coerceIn(0f, 1f)
                        }
                        .shadow(
                            elevation = 24.dp,
                            shape = shape,
                            clip = false,
                            ambientColor =
                                Color.Black.copy(alpha = if (colors.isDark) 0.5f else 0.25f),
                            spotColor =
                                Color.Black.copy(alpha = if (colors.isDark) 0.5f else 0.25f),
                        )
                        .clip(shape)
                        .background(panelColor)
                        .border(
                            0.8.dp,
                            (if (colors.isDark) Color.White else colors.outline).copy(
                                alpha = if (colors.isDark) 0.10f else 0.35f
                            ),
                            shape,
                        )
                        .semantics { paneTitle = title }
                        // 内容从模糊变清晰，半径在绘制阶段随进度变化
                        .graphicsLayer {
                            val radius =
                                DIALOG_START_BLUR_DP.dp.toPx() *
                                    (1f - progress.value).coerceIn(0f, 1f)
                            renderEffect =
                                if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Decal)
                                else null
                        }
                        .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = content,
            )
        }
    }
}

private val dialogTitleStyle: TextStyle
    @Composable
    @ReadOnlyComposable
    get() = AStopTheme.typography.title.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold)

/**
 * 自绘对话框，`Dialog(usePlatformDefaultWidth = false)` 内一张 [Radii.dialog] 圆角面板。 危险操作二次确认时在
 * [confirmButton] 放 [DangerButton]、取消放 [TextButton]，确认逻辑由调用方处理。
 *
 * @param icon 可选的顶部装饰图标，含义由标题表达。
 */
@Composable
fun AStopDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: ImageVector? = null,
    text: (@Composable () -> Unit)? = null,
) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    DialogPanel(onDismissRequest, title, modifier) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.height(12.dp))
        }
        Text(
            text = title,
            style = dialogTitleStyle,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        if (text != null) {
            Spacer(Modifier.height(10.dp))
            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                ProvideTextStyle(typography.body.copy(textAlign = TextAlign.Center)) {
                    // 矮窗口（横屏）放不下时正文滚动，按钮保持可见
                    Box(
                        Modifier.weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center,
                    ) {
                        text()
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        if (dismissButton != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    dismissButton()
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    confirmButton()
                }
            }
        } else {
            Box(Modifier.align(Alignment.End)) { confirmButton() }
        }
    }
}

/** [AStopDetailDialog] 面板的最大高度：正文再长，上下也留出能看到页面、可点按关闭的空白。 */
private val DetailDialogMaxHeight = 640.dp

/** 正文还能继续滚动时，边缘渐隐的高度。 */
private val DetailFadeLength = 24.dp

/**
 * 说明较长的对话框（如新版本提醒）：标题与正文左对齐，正文放不下时在面板内滚动，还有内容的一侧渐隐；操作固定在底部，始终可见。
 *
 * 底部操作靠右排成一行：先是 [secondaryButtons]（用 [TextButton]），最右为唯一的实心主按钮；放不下时换行。
 *
 * @param subtitle 标题下的一行次要信息。
 * @param action 标题右侧的图标操作，如 [AStopIconButton]。
 */
@Composable
fun AStopDetailDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
    secondaryButtons: List<@Composable () -> Unit> = emptyList(),
    content: (@Composable () -> Unit)? = null,
) {
    val colors = AStopTheme.colors
    DialogPanel(onDismissRequest, title, modifier, DetailDialogMaxHeight) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                Text(
                    text = title,
                    style = dialogTitleStyle,
                    color = colors.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = AStopTheme.typography.bodySmall.tnum(),
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            if (action != null) {
                // 图标按钮的触控区比图标大，外移后图标与正文右缘对齐
                Box(Modifier.offset(x = (Sizes.MinTouch - Sizes.IconLarge) / 2)) { action() }
            }
        }
        if (content != null) {
            val scroll = rememberScrollState()
            Spacer(Modifier.height(Spacing.Lg))
            Box(
                Modifier.weight(1f, fill = false)
                    .fillMaxWidth()
                    .fadingEdges(scroll)
                    .verticalScroll(scroll)
            ) {
                content()
            }
        }
        Spacer(Modifier.height(Spacing.Lg))
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm, Alignment.End),
        ) {
            secondaryButtons.forEach { it() }
            confirmButton()
        }
    }
}

/** 还能向上 / 向下滚动时，对应边缘渐隐；接近尽头时渐隐随之收短。滚动位置在绘制阶段读取。 */
private fun Modifier.fadingEdges(scroll: ScrollState): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}
    .drawWithContent {
        drawContent()
        val length = DetailFadeLength.toPx()
        val top = scroll.value.toFloat().coerceAtMost(length)
        val bottom = (scroll.maxValue - scroll.value).toFloat().coerceIn(0f, length)
        if (top > 0f) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, top),
                size = Size(size.width, top),
                blendMode = BlendMode.DstIn,
            )
        }
        if (bottom > 0f) {
            val start = size.height - bottom
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Black, Color.Transparent),
                    start,
                    size.height,
                ),
                topLeft = Offset(0f, start),
                size = Size(size.width, bottom),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/**
 * 底部弹层：顶部圆角（[Radii.sheetTop]），自定义拖拽把手。
 *
 * @param sheetState 需要跳过半展开时，传入 `skipStates` 含 `SheetValue.PartiallyExpanded` 的状态。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AStopBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AStopTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = Radii.sheetTop,
        containerColor = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        dragHandle = {
            Box(
                Modifier.padding(vertical = 10.dp)
                    .size(width = 36.dp, height = 5.dp)
                    .background(colors.onSurfaceVariant.copy(alpha = 0.4f), Radii.full)
            )
        },
        content = {
            LiquidMorphHost(
                modifier = Modifier.fillMaxWidth(),
                fillMaxSize = false,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().background(colors.surfaceContainerHigh),
                    content = content,
                )
            }
        },
    )
}
