/*
 * AStop 液态融球渲染管线，基于 Kyant0/AndroidLiquidGlass（Copyright 2025 Kyant，Apache-2.0）与
 * `io.github.kyant0:backdrop:2.0.1` 的公开 API；`recordLayer` 与着色器缓存在本文件内实现，
 * 着色器字符串在 [MetaballShaders.kt]。
 */
package com.zeaolv.astop.designsystem.morph

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint as AndroidPaint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toIntSize
import com.kyant.backdrop.Backdrop
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** 融球形变单帧渲染状态，全部为宿主画布像素坐标，绘制阶段读取不重组。 */
@Immutable
internal data class MetaballRenderState(
    val rectA: Rect,
    val radiusAPx: Float,
    val enableA: Boolean,
    val rectB: Rect,
    val radiusBPx: Float,
    val angleBRad: Float = 0f,
    val stretchB: Float = 1f,
    val dropDirection: Float = 0f,
    val clipTop: Float? = null,
    val clipBottom: Float? = null,
    val smoothKPx: Float = 0f,
    val useBackdropRefraction: Boolean = true,
    val blurRadiusPx: Float = 0f,
    val refractionHeightPx: Float = 0f,
    val refractionAmountPx: Float = 0f,
    val edgeWidthPx: Float = 0f,
    val chromaticAberration: Float = 0.8f,
    val saturation: Float = 1.35f,
    val brightness: Float = 0f,
    val highlightAngleRad: Float = 0.7853982f,
    val highlightAlpha: Float = 0.28f,
    val surfaceTint: Color = Color.Transparent,
    val borderColor: Color = Color.Transparent,
    val borderWidthPx: Float = 1f,
    val shadowColor: Color = Color.Black.copy(alpha = 0.2f),
    val shadowRadiusPx: Float = 0f,
    val shadowOffsetYPx: Float = 0f,
    val fallbackOpacity: Float = 1f,
)

/**
 * 在紧致包围盒内绘制双圆角矩形液态融球：
 * - API 33+ 且 `useBackdropRefraction`：基于 [backdrop] 单遍模糊 + AGSL 折射、色散、传感器高光与跨脖子柔影；
 * - API 33+ 且不折射（如 Material 3）：不捕获 Backdrop，直接用 `RuntimeShader` 画纯色融球与阴影；
 * - API 31–32：回退为普通圆角矩形。
 */
internal fun Modifier.drawMetaballBackdrop(
    backdrop: Backdrop,
    stateProvider: Density.() -> MetaballRenderState?,
): Modifier = this then MetaballBackdropElement(backdrop, stateProvider)

private class MetaballBackdropElement(
    val backdrop: Backdrop,
    val stateProvider: Density.() -> MetaballRenderState?,
) : ModifierNodeElement<MetaballBackdropNode>() {

    override fun create(): MetaballBackdropNode {
        return MetaballBackdropNode(backdrop, stateProvider)
    }

    override fun update(node: MetaballBackdropNode) {
        node.backdrop = backdrop
        node.stateProvider = stateProvider
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "drawMetaballBackdrop"
        properties["backdrop"] = backdrop
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MetaballBackdropElement) return false
        if (backdrop != other.backdrop) return false
        if (stateProvider != other.stateProvider) return false
        return true
    }

    override fun hashCode(): Int {
        var result = backdrop.hashCode()
        result = 31 * result + stateProvider.hashCode()
        return result
    }
}

private class MetaballBackdropNode(
    var backdrop: Backdrop,
    var stateProvider: Density.() -> MetaballRenderState?,
) : DrawModifierNode, GlobalPositionAwareModifierNode, Modifier.Node() {

    override val shouldAutoInvalidate: Boolean = false

    private var graphicsLayer: GraphicsLayer? = null
    private var layoutCoordinates: LayoutCoordinates? = null
    private var shaderCache: MetaballShaderCache? = null

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun shaders(): MetaballShaderCache =
        shaderCache ?: MetaballShaderCache().also { shaderCache = it }

    private val nativePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)

    private var cachedSat = Float.NaN
    private var cachedBright = Float.NaN
    private var cachedColorFilter: ColorMatrixColorFilter? = null

    // 稳态 RenderEffect 缓存：弹窗 / 菜单静止期间内部滚动或输入时不重复创建
    private var lastGlassState: MetaballRenderState? = null
    private var lastOriginX = Float.NaN
    private var lastOriginY = Float.NaN
    private var lastGlassRenderEffect: androidx.compose.ui.graphics.RenderEffect? = null

    override fun ContentDrawScope.draw() {
        val state = stateProvider()
        if (state == null || size.width < 1f || size.height < 1f) {
            drawContent()
            return
        }

        if (state.clipTop != null || state.clipBottom != null) {
            clipRect(top = state.clipTop ?: 0f, bottom = state.clipBottom ?: size.height) {
                this@draw.drawMetaball(state)
            }
        } else {
            drawMetaball(state)
        }
        drawContent()
    }

    private fun ContentDrawScope.drawMetaball(state: MetaballRenderState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (state.useBackdropRefraction) {
                drawLiquidGlassMetaballApi33(state)
            } else {
                drawSurfaceMetaballApi33(state)
            }
        } else {
            drawFallbackApi31(state)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun ContentDrawScope.drawLiquidGlassMetaballApi33(state: MetaballRenderState) {
        val layer = graphicsLayer ?: return
        val union = computeInflatedUnion(state) ?: return

        val blurPad = if (state.blurRadiusPx > 0.5f) ceil(state.blurRadiusPx).toInt() else 0
        val layerLeft = floor(union.left).toInt() - blurPad
        val layerTop = floor(union.top).toInt() - blurPad
        val layerRight = ceil(union.right).toInt() + blurPad
        val layerBottom = ceil(union.bottom).toInt() + blurPad

        val layerW = (layerRight - layerLeft).coerceAtLeast(1)
        val layerH = (layerBottom - layerTop).coerceAtLeast(1)
        if (layerW <= 1 || layerH <= 1) return

        val originX = layerLeft.toFloat()
        val originY = layerTop.toFloat()

        // 仅对紧致包围盒录制底层 Backdrop 纹理
        recordLayer(layer, IntSize(layerW, layerH)) {
            translate(-originX, -originY) {
                with(backdrop) {
                    drawBackdrop(
                        density = this@drawLiquidGlassMetaballApi33,
                        coordinates = layoutCoordinates,
                        layerBlock = null,
                    )
                }
            }
        }

        // 色彩增强 + 模糊 + AGSL 融球折射 RenderEffect，稳态命中缓存
        val composeRenderEffect =
            if (
                lastGlassState == state &&
                    lastOriginX == originX &&
                    lastOriginY == originY &&
                    lastGlassRenderEffect != null
            ) {
                lastGlassRenderEffect
            } else {
                var chainEffect: RenderEffect? = null
                val colorFilter = obtainColorControlsFilter(state.brightness, state.saturation)
                if (colorFilter != null) {
                    chainEffect = RenderEffect.createColorFilterEffect(colorFilter)
                }
                if (state.blurRadiusPx > 0.5f) {
                    chainEffect =
                        if (chainEffect != null) {
                            RenderEffect.createBlurEffect(
                                state.blurRadiusPx,
                                state.blurRadiusPx,
                                chainEffect,
                                Shader.TileMode.CLAMP,
                            )
                        } else {
                            RenderEffect.createBlurEffect(
                                state.blurRadiusPx,
                                state.blurRadiusPx,
                                Shader.TileMode.CLAMP,
                            )
                        }
                }

                val shader =
                    shaders()
                        .obtain(
                            "MetaballGlassRefraction",
                            MetaballGlassRefractionShaderString,
                        )
                        .apply {
                            setFloatUniform(
                                "centerA",
                                state.rectA.center.x - originX,
                                state.rectA.center.y - originY,
                            )
                            setFloatUniform(
                                "halfSizeA",
                                (state.rectA.width * 0.5f).coerceAtLeast(0.5f),
                                (state.rectA.height * 0.5f).coerceAtLeast(0.5f),
                            )
                            setFloatUniform("radiusA", state.radiusAPx.coerceAtLeast(0f))
                            setFloatUniform(
                                "enableA",
                                if (
                                    state.enableA &&
                                        state.rectA.width >= 1f &&
                                        state.rectA.height >= 1f
                                )
                                    1f
                                else 0f,
                            )

                            setFloatUniform(
                                "centerB",
                                state.rectB.center.x - originX,
                                state.rectB.center.y - originY,
                            )
                            setFloatUniform(
                                "halfSizeB",
                                (state.rectB.width * 0.5f).coerceAtLeast(0.5f),
                                (state.rectB.height * 0.5f).coerceAtLeast(0.5f),
                            )
                            setFloatUniform("radiusB", state.radiusBPx.coerceAtLeast(0f))
                            setFloatUniform("angleB", state.angleBRad)
                            setFloatUniform("stretchB", state.stretchB.coerceIn(0.85f, 1.35f))
                            setFloatUniform("dropDirection", state.dropDirection)

                            setFloatUniform("smoothK", state.smoothKPx.coerceAtLeast(0f))
                            setFloatUniform(
                                "refractionHeight",
                                state.refractionHeightPx.coerceAtLeast(0f),
                            )
                            setFloatUniform(
                                "refractionAmount",
                                state.refractionAmountPx.coerceAtLeast(0f),
                            )
                            setFloatUniform("edgeWidth", state.edgeWidthPx.coerceAtLeast(0f))
                            setFloatUniform(
                                "chromaticAberration",
                                state.chromaticAberration.coerceAtLeast(0f),
                            )
                            setFloatUniform("highlightAngle", state.highlightAngleRad)
                            setFloatUniform("highlightAlpha", state.highlightAlpha.coerceIn(0f, 1f))
                            setFloatUniform("borderWidth", state.borderWidthPx.coerceAtLeast(0.5f))
                            setFloatUniform("shadowRadius", state.shadowRadiusPx.coerceAtLeast(0f))
                            setFloatUniform("shadowOffsetY", state.shadowOffsetYPx)

                            setColorUniform("surfaceTint", state.surfaceTint.toArgb())
                            setColorUniform("borderColor", state.borderColor.toArgb())
                            setColorUniform("shadowColor", state.shadowColor.toArgb())
                        }

                val metaballEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
                val finalEffect =
                    if (chainEffect != null) {
                        RenderEffect.createChainEffect(metaballEffect, chainEffect)
                    } else {
                        metaballEffect
                    }
                finalEffect.asComposeRenderEffect().also {
                    lastGlassState = state
                    lastOriginX = originX
                    lastOriginY = originY
                    lastGlassRenderEffect = it
                }
            }

        layer.renderEffect = composeRenderEffect
        layer.topLeft = IntOffset.Zero
        layer.alpha = state.fallbackOpacity.coerceIn(0f, 1f)

        translate(originX, originY) {
            drawLayer(layer)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun ContentDrawScope.drawSurfaceMetaballApi33(state: MetaballRenderState) {
        val union = computeInflatedUnion(state) ?: return
        val originX = floor(union.left)
        val originY = floor(union.top)
        val drawW = ceil(union.right) - originX
        val drawH = ceil(union.bottom) - originY
        if (drawW < 1f || drawH < 1f) return

        val shader =
            shaders()
                .obtain(
                    "MetaballSurface",
                    MetaballSurfaceShaderString,
                )
                .apply {
                    setFloatUniform(
                        "centerA",
                        state.rectA.center.x - originX,
                        state.rectA.center.y - originY,
                    )
                    setFloatUniform(
                        "halfSizeA",
                        (state.rectA.width * 0.5f).coerceAtLeast(0.5f),
                        (state.rectA.height * 0.5f).coerceAtLeast(0.5f),
                    )
                    setFloatUniform("radiusA", state.radiusAPx.coerceAtLeast(0f))
                    setFloatUniform(
                        "enableA",
                        if (state.enableA && state.rectA.width >= 1f && state.rectA.height >= 1f) 1f
                        else 0f,
                    )

                    setFloatUniform(
                        "centerB",
                        state.rectB.center.x - originX,
                        state.rectB.center.y - originY,
                    )
                    setFloatUniform(
                        "halfSizeB",
                        (state.rectB.width * 0.5f).coerceAtLeast(0.5f),
                        (state.rectB.height * 0.5f).coerceAtLeast(0.5f),
                    )
                    setFloatUniform("radiusB", state.radiusBPx.coerceAtLeast(0f))
                    setFloatUniform("angleB", state.angleBRad)
                    setFloatUniform("stretchB", state.stretchB.coerceIn(0.85f, 1.35f))
                    setFloatUniform("dropDirection", state.dropDirection)

                    setFloatUniform("smoothK", state.smoothKPx.coerceAtLeast(0f))
                    setFloatUniform("borderWidth", state.borderWidthPx.coerceAtLeast(0.5f))
                    setFloatUniform("shadowRadius", state.shadowRadiusPx.coerceAtLeast(0f))
                    setFloatUniform("shadowOffsetY", state.shadowOffsetYPx)

                    setColorUniform("surfaceColor", state.surfaceTint.toArgb())
                    setColorUniform("borderColor", state.borderColor.toArgb())
                    setColorUniform("shadowColor", state.shadowColor.toArgb())
                }

        nativePaint.shader = shader
        nativePaint.alpha = (state.fallbackOpacity.coerceIn(0f, 1f) * 255f).toInt()

        translate(originX, originY) {
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRect(0f, 0f, drawW, drawH, nativePaint)
            }
        }
    }

    private fun DrawScope.drawFallbackApi31(state: MetaballRenderState) {
        val alphaMul = state.fallbackOpacity.coerceIn(0f, 1f)
        if (alphaMul <= 0.001f) return

        val fill =
            state.surfaceTint.copy(alpha = (state.surfaceTint.alpha * alphaMul).coerceIn(0f, 1f))
        val stroke =
            state.borderColor.copy(alpha = (state.borderColor.alpha * alphaMul).coerceIn(0f, 1f))
        val shadow =
            state.shadowColor.copy(
                alpha = (state.shadowColor.alpha * 0.55f * alphaMul).coerceIn(0f, 1f)
            )

        if (state.enableA && state.rectA.width >= 1f && state.rectA.height >= 1f) {
            drawFallbackRoundedBox(
                state.rectA,
                state.radiusAPx,
                fill,
                stroke,
                state.borderWidthPx,
                shadow,
                state.shadowOffsetYPx,
            )
        }
        if (state.rectB.width >= 1f && state.rectB.height >= 1f) {
            val stretch = state.stretchB.coerceIn(0.9f, 1.2f)
            if (state.dropDirection != 0f) {
                val rect = state.rectB
                val r = rect.width * 0.5f
                val angle =
                    Math.toDegrees(kotlin.math.asin((r / (rect.height - r)).toDouble())).toFloat()
                val circle = Rect(rect.left, rect.bottom - rect.width, rect.right, rect.bottom)
                val path =
                    Path().apply {
                        moveTo(rect.center.x, rect.top)
                        arcTo(circle, -angle, 180f + 2f * angle, false)
                        close()
                    }
                scale(1f, state.dropDirection, rect.center) {
                    translate(top = state.shadowOffsetYPx * state.dropDirection) {
                        drawPath(path, shadow)
                    }
                    drawPath(path, fill)
                    drawPath(path, stroke, style = Stroke(state.borderWidthPx))
                }
            } else if (kotlin.math.abs(stretch - 1f) > 0.004f) {
                val deg = Math.toDegrees(state.angleBRad.toDouble()).toFloat()
                val pivot = state.rectB.center
                rotate(degrees = deg, pivot = pivot) {
                    scale(scaleX = stretch, scaleY = 1f / sqrt(stretch), pivot = pivot) {
                        rotate(degrees = -deg, pivot = pivot) {
                            drawFallbackRoundedBox(
                                state.rectB,
                                state.radiusBPx,
                                fill,
                                stroke,
                                state.borderWidthPx,
                                shadow,
                                state.shadowOffsetYPx,
                            )
                        }
                    }
                }
            } else {
                drawFallbackRoundedBox(
                    state.rectB,
                    state.radiusBPx,
                    fill,
                    stroke,
                    state.borderWidthPx,
                    shadow,
                    state.shadowOffsetYPx,
                )
            }
        }
    }

    private fun DrawScope.drawFallbackRoundedBox(
        rect: Rect,
        radiusPx: Float,
        fill: Color,
        stroke: Color,
        borderWidthPx: Float,
        shadow: Color,
        shadowOffsetYPx: Float,
    ) {
        val clampedR = radiusPx.coerceIn(0f, min(rect.width, rect.height) * 0.5f)
        val corner = CornerRadius(clampedR, clampedR)
        if (shadow.alpha > 0.005f) {
            drawRoundRect(
                color = shadow,
                topLeft = Offset(rect.left - 2f, rect.top + shadowOffsetYPx),
                size = Size(rect.width + 4f, rect.height + 4f),
                cornerRadius = corner,
            )
        }
        drawRoundRect(
            color = fill,
            topLeft = rect.topLeft,
            size = rect.size,
            cornerRadius = corner,
        )
        if (stroke.alpha > 0.005f && borderWidthPx > 0.25f) {
            drawRoundRect(
                color = stroke,
                topLeft = rect.topLeft,
                size = rect.size,
                cornerRadius = corner,
                style = Stroke(width = borderWidthPx),
            )
        }
    }

    private fun DrawScope.computeInflatedUnion(state: MetaballRenderState): Rect? {
        val hasB = state.rectB.width >= 1f && state.rectB.height >= 1f
        if (!hasB) return null

        val hasA = state.enableA && state.rectA.width >= 1f && state.rectA.height >= 1f
        val baseLeft = if (hasA) min(state.rectA.left, state.rectB.left) else state.rectB.left
        val baseTop = if (hasA) min(state.rectA.top, state.rectB.top) else state.rectB.top
        val baseRight = if (hasA) max(state.rectA.right, state.rectB.right) else state.rectB.right
        val baseBottom =
            if (hasA) max(state.rectA.bottom, state.rectB.bottom) else state.rectB.bottom

        val stretchMargin =
            if (state.stretchB > 1.005f) {
                max(state.rectB.width, state.rectB.height) * (state.stretchB - 1f) * 0.6f
            } else {
                0f
            }
        val pad = max(state.shadowRadiusPx * 2.2f, state.smoothKPx * 0.6f) + stretchMargin + 6f
        val left = (baseLeft - pad).coerceIn(0f, size.width)
        val top = (baseTop - pad).coerceIn(0f, size.height)
        val right = (baseRight + pad).coerceIn(0f, size.width)
        val bottom =
            (baseBottom + pad + state.shadowOffsetYPx.coerceAtLeast(0f)).coerceIn(0f, size.height)
        if (right - left < 1f || bottom - top < 1f) return null
        return Rect(left, top, right, bottom)
    }

    private fun obtainColorControlsFilter(
        brightness: Float,
        saturation: Float,
    ): ColorMatrixColorFilter? {
        if (brightness == 0f && saturation == 1f) return null
        if (cachedSat == saturation && cachedBright == brightness && cachedColorFilter != null) {
            return cachedColorFilter
        }
        val invSat = 1f - saturation
        val r = 0.213f * invSat
        val g = 0.715f * invSat
        val b = 0.072f * invSat
        val t = brightness * 255f
        val matrix =
            ColorMatrix(
                floatArrayOf(
                    r + saturation,
                    g,
                    b,
                    0f,
                    t,
                    r,
                    g + saturation,
                    b,
                    0f,
                    t,
                    r,
                    g,
                    b + saturation,
                    0f,
                    t,
                    0f,
                    0f,
                    0f,
                    1f,
                    0f,
                )
            )
        cachedSat = saturation
        cachedBright = brightness
        return ColorMatrixColorFilter(matrix).also { cachedColorFilter = it }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            layoutCoordinates = coordinates
        }
    }

    override fun onAttach() {
        graphicsLayer = requireGraphicsContext().createGraphicsLayer()
    }

    override fun onDetach() {
        graphicsLayer?.let { layer ->
            requireGraphicsContext().releaseGraphicsLayer(layer)
            graphicsLayer = null
        }
        layoutCoordinates = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) shaderCache?.clear()
        shaderCache = null
        nativePaint.shader = null
        cachedColorFilter = null
        cachedSat = Float.NaN
        cachedBright = Float.NaN
        lastGlassState = null
        lastOriginX = Float.NaN
        lastOriginY = Float.NaN
        lastGlassRenderEffect = null
    }
}

/** 在当前绘制作用域的密度与布局方向下把 [block] 录制进 [layer]，保证录制内容的 dp 换算与宿主一致。 */
internal fun DrawScope.recordLayer(
    layer: GraphicsLayer,
    size: IntSize = this.size.toIntSize(),
    block: DrawScope.() -> Unit,
) {
    layer.record(this, layoutDirection, size, block)
}

/** 按名称缓存 [RuntimeShader]（AGSL 编译开销大，同名只编译一次，uniform 每帧覆盖）；调用方在节点分离时 [clear]。 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class MetaballShaderCache {
    private val shaders = HashMap<String, RuntimeShader>()

    fun obtain(name: String, source: String): RuntimeShader =
        shaders.getOrPut(name) { RuntimeShader(source) }

    fun clear() {
        shaders.clear()
    }
}
