/*
 * AStop 玻璃浮层：统一的表层色 / 遮罩色 / 描边色（[GlassPopupDefaults]）、玻璃面板（[GlassPopupSurface]）
 * 与可从锚点液态流出的弹窗（[AnchoredDialog]）。
 */
package com.zeaolv.astop.designsystem.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.zeaolv.astop.designsystem.glass.BackgroundKind
import com.zeaolv.astop.designsystem.glass.GlassCapabilities
import com.zeaolv.astop.designsystem.glass.LocalBackgroundKind
import com.zeaolv.astop.designsystem.glass.LocalChromeBackdrop
import com.zeaolv.astop.designsystem.glass.LocalLayerBackdrop
import com.zeaolv.astop.designsystem.morph.LiquidMorphAnchor
import com.zeaolv.astop.designsystem.morph.LiquidMorphEntry
import com.zeaolv.astop.designsystem.morph.LiquidMorphMode
import com.zeaolv.astop.designsystem.morph.LiquidMorphPresentation
import com.zeaolv.astop.designsystem.morph.LocalLiquidMorphController
import com.zeaolv.astop.designsystem.morph.RegisterLiquidMorphOverlay
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.Radii
import java.util.UUID

/** 玻璃浮层的统一取值（表层色、遮罩色、描边色、默认形状），页面不要再复制这套颜色。 */
object GlassPopupDefaults {
    val DialogShape: Shape = Radii.dialog

    val MenuShape: Shape = Radii.medium

    /** 液态玻璃表层色（折射层之上的着色）。背景为图片 / 视频时略透一些。 */
    @Composable
    fun containerColor(): Color {
        val colors = AStopTheme.colors
        val pureBlack = colors.surface == Color.Black
        val media = LocalBackgroundKind.current == BackgroundKind.Media
        return if (colors.isDark) {
            if (pureBlack) Color.Black.copy(alpha = if (media) 0.68f else 0.90f)
            else Color(0xFF161618).copy(alpha = if (media) 0.62f else 0.86f)
        } else {
            Color(0xFFFAFAFA).copy(alpha = if (media) 0.74f else 0.88f)
        }
    }

    /** 底层遮罩色（折射层之下的不透明垫底）。 */
    @Composable
    fun shieldColor(): Color {
        val colors = AStopTheme.colors
        return if (colors.isDark) {
            if (colors.surface == Color.Black) Color.Black else Color(0xFF141416)
        } else {
            Color(0xFFF4F5F7)
        }
    }

    /** 外圈发丝描边色。 */
    @Composable
    fun borderColor(): Color =
        if (AStopTheme.colors.isDark) Color.White.copy(alpha = 0.16f)
        else Color.Black.copy(alpha = 0.09f)
}

/**
 * 统一的玻璃浮层容器。液态玻璃且有取样源（[LocalChromeBackdrop] / [LocalLayerBackdrop]）时为折射（API 33+）+ 模糊 + 高光，
 * 并向内部提供导出的取样层，让内部玻璃控件取样本面板；其他风格 / 无取样源回退为 Material 表面 + 发丝描边 + 阴影。
 */
@Composable
fun GlassPopupSurface(
    modifier: Modifier = Modifier,
    shape: Shape = GlassPopupDefaults.DialogShape,
    contentPadding: PaddingValues = PaddingValues(24.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AStopTheme.colors
    val backdrop = LocalChromeBackdrop.current ?: LocalLayerBackdrop.current
    val liquid = AStopTheme.cardStyle == CardStyle.LiquidGlass && backdrop != null

    if (liquid && backdrop != null) {
        val isDark = colors.isDark
        val exportedBackdrop = rememberLayerBackdrop()
        val shieldColor = GlassPopupDefaults.shieldColor()
        val containerColor = GlassPopupDefaults.containerColor()
        val borderColor = GlassPopupDefaults.borderColor()
        val lensSupported = GlassCapabilities.lensSupported(Build.VERSION.SDK_INT)

        Box(
            modifier =
                modifier
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { shape },
                        effects = {
                            colorControls(
                                brightness = if (!isDark) 0.15f else 0f,
                                saturation = 1.35f,
                            )
                            blur(if (!isDark) 16.dp.toPx() else 12.dp.toPx())
                            if (lensSupported) {
                                lens(
                                    16.dp.toPx(),
                                    32.dp.toPx(),
                                    depthEffect = true,
                                    chromaticAberration = true,
                                )
                            }
                        },
                        highlight = { Highlight.Plain },
                        exportedBackdrop = exportedBackdrop,
                        onDrawBehind = { drawRect(shieldColor) },
                        onDrawSurface = { drawRect(containerColor) },
                    )
                    .border(0.8.dp, borderColor, shape)
                    // 裁切内容到圆角，避免 contentPadding = 0 且内部滚动时内容溢出圆角
                    .clip(shape)
                    .padding(contentPadding)
        ) {
            CompositionLocalProvider(
                LocalLayerBackdrop provides exportedBackdrop,
                LocalChromeBackdrop provides null,
                LocalContentColor provides colors.onSurface,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = horizontalAlignment,
                    content = content,
                )
            }
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = colors.surfaceContainerHigh.copy(alpha = if (colors.isDark) 0.98f else 1f),
            contentColor = colors.onSurface,
            shadowElevation = 12.dp,
            border = BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.25f)),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(contentPadding),
                horizontalAlignment = horizontalAlignment,
                content = content,
            )
        }
    }
}

/**
 * 可从锚点液态融球流出的模态弹窗，带柔和压暗遮罩。
 * - 界面树里装了 `LiquidMorphHost` 时用单遍融球玻璃壳（不与 [GlassPopupSurface] 叠画双层模糊）， 带 [scrimAlpha]
 *   淡入遮罩、软键盘避让、返回键关闭，条件退出（`if (show) { AnchoredDialog }` 离开组合） 时也会完整倒放回流动画；有 [anchor]
 *   时从触发控件融球流出并融回，否则中心弹簧浮现 + 内容由模糊变清晰；
 * - "移除动画"时直接显示 / 关闭；
 * - 无宿主（Preview、截图测试）时回退为标准 `Dialog` + [GlassPopupSurface]。
 *
 * @param onDismissRequest 点击遮罩外或按返回键时请求关闭，调用方负责收起弹窗。
 * @param anchor 形变起点；`null` 时中心浮现。
 */
@Composable
fun AnchoredDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    anchor: LiquidMorphAnchor? = null,
    morphMode: LiquidMorphMode = LiquidMorphMode.BUD_DETACH,
    shape: Shape = GlassPopupDefaults.DialogShape,
    contentPadding: PaddingValues = PaddingValues(24.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    minWidth: Dp = 260.dp,
    maxWidth: Dp = 380.dp,
    maxHeightFraction: Float = 0.82f,
    scrimAlpha: Float = 0.28f,
    dismissOnClickOutside: Boolean = true,
    dismissOnBackPress: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val controller = LocalLiquidMorphController.current
    if (controller != null) {
        val entryId = remember { "dialog_${UUID.randomUUID()}" }
        val onSurface = AStopTheme.colors.onSurface
        RegisterLiquidMorphOverlay(
            entry =
                LiquidMorphEntry(
                    id = entryId,
                    visible = true,
                    presentation = LiquidMorphPresentation.DIALOG,
                    mode = morphMode,
                    anchor = anchor,
                    scrimAlpha = scrimAlpha,
                    targetCornerRadius = Radii.Sheet,
                    minWidth = minWidth,
                    maxWidth = maxWidth,
                    maxHeightFraction = maxHeightFraction,
                    dismissOnClickOutside = dismissOnClickOutside,
                    dismissOnBackPress = dismissOnBackPress,
                    onDismissRequest = onDismissRequest,
                    content = {
                        CompositionLocalProvider(
                            LocalContentColor provides onSurface,
                            LocalElasticButtons provides true,
                        ) {
                            Column(
                                modifier =
                                    modifier.fillMaxWidth().clip(shape).padding(contentPadding),
                                horizontalAlignment = horizontalAlignment,
                                content = content,
                            )
                        }
                    },
                )
        )
        return
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties =
            DialogProperties(
                dismissOnBackPress = dismissOnBackPress,
                dismissOnClickOutside = dismissOnClickOutside,
                usePlatformDefaultWidth = false,
            ),
    ) {
        CompositionLocalProvider(LocalElasticButtons provides true) {
            GlassPopupSurface(
                modifier =
                    modifier
                        .padding(horizontal = 24.dp)
                        .widthIn(min = minWidth, max = maxWidth)
                        .fillMaxWidth(),
                shape = shape,
                contentPadding = contentPadding,
                horizontalAlignment = horizontalAlignment,
                content = content,
            )
        }
    }
}
