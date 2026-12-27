package com.zeaolv.astop.designsystem.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.BackgroundType

/**
 * 背景种类，供 [GlassSurface] 选着色强度：流光 / 纯色颜色可控，用较低的 `tintAlpha`； 图片 / 视频内容不可控，用较高的 `mediaTintAlpha`（按黑 /
 * 白最坏情况保证对比度）。
 */
enum class BackgroundKind {
    /** 流光：强调色生成的静态光斑。 */
    Ambient,
    /** 纯色。 */
    Solid,
    /** 图片 / 视频。 */
    Media,
}

/** 当前页面的背景种类；由 [AStopPage] 提供，页面外默认 [BackgroundKind.Ambient]。 */
val LocalBackgroundKind = compositionLocalOf { BackgroundKind.Ambient }

/** 图片 / 视频背景上叠的轻微压暗（浅色 / 深色），增强玻璃可读性。 */
private const val MEDIA_DIM_LIGHT = 0.06f
private const val MEDIA_DIM_DARK = 0.16f

/**
 * 页面容器，也是页面级唯一取样层：
 *
 * ```
 * Box
 * ├─ Box(layerBackdrop)   // 背景层：底色 + 流光 / 图片 / 视频；被取样
 * └─ content              // 顶栏、卡片、底栏……从背景层取样
 * ```
 *
 * 卡片与背景层是兄弟节点，所以卡片之间不互相取样，卡片内部也不再建背景层。`LayerBackdrop` 与 [ScrollDegradationState] 通过
 * CompositionLocal（[LocalLayerBackdrop]、[LocalScrollDegradation]、 [LocalBackgroundKind]）交给子组件。顶栏 /
 * 底栏要折射滚到下面的内容时，在页面内用 [GlassChromeLayer]。
 *
 * 底色画在取样层内，让页面和玻璃同时使用当前主题底色。流光光斑的颜色已含峰值不透明度，`drawWithCache` 缓存 Brush，仅尺寸或颜色变化时重建。
 *
 * @param background 背景类型；默认取主题外观。
 * @param mediaBackground 图片 / 视频背景的接入点。设计系统不依赖图片或播放器库，由 App 在这里放 `AsyncImage` 或带 `TextureView` 的
 *   `AndroidView`（帧进入视图渲染管线后才能被取样）。传入的 `modifier` 已含填满、 不透明度与模糊；`Solid` / `Ambient`
 *   时不调用。视频播放器应随页面生命周期创建与释放，退到后台立即暂停。 图片 / 视频背景之上会再叠一层轻微压暗。
 * @param content 页面内容，位于取样层之上。
 */
@Composable
fun AStopPage(
    modifier: Modifier = Modifier,
    background: BackgroundType = AStopTheme.appearance.background,
    mediaBackground: @Composable (type: BackgroundType, modifier: Modifier) -> Unit = { _, _ -> },
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = AStopTheme.colors
    val backdrop = rememberLayerBackdrop()
    val scrollDegradation = remember { ScrollDegradationState() }
    val ambientModifier =
        remember(colors.ambientA, colors.ambientB, colors.ambientC) {
            Modifier.fillMaxSize().ambientSpots(colors.ambientA, colors.ambientB, colors.ambientC)
        }
    val kind =
        when (background) {
            BackgroundType.Ambient -> BackgroundKind.Ambient
            BackgroundType.Solid -> BackgroundKind.Solid
            is BackgroundType.Image,
            is BackgroundType.Video -> BackgroundKind.Media
        }

    CompositionLocalProvider(
        LocalLayerBackdrop provides backdrop,
        LocalScrollDegradation provides scrollDegradation,
        LocalBackgroundKind provides kind,
    ) {
        Box(modifier = modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier.fillMaxSize().layerBackdrop(backdrop).background(colors.background)
            ) {
                when (background) {
                    BackgroundType.Solid -> Unit
                    BackgroundType.Ambient -> Box(ambientModifier)
                    is BackgroundType.Image -> {
                        mediaBackground(
                            background,
                            mediaModifier(background.opacity, background.blurDp),
                        )
                        MediaDim(colors.isDark)
                    }
                    is BackgroundType.Video -> {
                        mediaBackground(
                            background,
                            mediaModifier(background.opacity, background.blurDp),
                        )
                        MediaDim(colors.isDark)
                    }
                }
            }
            content()
        }
    }
}

@Composable
private fun MediaDim(dark: Boolean) {
    val alpha = if (dark) MEDIA_DIM_DARK else MEDIA_DIM_LIGHT
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = alpha)))
}

/**
 * 流光光斑：3 个静态径向渐变，从峰值（颜色已含 alpha）线性降到 0。
 *
 * | 光斑  | 圆心（相对宽高）     | 半径       |
 * |-----|--------------|----------|
 * | A   | (0.10, 0.06) | 0.85 × 宽 |
 * | B   | (1.00, 0.38) | 0.75 × 宽 |
 * | C   | (0.20, 0.92) | 0.90 × 宽 |
 */
private fun Modifier.ambientSpots(a: Color, b: Color, c: Color): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    fun spot(color: Color, cx: Float, cy: Float, radius: Float): Brush {
        val center = Offset(w * cx, h * cy)
        return Brush.radialGradient(
            colors = listOf(color, color.copy(alpha = 0f)),
            center = center,
            radius = radius.coerceAtLeast(1f),
        )
    }
    val brushA = spot(a, 0.10f, 0.06f, w * 0.85f)
    val brushB = spot(b, 1.00f, 0.38f, w * 0.75f)
    val brushC = spot(c, 0.20f, 0.92f, w * 0.90f)
    onDrawBehind {
        drawRect(brushA)
        drawRect(brushB)
        drawRect(brushC)
    }
}

@Composable
private fun mediaModifier(opacity: Float, blurDp: Float): Modifier =
    remember(opacity, blurDp) {
        val base =
            Modifier.fillMaxSize().graphicsLayer {
                alpha = opacity.coerceIn(0f, 1f)
            }
        if (blurDp > 0f) base.blur(blurDp.dp) else base
    }
