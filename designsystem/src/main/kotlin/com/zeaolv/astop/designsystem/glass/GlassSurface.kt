package com.zeaolv.astop.designsystem.glass

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardDensity
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.Contrast
import com.zeaolv.astop.designsystem.theme.LensSpec
import com.zeaolv.astop.designsystem.theme.LocalCardDensity
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Spacing

/** 当前页面的唯一取样层；由 `AStopPage` 提供，页面外为 `null`（此时玻璃降级为 Material 表面）。 */
val LocalLayerBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/** 一张卡片实际采用的渲染方案。 */
@Immutable data class GlassPlan(val style: CardStyle, val lens: Boolean)

/** 设备能力与风格回退的纯逻辑，便于 JVM 单元测试。 */
object GlassCapabilities {
    /** 透镜等着色器效果需要 Android 13+（API 33）。 */
    const val LENS_MIN_SDK = 33

    fun lensSupported(sdkInt: Int): Boolean = sdkInt >= LENS_MIN_SDK

    /**
     * 决定实际渲染方案：没有页面取样层（[hasBackdrop] 为 false）一律 Material； 液态玻璃在 Android 13+ 带透镜，Android 12（API
     * 31/32）只用 vibrancy + blur。
     */
    fun plan(requested: CardStyle, sdkInt: Int, hasBackdrop: Boolean): GlassPlan =
        when {
            !hasBackdrop || requested == CardStyle.Material -> GlassPlan(CardStyle.Material, false)
            requested == CardStyle.LiquidGlass ->
                GlassPlan(CardStyle.LiquidGlass, lensSupported(sdkInt))
            else -> GlassPlan(CardStyle.Glass, false)
        }

    /** 该尺寸能否放进一个离屏层。 */
    fun fitsLayer(width: Int, height: Int): Boolean = maxOf(width, height) <= LAYER_MAX_PX
}

/** 超过此边长（px）不画透镜。 */
private const val LENS_MAX_PX = 4096f

/** 超过此边长（px）不用 `drawBackdrop`：它把整张卡片连同内容放进离屏层，超出 GPU 纹理上限会整块变黑。 常见上限为 8192，留出外阴影的余量。 */
private const val LAYER_MAX_PX = 7680

/** 语义着色（彩色玻璃）叠在表面上的不透明度。 */
private const val TINT_STRENGTH = 0.72f

/** 语义着色不透明度低于此值视为淡着色，内容仍用 `onSurface`。 */
private const val SOFT_TINT_THRESHOLD = 0.5f

/**
 * 玻璃表面：按卡片风格选效果，并绘制保证文字对比度的半透明着色。
 * - 液态玻璃：vibrancy → blur → lens（顺序固定）+ 边缘高光 + 外阴影 + 内阴影；
 * - 玻璃：vibrancy → blur + 弱高光 + 发丝描边 + 外阴影，无透镜；
 * - Material / 无取样源：普通表面（浅色 `surfaceContainerLow`，深色 `surfaceContainer`）+ 描边 + 轻阴影。
 *
 * 背景为图片 / 视频（[LocalBackgroundKind] = `Media`）时用 `mediaTintAlpha`，否则用 `tintAlpha`。
 *
 * 性能：只从页面唯一取样层（[LocalLayerBackdrop]）取样；`effects / highlight / shadow / innerShadow / onDrawSurface`
 * 在组合阶段 `remember`，不逐帧重建；滚动降级状态 [LocalScrollDegradation] 在绘制阶段读取
 * （降级时关透镜、模糊减半），不触发重组。只有取样页面背景的卡片降级；取样滚动内容的悬浮玻璃 （顶栏按钮等）始终用完整效果，否则停下时会看到跳变。
 *
 * 尺寸超过 [GlassCapabilities.fitsLayer] 时不取样，只画同色的半透明表面与描边。
 *
 * @param shape 圆角形状。透镜要求圆角形状（`RoundedRectangularShape` 或 `CornerBasedShape`）。
 * @param style 卡片风格，默认取主题。
 * @param lensEnabled 是否允许透镜；非圆角形状传 `false`。
 * @param tint 语义着色（如主按钮）；[Color.Unspecified] 为中性表面色。alpha 低于 0.5 视为淡着色 （强度随 alpha 线性缩放，内容色仍为
 *   `onSurface`），否则内容色按对比度取黑 / 白。
 * @param backdrop 取样源；顶栏 / 底栏传 [LocalChromeBackdrop]。为 `null` 时回退为普通表面。
 * @param lens 覆盖材质默认的透镜参数（按钮 / 底栏用较小值）。
 * @param elevated 是否画外阴影。
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = Radii.card,
    style: CardStyle = AStopTheme.cardStyle,
    lensEnabled: Boolean = true,
    tint: Color = Color.Unspecified,
    backdrop: Backdrop? = LocalLayerBackdrop.current,
    lens: LensSpec? = null,
    elevated: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = AStopTheme.colors
    val dark = colors.isDark
    val hasTint = tint.isSpecified
    val contentColor =
        if (hasTint && tint.alpha >= SOFT_TINT_THRESHOLD) {
            Color(Contrast.bestOnColor(tint.copy(alpha = 1f).toArgb()))
        } else {
            colors.onSurface
        }
    val plan =
        remember(style, backdrop != null, lensEnabled) {
            val p = GlassCapabilities.plan(style, Build.VERSION.SDK_INT, backdrop != null)
            if (lensEnabled) p else p.copy(lens = false)
        }
    val spec = AStopTheme.materials.of(plan.style)

    if (backdrop == null || plan.style == CardStyle.Material) {
        val fallbackSpec = AStopTheme.materials.material
        val surfaceBase = if (dark) colors.surfaceContainer else colors.surfaceContainerLow
        // 卡片不透明度只作用于用户选的 Material 风格，无取样层的回退表面保持不透明
        val base =
            if (style == CardStyle.Material) {
                surfaceBase.copy(alpha = surfaceBase.alpha * AStopTheme.cardOpacity)
            } else {
                surfaceBase
            }
        val borderColor = if (dark) Color.White else colors.outline
        val shadowColor = Color.Black.copy(alpha = fallbackSpec.shadowAlpha)
        val tintLayer =
            if (hasTint) Modifier.background(tint.copy(alpha = TINT_STRENGTH * tint.alpha))
            else Modifier
        // 半透明卡片下阴影会透出成一团灰，不透明时才投影
        val opaque = style != CardStyle.Material || AStopTheme.cardOpacity >= 0.999f
        Box(
            modifier =
                modifier
                    .then(
                        if (elevated && opaque) {
                            Modifier.shadow(
                                elevation = 3.dp,
                                shape = shape,
                                clip = false,
                                ambientColor = shadowColor,
                                spotColor = shadowColor,
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clip(shape)
                    .background(base)
                    .then(tintLayer)
                    .border(0.8.dp, borderColor.copy(alpha = fallbackSpec.borderAlpha), shape)
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) { content() }
        }
        return
    }

    val kind = LocalBackgroundKind.current
    // 页面背景柔和，降级前后看不出差别；滚动内容则很明显，且这类玻璃面积小，降级也省不了多少
    val samplesPage = backdrop === LocalLayerBackdrop.current
    val scroll = if (samplesPage) LocalScrollDegradation.current else null
    val tintAlpha = if (kind == BackgroundKind.Media) spec.mediaTintAlpha else spec.tintAlpha
    val surfaceColor = colors.surface
    val effectiveLens = if (plan.lens) lens ?: spec.lens else null
    val isLiquid = plan.style == CardStyle.LiquidGlass

    val shapeProvider: () -> Shape = remember(shape) { { shape } }
    val effects: BackdropEffectScope.() -> Unit =
        remember(spec, effectiveLens, scroll) {
            {
                // 绘制阶段读取：滚动状态变化只触发重绘
                val degraded = scroll?.degraded == true
                // 未布局时跳过 blur / lens
                val laidOut = size.width > 0f && size.height > 0f
                val maxSide = maxOf(size.width, size.height)
                if (spec.vibrancy) vibrancy()
                val blurPx =
                    spec.blur.toPx() * if (degraded) ScrollDegradationPolicy.BLUR_FACTOR else 1f
                if (blurPx > 0f && laidOut) blur(blurPx)
                if (effectiveLens != null && !degraded && laidOut && maxSide <= LENS_MAX_PX) {
                    lens(
                        refractionHeight = effectiveLens.height.toPx(),
                        refractionAmount = effectiveLens.amount.toPx(),
                        depthEffect = effectiveLens.depthEffect,
                        chromaticAberration = effectiveLens.chromaticAberration,
                    )
                }
            }
        }
    val highlight: (() -> Highlight?)? =
        remember(spec.highlightAlpha) {
            if (spec.highlightAlpha <= 0f) {
                null
            } else {
                val instance =
                    Highlight(
                        width = 0.85.dp,
                        blurRadius = 0.5.dp,
                        alpha = spec.highlightAlpha,
                        style = HighlightStyle.Default(angle = 45f, falloff = 2f),
                    )
                val provider: () -> Highlight = { instance }
                provider
            }
        }
    val shadow: (() -> Shadow?)? =
        remember(elevated, spec.shadowAlpha) {
            if (!elevated) {
                null
            } else {
                val instance =
                    Shadow(
                        radius = 14.dp,
                        offset = DpOffset(0.dp, 4.dp),
                        color = Color.Black,
                        alpha = spec.shadowAlpha,
                    )
                val provider: () -> Shadow = { instance }
                provider
            }
        }
    val innerShadow: (() -> InnerShadow?)? =
        remember(isLiquid, dark) {
            if (!isLiquid) {
                null
            } else {
                val instance =
                    InnerShadow(
                        radius = 1.5.dp,
                        offset = DpOffset(0.dp, 0.5.dp),
                        color = Color.White,
                        alpha = if (dark) 0.10f else 0.35f,
                    )
                val provider: () -> InnerShadow = { instance }
                provider
            }
        }
    val onDrawSurface: DrawScope.() -> Unit =
        remember(surfaceColor, tintAlpha, tint) {
            {
                drawRect(surfaceColor.copy(alpha = tintAlpha))
                if (tint.isSpecified) {
                    drawRect(tint, blendMode = BlendMode.Hue)
                    drawRect(tint.copy(alpha = TINT_STRENGTH * tint.alpha))
                }
            }
        }
    val borderModifier =
        remember(spec.borderAlpha, shape) {
            if (spec.borderAlpha > 0f) {
                Modifier.border(
                    0.8.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = spec.borderAlpha),
                            Color.White.copy(alpha = spec.borderAlpha * 0.3f),
                        )
                    ),
                    shape,
                )
            } else {
                Modifier
            }
        }

    var oversized by remember { mutableStateOf(false) }
    val surfaceModifier =
        if (oversized) {
            val tintColor =
                if (hasTint) tint.copy(alpha = TINT_STRENGTH * tint.alpha) else Color.Transparent
            Modifier.background(surfaceColor.copy(alpha = tintAlpha), shape)
                .background(tintColor, shape)
        } else {
            Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = shapeProvider,
                effects = effects,
                highlight = highlight,
                shadow = shadow,
                innerShadow = innerShadow,
                onDrawSurface = onDrawSurface,
            )
        }

    Box(
        modifier =
            modifier
                .onSizeChanged { oversized = !GlassCapabilities.fitsLayer(it.width, it.height) }
                .then(surfaceModifier)
                .then(borderModifier)
                .clip(shape)
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) { content() }
    }
}

/** 按当前 [LocalCardDensity] 返回默认卡片内边距（标准 16/10 dp，紧凑 14/8 dp）。 */
@Composable
fun defaultCardPadding(): PaddingValues =
    when (LocalCardDensity.current) {
        CardDensity.Standard ->
            PaddingValues(
                horizontal = Spacing.CardPaddingHorizontal,
                vertical = Spacing.CardPaddingVertical,
            )
        CardDensity.Compact ->
            PaddingValues(
                horizontal = Spacing.CardPaddingCompactHorizontal,
                vertical = Spacing.CardPaddingCompactVertical,
            )
    }

/**
 * 卡片：[GlassSurface] + 黄金比例内边距 + 可选点击；卡片间距 [Spacing.CardGap]。
 *
 * @param onClick 非空时整张卡片可点击：按下缩放 0.985、弹簧回弹、触感反馈（[pressable]，无涟漪）。
 */
@Composable
fun AStopCard(
    modifier: Modifier = Modifier,
    shape: Shape = Radii.card,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = defaultCardPadding(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val surfaceModifier =
        if (onClick != null) modifier.pressable(onClick = onClick, pressedScale = 0.985f)
        else modifier
    GlassSurface(modifier = surfaceModifier, shape = shape) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}
