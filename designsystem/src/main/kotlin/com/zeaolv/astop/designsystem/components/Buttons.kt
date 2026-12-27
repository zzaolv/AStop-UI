package com.zeaolv.astop.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.zeaolv.astop.designsystem.glass.GlassSurface
import com.zeaolv.astop.designsystem.glass.LocalChromeBackdrop
import com.zeaolv.astop.designsystem.glass.LocalLayerBackdrop
import com.zeaolv.astop.designsystem.glass.interactive.InteractiveHighlight
import com.zeaolv.astop.designsystem.interaction.PressIndication
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.interaction.touchOutset
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.LensSpec
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

private enum class ButtonKind {
    Primary,
    Secondary,
    Text,
    Danger,
}

/** 玻璃按钮的透镜参数：比卡片小，避免文字被折射得难以辨认。 */
private val GlassButtonLens = LensSpec(height = 12.dp, amount = 24.dp)

/** 禁用时玻璃按钮整体的不透明度。 */
private const val DISABLED_ALPHA = 0.45f

/** 按钮用弹性按压：按下鼓起、松手弹回。弹窗容器里为 true。 */
val LocalElasticButtons = staticCompositionLocalOf { false }

/** 弹性按压：按满时高度增加的量，宽度等比增加但不超过 [ElasticMaxWiden]。 */
private val ElasticGrow = 4.dp
private val ElasticMaxWiden = 12.dp

/** 手指拖动刚开始时按钮跟随的比例，越拖越慢。 */
private const val ELASTIC_FOLLOW = 0.05f

/** 弹性按压：按下鼓起，手指拖动时跟着偏移并朝拖动方向拉长，松手弹回。动画值在绘制阶段读取。 */
private fun Modifier.elasticPress(highlight: InteractiveHighlight): Modifier = graphicsLayer {
    val outset = Sizes.ButtonTouchOutset.toPx() * 2
    val width = (size.width - outset).coerceAtLeast(1f)
    val height = (size.height - outset).coerceAtLeast(1f)
    val grow = minOf(ElasticGrow.toPx() / height, ElasticMaxWiden.toPx() / width)
    val scale = 1f + grow * highlight.pressProgress
    val offset = highlight.offset
    val maxOffset = minOf(width, height)
    translationX = maxOffset * tanh(ELASTIC_FOLLOW * offset.x / maxOffset)
    translationY = maxOffset * tanh(ELASTIC_FOLLOW * offset.y / maxOffset)
    val angle = atan2(offset.y, offset.x)
    val longSide = maxOf(width, height)
    scaleX = scale + grow * abs(cos(angle) * offset.x / longSide) * minOf(width / height, 1f)
    scaleY = scale + grow * abs(sin(angle) * offset.y / longSide) * minOf(height / width, 1f)
}

@Composable
private fun ButtonLabel(text: String, icon: ImageVector?, compact: Boolean) {
    val typography = AStopTheme.typography
    val style =
        if (compact) typography.bodySmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium)
        else typography.titleSmall
    if (icon != null) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(if (compact) 14.dp else Sizes.IconMedium),
        )
        Spacer(Modifier.width(if (compact) 4.dp else 8.dp))
    }
    Text(
        text = text,
        style = style,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * 四种按钮共用的实现。常规尺寸 + 液态玻璃 / 玻璃风格 + 有取样源时：Primary / Danger 为彩色玻璃， Secondary 为中性玻璃，叠
 * [InteractiveHighlight]（玻璃风格无透镜）； 紧凑尺寸、Text、Material 风格或无取样源时为实心胶囊（或无底），不取样。按下时缩小，弹窗内改为
 * [elasticPress]。
 *
 * 占位高度不小于 [Sizes.MinTouch]，可点区域比可见图形四周各大 [Sizes.ButtonTouchOutset]；字体放大时按钮随之变高。
 */
@Composable
private fun AStopButton(
    kind: ButtonKind,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    icon: ImageVector?,
    compact: Boolean,
) {
    val colors = AStopTheme.colors
    val style = AStopTheme.cardStyle
    val backdrop = LocalLayerBackdrop.current
    val useGlass =
        !compact && kind != ButtonKind.Text && backdrop != null && style != CardStyle.Material
    val elastic = LocalElasticButtons.current && !AStopTheme.motion.reduced
    val highlight = if (useGlass || elastic) rememberPressHighlight() else null
    // 占位在最外层，调用方的修饰符（形变锚点等）对应可见图形
    val base =
        Modifier.minimumInteractiveComponentSize()
            .then(modifier)
            .touchOutset(Sizes.ButtonTouchOutset)
            .then(if (enabled && highlight != null) highlight.gestureModifier else Modifier)
            .then(if (elastic && highlight != null) Modifier.elasticPress(highlight) else Modifier)
            .pressable(
                onClick = onClick,
                enabled = enabled,
                pressedScale = if (elastic) 1f else 0.96f,
            )
            .padding(Sizes.ButtonTouchOutset)
            .heightIn(min = if (compact) Sizes.ButtonCompact else Sizes.ButtonRegular)

    if (useGlass && highlight != null) {
        val tint =
            when (kind) {
                ButtonKind.Primary -> colors.primary
                ButtonKind.Danger -> colors.danger
                else -> Color.Unspecified
            }
        GlassSurface(
            modifier = base.alpha(if (enabled) 1f else DISABLED_ALPHA),
            shape = Radii.full,
            tint = tint,
            lens = GlassButtonLens,
        ) {
            if (kind == ButtonKind.Secondary) {
                Box(Modifier.matchParentSize().background(colors.surface.copy(alpha = 0.5f)))
            }
            // 高光画在内容之下、与表面等大
            Box(Modifier.matchParentSize().then(highlight.modifier))
            Row(
                modifier =
                    Modifier.align(Alignment.Center)
                        .padding(horizontal = 20.dp, vertical = Spacing.Xs),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ButtonLabel(text, icon, compact = false)
            }
        }
        return
    }

    val container: Color
    val content: Color
    when (kind) {
        ButtonKind.Primary -> {
            container = colors.primary
            content = colors.onPrimary
        }
        ButtonKind.Danger -> {
            container = colors.danger
            content = colors.onDanger
        }
        ButtonKind.Secondary -> {
            container =
                if (!compact && style == CardStyle.Material) colors.surfaceContainerHigh
                else if (colors.isDark) Color.White.copy(alpha = 0.10f)
                else colors.onSurface.copy(alpha = 0.06f)
            content = colors.onSurface
        }
        ButtonKind.Text -> {
            container = Color.Transparent
            content = colors.primary
        }
    }
    val bg =
        when {
            kind == ButtonKind.Text -> Color.Transparent
            enabled -> container
            else -> colors.onSurface.copy(alpha = 0.12f)
        }
    val fg = if (enabled) content else colors.onSurface.copy(alpha = 0.38f)
    val pressLayer =
        when {
            highlight == null -> Modifier
            // 没有底色的文字按钮，按下时垫一层淡底，让形变看得出来
            kind == ButtonKind.Text ->
                Modifier.drawBehind {
                    val p = highlight.pressProgress.coerceIn(0f, 1f)
                    if (p > 0f) drawRect(fg.copy(alpha = TEXT_PRESSED_ALPHA * p))
                }
            else -> highlight.modifier
        }
    Row(
        modifier =
            base
                .clip(Radii.full)
                .background(bg)
                .then(pressLayer)
                .padding(
                    horizontal =
                        when {
                            compact -> 12.dp
                            kind == ButtonKind.Text -> 14.dp
                            else -> 20.dp
                        },
                    vertical = Spacing.Xs,
                ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides fg) {
            ButtonLabel(text, icon, compact)
        }
    }
}

/** 弹窗里的文字按钮按下时垫底色的不透明度。 */
private const val TEXT_PRESSED_ALPHA = 0.12f

@Composable
private fun rememberPressHighlight(): InteractiveHighlight {
    val scope = rememberCoroutineScope()
    val outset = with(LocalDensity.current) { Sizes.ButtonTouchOutset.toPx() }
    // 手势坐标以可点区域为准，高光画在可见图形上
    return remember(scope, outset) {
        InteractiveHighlight(scope) { _, offset -> offset - Offset(outset, outset) }
    }
}

/**
 * 实心主按钮：**一屏只放一个**，次要操作用 [SecondaryButton] / [TextButton]。液态玻璃风格下为彩色玻璃， Material 风格 / 无取样源 /
 * [compact] 为实心胶囊。宽度随文字，不要铺满整行。
 *
 * @param compact 紧凑尺寸（高 32 dp，占位仍 48 dp），不取样，适合列表行内。
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    compact: Boolean = false,
) {
    AStopButton(ButtonKind.Primary, text, onClick, modifier, enabled, icon, compact)
}

/** 次要按钮：中性玻璃 / 浅色填充。参数同 [PrimaryButton]。 */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    compact: Boolean = false,
) {
    AStopButton(ButtonKind.Secondary, text, onClick, modifier, enabled, icon, compact)
}

/** 文字按钮：最弱层级，无底，仅按压缩放，用于取消、了解更多等。参数同 [PrimaryButton]。 */
@Composable
fun TextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    compact: Boolean = false,
) {
    AStopButton(ButtonKind.Text, text, onClick, modifier, enabled, icon, compact)
}

/** 危险按钮：结束进程、清除数据等危险操作用危险色。**二次确认由调用方处理**（如先弹 `AStopDialog`）。参数同 [PrimaryButton]。 */
@Composable
fun DangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    compact: Boolean = false,
) {
    AStopButton(ButtonKind.Danger, text, onClick, modifier, enabled, icon, compact)
}

/**
 * 图标按钮：透明圆形，最小触控 48 dp，按下画淡高亮（无涟漪）。
 *
 * @param contentDescription 读屏描述；仅装饰性时才传 `null`。
 */
@Composable
fun AStopIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = LocalContentColor.current,
) {
    Box(
        modifier =
            modifier
                .size(Sizes.MinTouch)
                .alpha(if (enabled) 1f else 0.38f)
                .pressable(
                    onClick = onClick,
                    enabled = enabled,
                    role = Role.Button,
                    indication = PressIndication.Highlight,
                    shape = CircleShape,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(Sizes.IconLarge),
        )
    }
}

private val GlassIconButtonSize = 44.dp

/** 直径小，用较小的折射高度与强度。 */
private val GlassIconLens = LensSpec(height = 10.dp, amount = 20.dp)

/**
 * 玻璃图标按钮：44 dp 圆形液态玻璃（顶栏返回 / 操作），触控区 48 dp。 取样源默认取 [LocalChromeBackdrop]，没有则取页面背景层，都没有时回退为普通表面。
 *
 * @param contentDescription 读屏描述；仅装饰性时才传 `null`。
 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    backdrop: Backdrop? = LocalChromeBackdrop.current ?: LocalLayerBackdrop.current,
) {
    Box(
        modifier =
            modifier
                .size(Sizes.MinTouch)
                .alpha(if (enabled) 1f else DISABLED_ALPHA)
                .pressable(onClick = onClick, enabled = enabled, pressedScale = 0.92f),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            modifier = Modifier.size(GlassIconButtonSize),
            shape = Radii.full,
            backdrop = backdrop,
            lens = GlassIconLens,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.align(Alignment.Center).size(Sizes.IconLarge - 2.dp),
            )
        }
    }
}
