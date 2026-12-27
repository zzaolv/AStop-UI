// AStop 液态形变单个浮层渲染器：测量内容、驱动弹簧进度，并将融球玻璃与内容几何锁定一致。
package com.zeaolv.astop.designsystem.morph

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader as AndroidShader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.zeaolv.astop.designsystem.components.GlassPopupDefaults
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardStyle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

/** 玻璃畸变系数（折射强度倍率）；AStop 无设置项，固定为 1。 */
private const val GLASS_DISTORTION = 1f

/** 水滴菜单完整开合时长（毫秒）。 */
private const val DROPLET_OPEN_MS = 340
private const val DROPLET_CLOSE_MS = 220

/** 高光角度（度）；与 `HighlightStyle.Default` 默认一致。 */
private const val HIGHLIGHT_ANGLE_DEG = 45f

private fun lerpF(start: Float, stop: Float, fraction: Float): Float =
    LiquidMorphGeometry.lerp(start, stop, fraction)

/**
 * 单个液态形变浮层的渲染器：SubcomposeLayout 同步测出内容尺寸，首帧无跳变；动画进度只在 绘制 / GraphicsLayer 阶段读取，全程不重组；按 CardStyle 与
 * API 版本切换三档渲染管线。
 */
@Composable
internal fun LiquidMorphOverlayItem(
    entry: LiquidMorphEntry,
    backdrop: Backdrop,
    hostTopLeftInWindow: Offset,
    onExited: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val colors = AStopTheme.colors
    val cardStyle = AStopTheme.cardStyle
    val materials = AStopTheme.materials
    val isDark = colors.isDark
    val glassDistortion = GLASS_DISTORTION
    val highlightAngleDeg = HIGHLIGHT_ANGLE_DEG

    // 系统"移除动画"：跳过形变，直接显示 / 关闭
    val animationsDisabled = AStopTheme.motion.reduced

    val progress = remember(entry.id) { Animatable(0f) }
    val mode = entry.effectiveMode()
    val isSqueeze = mode == LiquidMorphMode.SQUEEZE_MORPH
    val isDroplet = mode == LiquidMorphMode.DROPLET_BLOOM
    // 回程中重新打开时沿当前轨迹衔接，避免切回滴落形态。
    var returnFrom by remember(entry.id) { mutableStateOf(0f) }

    // 色彩与光学样式在组合层解析，绘制期复用
    val glassSurfaceTint = GlassPopupDefaults.containerColor()
    val glassBorderColor = GlassPopupDefaults.borderColor()
    val m3SurfaceColor = colors.surfaceContainerHigh.copy(alpha = 0.98f)
    val m3BorderColor = colors.outlineVariant.copy(alpha = 0.28f)
    val shadowColor = Color.Black.copy(alpha = if (isDark) 0.34f else 0.16f)
    // 整团收缩模式：母体胶囊材质，与弹层材质交叉过渡
    val hostGlassTint = colors.surface.copy(alpha = materials.liquidGlass.tintAlpha)
    val hostM3Tint = (if (isDark) colors.surfaceContainer else colors.surfaceContainerLow)
    // 重放母体前景快照时的包装图层（承载模糊/透明度）
    val fgWrapper = rememberGraphicsLayer()

    // 安全边距；仅弹窗避让 IME，避免菜单随键盘状态跳动
    val safeInsets =
        if (entry.presentation == LiquidMorphPresentation.DIALOG) {
            WindowInsets.safeDrawing.union(WindowInsets.ime)
        } else {
            WindowInsets.safeDrawing
        }
    val safeInsetsPx =
        SafeInsetsPx(
            left = safeInsets.getLeft(density, layoutDirection).toFloat(),
            top = safeInsets.getTop(density).toFloat(),
            right = safeInsets.getRight(density, layoutDirection).toFloat(),
            bottom = safeInsets.getBottom(density).toFloat(),
        )

    // 弹簧驱动展开（带轻微过冲）与可打断的临界阻尼收起
    LaunchedEffect(entry.visible, animationsDisabled) {
        if (isDroplet && entry.visible && progress.value == 0f) {
            returnFrom = 0f
        }
        val isMenuPresentation = entry.presentation == LiquidMorphPresentation.MENU
        if (entry.visible) {
            if (animationsDisabled) {
                progress.snapTo(1f)
            } else if (isDroplet) {
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec =
                        tween(
                            (DROPLET_OPEN_MS * (1f - progress.value)).roundToInt(),
                            easing = CubicBezierEasing(0.20f, 0.42f, 0.46f, 1f),
                        ),
                )
            } else {
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec =
                        spring(
                            dampingRatio = 0.8f,
                            stiffness =
                                when {
                                    isSqueeze -> 300f
                                    isMenuPresentation -> 500f
                                    else -> 380f
                                },
                            visibilityThreshold = 0.001f,
                        ),
                )
            }
        } else {
            if (animationsDisabled) {
                progress.snapTo(0f)
            } else if (isDroplet) {
                if (progress.value >= returnFrom) {
                    returnFrom = min(progress.value, LiquidMorphGeometry.DROPLET_SPHERE_END)
                }
                progress.animateTo(
                    targetValue = 0f,
                    animationSpec =
                        tween(
                            (DROPLET_CLOSE_MS * progress.value).roundToInt(),
                            easing = LinearEasing,
                        ),
                )
            } else {
                progress.animateTo(
                    targetValue = 0f,
                    animationSpec =
                        spring(
                            dampingRatio = 1f,
                            stiffness =
                                when {
                                    isSqueeze -> 600f
                                    isMenuPresentation -> 900f
                                    else -> 700f
                                },
                            visibilityThreshold = 0.002f,
                        ),
                )
            }
            onExited(entry.id)
        }
    }

    // 同步锚点桥接隐藏与图标渐隐状态（仅在布尔切换或进度变化时通知，避免重组宿主）
    LaunchedEffect(entry.id, entry.anchor, mode) {
        val anchor = entry.anchor ?: return@LaunchedEffect
        snapshotFlow { progress.value }
            .collectLatest { p ->
                val active = entry.visible || p > 0.004f
                anchor.setActiveState(active, p)
                // 水滴模式锚点照常绘制（平面不变形），只在边缘绘制接触点
                anchor.setBridgeHidden(!isDroplet && LiquidMorphGeometry.isBridging(mode, p))
            }
    }

    DisposableEffect(entry.id, entry.anchor) {
        onDispose {
            entry.anchor?.setBridgeHidden(false)
            entry.anchor?.setActiveState(false, 0f)
        }
    }

    // 拦截系统返回键触发倒放收起
    BackHandler(enabled = entry.visible && entry.dismissOnBackPress) {
        entry.onDismissRequest()
    }

    // 缓存单个 Path 用于内容裁剪，避免每帧分配
    val clipPathCache = remember(entry.id) { Path() }

    // 缓存本帧计算出的几何目标（同步由 SubcomposeLayout 更新，供绘制层读取）
    var latestTargetRect by remember(entry.id) { mutableStateOf(Rect.Zero) }
    var latestHostRect by remember(entry.id) { mutableStateOf<Rect?>(null) }
    var latestSpawnRect by remember(entry.id) { mutableStateOf<Rect?>(null) }
    var latestHostRadiusPx by remember(entry.id) { mutableStateOf(0f) }
    var latestSpawnRadiusPx by remember(entry.id) { mutableStateOf(0f) }

    val targetCornerRadiusPx = with(density) { entry.targetCornerRadius.toPx() }
    val offsetXPx = with(density) { entry.offset.x.toPx() }
    val offsetYPx = with(density) { entry.offset.y.toPx() }
    val gapPx = with(density) { if (isDroplet) 6.dp.toPx() else 8.dp.toPx() }
    val edgeMarginPx =
        with(density) {
            if (entry.presentation == LiquidMorphPresentation.DIALOG) 28.dp.toPx() else 12.dp.toPx()
        }
    val maxMetaballKPx =
        with(density) {
            when {
                isDroplet -> 8.dp.toPx()
                mode == LiquidMorphMode.EDGE_DRIP -> 18.dp.toPx()
                isSqueeze -> 16.dp.toPx()
                entry.presentation == LiquidMorphPresentation.MENU -> 34.dp.toPx()
                else -> 30.dp.toPx()
            }
        }
    val minDropPx = with(density) { if (isDroplet) 14.dp.toPx() else 24.dp.toPx() }
    val maxDropPx =
        with(density) {
            when {
                isSqueeze -> 72.dp.toPx()
                isDroplet -> 24.dp.toPx()
                else -> 56.dp.toPx()
            }
        }
    val useGlassRefraction = cardStyle == CardStyle.LiquidGlass
    val highlightAngleRad = LiquidMorphGeometry.degreesToRadians(highlightAngleDeg)

    fun returning(p: Float) = isDroplet && returnFrom > 0f && p <= returnFrom

    // 玻璃层与内容层共用同一份几何，保证矩形逐像素一致
    fun currentMorph(p: Float): Pair<Rect, Float>? {
        val target = latestTargetRect
        if (target.width < 1f || target.height < 1f) return null
        val hasAnchor = latestSpawnRect != null && latestHostRect != null
        // 整团收缩模式以整条母体胶囊（host）为起点，其余模式以触发点（spawn）为起点
        val spawn =
            (if (isSqueeze) latestHostRect else latestSpawnRect)
                ?: latestSpawnRect
                ?: Rect(
                    left = target.center.x - target.width * 0.39f,
                    top = target.center.y - target.height * 0.39f,
                    right = target.center.x + target.width * 0.39f,
                    bottom = target.center.y + target.height * 0.39f,
                )
        if (hasAnchor && returning(p)) {
            return LiquidMorphGeometry.computeDropletReturnRectAndRadius(
                spawn,
                target,
                p,
                returnFrom,
                minDropPx,
                maxDropPx,
            )
        }
        val spawnR =
            if (hasAnchor) {
                latestSpawnRadiusPx
            } else {
                (targetCornerRadiusPx * 1.25f).coerceAtMost(min(spawn.width, spawn.height) * 0.5f)
            }
        return LiquidMorphGeometry.computeMorphRectAndRadius(
            spawnRect = spawn,
            spawnRadiusPx = spawnR,
            targetRect = target,
            targetRadiusPx = targetCornerRadiusPx,
            progress = p,
            mode = if (hasAnchor) mode else LiquidMorphMode.CONTAINER_MORPH,
            minDropPx = minDropPx,
            maxDropPx = maxDropPx,
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 外部点击捕获 + 弹窗淡入遮罩（菜单 scrimAlpha == 0f，不绘制背景）
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .then(
                        if (entry.scrimAlpha > 0f) {
                            Modifier.graphicsLayer {
                                    alpha = entry.scrimAlpha * progress.value.coerceIn(0f, 1f)
                                }
                                .background(Color.Black)
                        } else {
                            Modifier
                        }
                    )
                    .pointerInput(entry.visible, entry.dismissOnClickOutside) {
                        if (!entry.dismissOnClickOutside) return@pointerInput
                        detectTapGestures {
                            if (entry.visible) {
                                entry.onDismissRequest()
                            }
                        }
                    }
        )

        // 融球玻璃层 + 目标内容布局层
        SubcomposeLayout(
            modifier =
                Modifier.fillMaxSize()
                    .drawMetaballBackdrop(backdrop = backdrop) {
                        val target = latestTargetRect
                        if (target.width < 1f || target.height < 1f)
                            return@drawMetaballBackdrop null

                        val p = progress.value
                        if (p <= 0.002f && !entry.visible) return@drawMetaballBackdrop null

                        val hasAnchor = latestSpawnRect != null && latestHostRect != null
                        // 整体形变类模式收尾：锚点一旦恢复就地绘制即停画玻璃，避免在复原的胶囊上多画几帧残团
                        if (
                            !entry.visible &&
                                hasAnchor &&
                                (isSqueeze || mode == LiquidMorphMode.CONTAINER_MORPH) &&
                                entry.anchor?.isForegroundCaptured() != true
                        ) {
                            return@drawMetaballBackdrop null
                        }
                        val (rectB, radiusB) = currentMorph(p) ?: return@drawMetaballBackdrop null
                        val effectiveSpawnRect =
                            latestSpawnRect
                                ?: Rect(
                                    left = target.center.x - target.width * 0.39f,
                                    top = target.center.y - target.height * 0.39f,
                                    right = target.center.x + target.width * 0.39f,
                                    bottom = target.center.y + target.height * 0.39f,
                                )
                        val effectiveSpawnRadius =
                            if (hasAnchor) {
                                latestSpawnRadiusPx
                            } else {
                                (targetCornerRadiusPx * 1.25f).coerceAtMost(
                                    min(effectiveSpawnRect.width, effectiveSpawnRect.height) * 0.5f
                                )
                            }
                        val effectiveHostRect = latestHostRect ?: effectiveSpawnRect
                        val effectiveHostRadius =
                            if (hasAnchor) latestHostRadiusPx else effectiveSpawnRadius

                        val squeeze = hasAnchor && isSqueeze
                        val shapes =
                            if (squeeze) {
                                LiquidMorphGeometry.computeSqueezeShapes(
                                    hostRect = effectiveHostRect,
                                    targetRect = target,
                                    targetRadiusPx = targetCornerRadiusPx,
                                    progress = p,
                                    maxKPx = maxMetaballKPx,
                                    maxDropPx = maxDropPx,
                                )
                            } else {
                                null
                            }

                        val returningBall = hasAnchor && returning(p)
                        val below = target.center.y >= effectiveSpawnRect.center.y
                        val dropletContact =
                            if (hasAnchor && isDroplet && !returningBall) {
                                LiquidMorphGeometry.computeDropletContactRectAndRadius(
                                    spawn = effectiveSpawnRect,
                                    target = target,
                                    p = p,
                                    minDropPx = minDropPx,
                                    maxDropPx = maxDropPx,
                                )
                            } else {
                                null
                            }

                        val clipAtAnchor = returningBall || dropletContact != null
                        val smoothK =
                            when {
                                shapes != null -> shapes.smoothK
                                dropletContact != null ->
                                    LiquidMorphGeometry.computeMetaballK(
                                        progress = p,
                                        hostRect = dropletContact.first,
                                        currentRect = rectB,
                                        maxKPx = maxMetaballKPx,
                                        mode = mode,
                                    )
                                isDroplet -> 0f
                                hasAnchor ->
                                    LiquidMorphGeometry.computeMetaballK(
                                        progress = p,
                                        hostRect = effectiveHostRect,
                                        currentRect = rectB,
                                        maxKPx = maxMetaballKPx,
                                        mode = mode,
                                    )
                                else -> 0f
                            }

                        // 桥接期间由融球层画母体胶囊；断开后立刻停画，减少 60%~80% GPU 填充面积。
                        // 非整体形变模式额外要求锚点已交出绘制，避免母体玻璃先于快照一帧盖住锚点
                        val enableA =
                            hasAnchor &&
                                when {
                                    shapes != null ->
                                        shapes.enableA &&
                                            p > 0.002f &&
                                            entry.anchor?.isForegroundCaptured() == true
                                    mode == LiquidMorphMode.CONTAINER_MORPH -> smoothK > 0.5f
                                    isDroplet -> dropletContact != null
                                    else ->
                                        LiquidMorphGeometry.isBridging(mode, p) &&
                                            entry.anchor?.isForegroundCaptured() == true
                                }
                        val rectA = shapes?.rectA ?: dropletContact?.first ?: effectiveHostRect
                        val radiusA =
                            shapes?.radiusA ?: dropletContact?.second ?: effectiveHostRadius

                        // 整团收缩模式从整条母体胶囊中心出发
                        val originRect = if (squeeze) effectiveHostRect else effectiveSpawnRect
                        val dx = target.center.x - originRect.center.x
                        val dy = target.center.y - originRect.center.y
                        // 仅在水珠形态飞行阶段轻度拉伸，展开为大尺寸卡片/菜单后迅速收敛为 1.0 保持方正利落
                        val stretchFade =
                            1f - LiquidMorphGeometry.smoothstep(0.42f, 0.78f, p.coerceIn(0f, 1f))
                        val rawStretch =
                            LiquidMorphGeometry.computeVelocityStretch(
                                vxPxPerSec = dx * progress.velocity,
                                vyPxPerSec = dy * progress.velocity,
                                maxStretch = if (hasAnchor) 1.10f else 1.03f,
                            )
                        val appliedStretch =
                            if (hasAnchor && (mode == LiquidMorphMode.EDGE_DRIP || isDroplet)) {
                                1f
                            } else {
                                1f + (rawStretch.stretch - 1f) * stretchFade
                            }

                        val distortion = glassDistortion.coerceIn(0.25f, 1.5f)
                        val isMenu = entry.presentation == LiquidMorphPresentation.MENU
                        // 整体形变模式下玻璃直接替代被隐藏的母体，不能淡入
                        val opacity =
                            when {
                                squeeze || (hasAnchor && mode == LiquidMorphMode.CONTAINER_MORPH) ->
                                    1f
                                hasAnchor && isDroplet ->
                                    LiquidMorphGeometry.smoothstep(0f, 0.09f, p)
                                hasAnchor -> LiquidMorphGeometry.smoothstep(0f, 0.06f, p)
                                else -> LiquidMorphGeometry.smoothstep(0f, 0.35f, p)
                            }

                        // 收缩阶段由母体胶囊材质过渡到弹层材质
                        val m =
                            if (squeeze) {
                                LiquidMorphGeometry.smoothstep(
                                    0f,
                                    LiquidMorphGeometry.SQUEEZE_PHASE,
                                    p,
                                )
                            } else {
                                1f
                            }
                        val popupBlurPx =
                            (if (isMenu) 14.dp.toPx() else 16.dp.toPx()) *
                                (if (!isDark) 1.1f else 0.9f)
                        val popupRefHeightPx =
                            (if (isMenu) 13.dp.toPx() else 16.dp.toPx()) * distortion
                        val popupRefAmountPx =
                            (if (isMenu) 22.dp.toPx() else 26.dp.toPx()) * distortion
                        val popupSaturation = if (isDark) 1.25f else 1.38f
                        val popupBrightness = if (isDark) 0.01f else 0.08f
                        val popupHighlight = if (isDark) 0.24f else 0.36f
                        val popupShadowRadius = if (isMenu) 14.dp.toPx() else 20.dp.toPx()
                        val popupShadowOffset = if (isMenu) 5.dp.toPx() else 8.dp.toPx()
                        val blurPx =
                            if (m < 1f) lerpF(1.5.dp.toPx() * distortion, popupBlurPx, m)
                            else popupBlurPx
                        val refHeightPx =
                            if (m < 1f) lerpF(12.dp.toPx() * distortion, popupRefHeightPx, m)
                            else popupRefHeightPx
                        val refAmountPx =
                            if (m < 1f) lerpF(18.dp.toPx() * distortion, popupRefAmountPx, m)
                            else popupRefAmountPx
                        val saturationV =
                            if (m < 1f) lerpF(1.10f, popupSaturation, m) else popupSaturation
                        val brightnessV =
                            if (m < 1f) lerpF(if (isDark) 0.015f else 0.035f, popupBrightness, m)
                            else popupBrightness
                        val highlightV =
                            if (m < 1f) lerpF(0.24f, popupHighlight, m) else popupHighlight
                        val shadowRadiusV =
                            if (m < 1f) lerpF(14.dp.toPx(), popupShadowRadius, m)
                            else popupShadowRadius
                        val shadowOffsetV =
                            if (m < 1f) lerpF(0f, popupShadowOffset, m) else popupShadowOffset
                        val shadowColorV =
                            if (m < 1f) lerpColor(Color.Black.copy(alpha = 0.14f), shadowColor, m)
                            else shadowColor
                        val popupTint = if (useGlassRefraction) glassSurfaceTint else m3SurfaceColor
                        val hostTint = if (useGlassRefraction) hostGlassTint else hostM3Tint
                        val tintV = if (m < 1f) lerpColor(hostTint, popupTint, m) else popupTint

                        MetaballRenderState(
                            rectA = rectA,
                            radiusAPx = radiusA,
                            enableA = enableA,
                            rectB = rectB,
                            radiusBPx = radiusB,
                            angleBRad = rawStretch.angleRad,
                            stretchB = appliedStretch,
                            dropDirection =
                                if (
                                    hasAnchor &&
                                        isDroplet &&
                                        p < LiquidMorphGeometry.DROPLET_SPHERE_SETTLED &&
                                        rectB.height > rectB.width + 0.001f
                                ) {
                                    if (below) 1f else -1f
                                } else 0f,
                            clipTop =
                                if (clipAtAnchor && below) effectiveSpawnRect.bottom else null,
                            clipBottom =
                                if (clipAtAnchor && !below) effectiveSpawnRect.top else null,
                            smoothKPx = smoothK,
                            useBackdropRefraction = useGlassRefraction,
                            blurRadiusPx = if (useGlassRefraction) blurPx else 0f,
                            refractionHeightPx = if (useGlassRefraction) refHeightPx else 0f,
                            refractionAmountPx = if (useGlassRefraction) refAmountPx else 0f,
                            edgeWidthPx = if (useGlassRefraction) 16.dp.toPx() else 0f,
                            chromaticAberration = if (useGlassRefraction) 0.9f * distortion else 0f,
                            saturation = saturationV,
                            brightness = brightnessV,
                            highlightAngleRad = highlightAngleRad,
                            highlightAlpha = highlightV,
                            surfaceTint = tintV,
                            borderColor =
                                if (useGlassRefraction) glassBorderColor else m3BorderColor,
                            borderWidthPx =
                                if (useGlassRefraction) 0.9.dp.toPx() else 0.75.dp.toPx(),
                            shadowColor = shadowColorV,
                            shadowRadiusPx = shadowRadiusV,
                            shadowOffsetYPx = shadowOffsetV,
                            fallbackOpacity = opacity,
                        )
                    }
                    .drawWithContent {
                        // 在融球玻璃之上、目标菜单内容之下，重放母体前景快照（零重复组合、零重影）。
                        // 以锚点的实际交出状态为准（与锚点绘制读同一状态），而非按进度重算，避免差一帧
                        val anchor = entry.anchor
                        val p = progress.value // 动画期间逐帧重绘
                        if (
                            anchor != null &&
                                mode != LiquidMorphMode.CONTAINER_MORPH &&
                                anchor.isForegroundCaptured()
                        ) {
                            val fgLayer = anchor.effectiveForegroundLayer()
                            val origin = anchor.effectiveForegroundTopLeftInWindow()
                            if (
                                origin.isSpecified &&
                                    fgLayer != null &&
                                    fgLayer.size.width > 0 &&
                                    fgLayer.size.height > 0
                            ) {
                                val localX = origin.x - hostTopLeftInWindow.x
                                val localY = origin.y - hostTopLeftInWindow.y
                                if (mode == LiquidMorphMode.SQUEEZE_MORPH) {
                                    // 收缩阶段：图标随胶囊收窄、变糊、淡出，并向水团方向轻微跟随
                                    val fg = LiquidMorphGeometry.computeSqueezeForeground(p)
                                    val hostRect = latestHostRect
                                    if (
                                        p < LiquidMorphGeometry.SQUEEZE_PHASE &&
                                            fg.alpha >= 0.01f &&
                                            hostRect != null
                                    ) {
                                        val pad = 12.dp.toPx()
                                        val fgW = fgLayer.size.width
                                        val fgH = fgLayer.size.height
                                        val wrapperSize =
                                            IntSize(
                                                fgW + (pad * 2f).roundToInt(),
                                                fgH + (pad * 2f).roundToInt(),
                                            )
                                        recordLayer(fgWrapper, wrapperSize) {
                                            translate(pad, pad) {
                                                scale(
                                                    fg.scaleX,
                                                    fg.scaleY,
                                                    pivot = Offset(fgW * 0.5f, fgH * 0.5f),
                                                ) {
                                                    drawLayer(fgLayer)
                                                }
                                            }
                                        }
                                        fgWrapper.alpha = fg.alpha
                                        val fgBlurPx = fg.blurDp * this.density
                                        fgWrapper.renderEffect =
                                            if (
                                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                                    fgBlurPx > 0.6f
                                            ) {
                                                BlurEffect(fgBlurPx, fgBlurPx, TileMode.Decal)
                                            } else {
                                                null
                                            }
                                        val blobCenter =
                                            currentMorph(p)?.first?.center ?: hostRect.center
                                        val followX = (blobCenter.x - hostRect.center.x) * fg.follow
                                        val followY = (blobCenter.y - hostRect.center.y) * fg.follow
                                        translate(localX - pad + followX, localY - pad + followY) {
                                            drawLayer(fgWrapper)
                                        }
                                    }
                                } else {
                                    translate(localX, localY) {
                                        drawLayer(fgLayer)
                                    }
                                }
                            }
                        }
                        drawContent()
                    }
        ) { constraints ->
            val windowSize = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())

            // 解析本地坐标系下的锚点矩形
            val anchor = entry.anchor
            val hostBoundsLocal = anchor?.effectiveHostBounds()?.translate(-hostTopLeftInWindow)
            val spawnBoundsLocal = anchor?.effectiveSpawnBounds()?.translate(-hostTopLeftInWindow)
            val hostRadiusPx = anchor?.effectiveHostCornerRadiusPx() ?: 0f
            val spawnRadiusPx = anchor?.effectiveSpawnCornerRadiusPx() ?: hostRadiusPx

            latestHostRect = hostBoundsLocal
            latestSpawnRect = spawnBoundsLocal
            latestHostRadiusPx = hostRadiusPx
            latestSpawnRadiusPx = spawnRadiusPx

            val availW =
                max(
                    1,
                    (windowSize.width - safeInsetsPx.left - safeInsetsPx.right - edgeMarginPx * 2f)
                        .roundToInt(),
                )
            val availH =
                max(
                    1,
                    (windowSize.height - safeInsetsPx.top - safeInsetsPx.bottom - edgeMarginPx * 2f)
                        .roundToInt(),
                )

            val minW =
                when {
                    entry.matchAnchorWidth && spawnBoundsLocal != null ->
                        max(entry.minWidth.roundToPx(), spawnBoundsLocal.width.roundToInt())
                    else -> entry.minWidth.roundToPx()
                }.coerceAtMost(availW)
            val maxW = entry.maxWidth.roundToPx().coerceIn(minW, availW)
            val maxH = (availH * entry.maxHeightFraction).roundToInt().coerceAtLeast(1)

            val contentConstraints =
                if (entry.presentation == LiquidMorphPresentation.DIALOG) {
                    Constraints(
                        minWidth = minW,
                        maxWidth = maxW,
                        minHeight = 0,
                        maxHeight = maxH,
                    )
                } else {
                    Constraints(
                        minWidth = minW,
                        maxWidth = maxW,
                        minHeight = 0,
                        maxHeight = maxH,
                    )
                }

            // 同步子组合测量目标内容，确保首帧即有精准 targetRect
            val contentPlaceables =
                subcompose("morph_content") {
                        Box(
                            modifier =
                                Modifier
                                    // 拦截点击防止穿透到背景遮罩
                                    .pointerInput(Unit) {
                                        detectTapGestures { /* consume */ }
                                    }
                                    // 先平移使内容对齐当前形变矩形（边缘下垂对齐贴锚边，其余对齐中心），与玻璃 rectB 锁死
                                    .graphicsLayer {
                                        val p = progress.value
                                        val cur =
                                            if (p < 0.998f || !entry.visible) currentMorph(p)
                                            else null
                                        if (cur != null) {
                                            val target = latestTargetRect
                                            val curRect = cur.first
                                            val dripSpawn = latestSpawnRect
                                            if (
                                                mode == LiquidMorphMode.EDGE_DRIP &&
                                                    dripSpawn != null
                                            ) {
                                                val growDown = target.center.y >= dripSpawn.center.y
                                                translationX = curRect.center.x - target.center.x
                                                translationY =
                                                    if (growDown) curRect.top - target.top
                                                    else curRect.bottom - target.bottom
                                            } else {
                                                translationX = curRect.center.x - target.center.x
                                                translationY = curRect.center.y - target.center.y
                                            }
                                        } else {
                                            translationX = 0f
                                            translationY = 0f
                                        }
                                    }
                                    // 在平移后的局部坐标内按当前形变矩形与圆角裁切内容
                                    .drawWithContent {
                                        val p = progress.value
                                        if (p >= 0.995f && entry.visible) {
                                            // 落定后仍按弹层自身圆角裁剪，避免内容（如侧滑行）画出弹层
                                            clipPathCache.rewind()
                                            clipPathCache.addRoundRect(
                                                RoundRect(
                                                    left = 0f,
                                                    top = 0f,
                                                    right = size.width,
                                                    bottom = size.height,
                                                    cornerRadius =
                                                        CornerRadius(
                                                            targetCornerRadiusPx,
                                                            targetCornerRadiusPx,
                                                        ),
                                                )
                                            )
                                            clipPath(clipPathCache) {
                                                this@drawWithContent.drawContent()
                                            }
                                            return@drawWithContent
                                        }
                                        val target = latestTargetRect
                                        val (curRect, curRadius) =
                                            currentMorph(p) ?: return@drawWithContent
                                        val dripSpawn = latestSpawnRect
                                        val tx: Float
                                        val ty: Float
                                        if (
                                            mode == LiquidMorphMode.EDGE_DRIP && dripSpawn != null
                                        ) {
                                            val growDown = target.center.y >= dripSpawn.center.y
                                            tx = curRect.center.x - target.center.x
                                            ty =
                                                if (growDown) curRect.top - target.top
                                                else curRect.bottom - target.bottom
                                        } else {
                                            tx = curRect.center.x - target.center.x
                                            ty = curRect.center.y - target.center.y
                                        }
                                        // 局部坐标原点对应 target 左上角平移 (tx, ty) 之后的位置
                                        val localRect =
                                            curRect.translate(
                                                -(target.left + tx),
                                                -(target.top + ty),
                                            )
                                        clipPathCache.rewind()
                                        clipPathCache.addRoundRect(
                                            RoundRect(
                                                left = localRect.left,
                                                top = localRect.top,
                                                right = localRect.right,
                                                bottom = localRect.bottom,
                                                cornerRadius = CornerRadius(curRadius, curRadius),
                                            )
                                        )
                                        clipPath(clipPathCache) {
                                            this@drawWithContent.drawContent()
                                        }
                                    }
                                    // 在裁切区内做模糊、淡入淡出与微缩放，不越出玻璃边缘
                                    .graphicsLayer {
                                        val p = progress.value
                                        val (blurDp, contentAlpha) =
                                            when {
                                                isSqueeze ->
                                                    LiquidMorphGeometry
                                                        .computeSqueezeContentTransition(
                                                            progress = p,
                                                            opening = entry.visible,
                                                        )
                                                isDroplet ->
                                                    LiquidMorphGeometry
                                                        .computeDropletContentTransition(
                                                            progress = p
                                                        )
                                                else ->
                                                    LiquidMorphGeometry
                                                        .computeMenuContentTransition(
                                                            progress = p,
                                                            opening = entry.visible,
                                                            maxBlurDp =
                                                                if (
                                                                    entry.presentation ==
                                                                        LiquidMorphPresentation.MENU
                                                                )
                                                                    5f
                                                                else 8f,
                                                        )
                                            }
                                        alpha = contentAlpha
                                        val dripGrowDown =
                                            latestSpawnRect?.let {
                                                latestTargetRect.center.y >= it.center.y
                                            } ?: true
                                        val isDrip =
                                            mode == LiquidMorphMode.EDGE_DRIP &&
                                                latestSpawnRect != null
                                        val contentScale =
                                            if (p < 0.998f || !entry.visible) {
                                                when {
                                                    isSqueeze ->
                                                        LiquidMorphGeometry.lerp(
                                                            0.86f,
                                                            1f,
                                                            LiquidMorphGeometry.smoothstep(
                                                                0.35f,
                                                                0.95f,
                                                                p,
                                                            ),
                                                        )
                                                    isDroplet ->
                                                        LiquidMorphGeometry.lerp(
                                                            0.88f,
                                                            1f,
                                                            LiquidMorphGeometry.smoothstep(
                                                                LiquidMorphGeometry
                                                                    .DROPLET_SPHERE_END,
                                                                0.96f,
                                                                p,
                                                            ),
                                                        )
                                                    isDrip ->
                                                        LiquidMorphGeometry.lerp(
                                                            0.96f,
                                                            1f,
                                                            LiquidMorphGeometry.smoothstep(
                                                                0.1f,
                                                                0.7f,
                                                                p,
                                                            ),
                                                        )
                                                    else ->
                                                        LiquidMorphGeometry.lerp(
                                                            0.92f,
                                                            1f,
                                                            LiquidMorphGeometry.smoothstep(
                                                                0.1f,
                                                                0.7f,
                                                                p,
                                                            ),
                                                        )
                                                }
                                            } else {
                                                1f
                                            }
                                        transformOrigin =
                                            if (isDrip) {
                                                TransformOrigin(0.5f, if (dripGrowDown) 0f else 1f)
                                            } else {
                                                TransformOrigin.Center
                                            }
                                        scaleX = contentScale
                                        scaleY = contentScale

                                        val blurPx = blurDp * this.density
                                        renderEffect =
                                            if (
                                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                                    blurPx > 0.6f
                                            ) {
                                                AndroidRenderEffect.createBlurEffect(
                                                        blurPx,
                                                        blurPx,
                                                        AndroidShader.TileMode.CLAMP,
                                                    )
                                                    .asComposeRenderEffect()
                                            } else {
                                                null
                                            }
                                    }
                        ) {
                            entry.content()
                            if (!entry.visible) {
                                // 退出动画期间吞掉剩余点击，避免重复触发回调
                                Box(
                                    modifier =
                                        Modifier.matchParentSize().pointerInput(Unit) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    event.changes.forEach { it.consume() }
                                                }
                                            }
                                        }
                                )
                            }
                        }
                    }
                    .map { it.measure(contentConstraints) }

            val measuredW = contentPlaceables.maxOfOrNull { it.width } ?: minW
            val measuredH = contentPlaceables.maxOfOrNull { it.height } ?: 1
            val measuredSize = Size(measuredW.toFloat(), measuredH.toFloat())

            val targetRect =
                when (entry.presentation) {
                    LiquidMorphPresentation.MENU -> {
                        val refAnchor =
                            (if (isSqueeze) hostBoundsLocal ?: spawnBoundsLocal
                            else spawnBoundsLocal ?: hostBoundsLocal)
                                ?: Rect(
                                    windowSize.width * 0.5f - 20f,
                                    safeInsetsPx.top + 16f,
                                    windowSize.width * 0.5f + 20f,
                                    safeInsetsPx.top + 56f,
                                )
                        LiquidMorphGeometry.computeMenuTargetRect(
                            anchorRect = refAnchor,
                            menuSize = measuredSize,
                            windowSize = windowSize,
                            safeInsets = safeInsetsPx,
                            offsetXPx = offsetXPx,
                            offsetYPx = offsetYPx,
                            // 整团收缩模式：菜单顶边与胶囊顶边齐平（盖住原位置）
                            verticalGapPx = if (isSqueeze) -refAnchor.height else gapPx,
                            edgeMarginPx = edgeMarginPx,
                            matchAnchorWidth = entry.matchAnchorWidth,
                        )
                    }
                    LiquidMorphPresentation.DIALOG -> {
                        LiquidMorphGeometry.computeDialogTargetRect(
                            dialogSize = measuredSize,
                            windowSize = windowSize,
                            safeInsets = safeInsetsPx,
                            horizontalMarginPx = edgeMarginPx,
                            verticalMarginPx = 16.dp.toPx(),
                        )
                    }
                }
            latestTargetRect = targetRect

            layout(constraints.maxWidth, constraints.maxHeight) {
                val tx = targetRect.left.roundToInt()
                val ty = targetRect.top.roundToInt()
                contentPlaceables.forEach { it.placeRelative(tx, ty) }
            }
        }
    }
}
