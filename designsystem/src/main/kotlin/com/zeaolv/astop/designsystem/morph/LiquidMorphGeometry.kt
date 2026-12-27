// AStop 液态形变纯函数几何与物理曲线，不依赖 Android，可做 JVM 单元测试。
package com.zeaolv.astop.designsystem.morph

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** 窗口安全边距（状态栏、导航栏、软键盘等，px）。 */
data class SafeInsetsPx(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
)

data class VelocityStretch(
    val angleRad: Float,
    val stretch: Float,
)

/** SQUEEZE_MORPH 单帧形状：A 为收缩中的母体胶囊，B 为水团 / 目标。 */
data class SqueezeShapes(
    val rectA: Rect,
    val radiusA: Float,
    val enableA: Boolean,
    val rectB: Rect,
    val radiusB: Float,
    val smoothK: Float,
)

data class SqueezeForeground(
    val alpha: Float,
    val blurDp: Float,
    val scaleX: Float,
    val scaleY: Float,
    val follow: Float,
)

object LiquidMorphGeometry {

    fun clamp01(value: Float): Float = value.coerceIn(0f, 1f)

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun lerp(start: Float, stop: Float, fraction: Float): Float = start + (stop - start) * fraction

    fun lerpRect(start: Rect, target: Rect, posFraction: Float, sizeFraction: Float): Rect {
        val cx = lerp(start.center.x, target.center.x, posFraction)
        val cy = lerp(start.center.y, target.center.y, posFraction)
        val w = lerp(start.width, target.width, sizeFraction).coerceAtLeast(1f)
        val h = lerp(start.height, target.height, sizeFraction).coerceAtLeast(1f)
        return Rect(
            left = cx - w * 0.5f,
            top = cy - h * 0.5f,
            right = cx + w * 0.5f,
            bottom = cy + h * 0.5f,
        )
    }

    /** 两矩形边界之间的最短距离，相交时为 0。 */
    fun rectEdgeDistance(a: Rect, b: Rect): Float {
        val dx = max(0f, max(a.left - b.right, b.left - a.right))
        val dy = max(0f, max(a.top - b.bottom, b.top - a.bottom))
        return hypot(dx, dy)
    }

    /** 菜单的安全目标矩形：锚点在右半屏时右对齐、左半屏时左对齐；优先在锚点下方，空间不足时翻到上方；夹紧在安全边距内。 */
    fun computeMenuTargetRect(
        anchorRect: Rect,
        menuSize: Size,
        windowSize: Size,
        safeInsets: SafeInsetsPx = SafeInsetsPx(),
        offsetXPx: Float = 0f,
        offsetYPx: Float = 0f,
        verticalGapPx: Float = 8f,
        edgeMarginPx: Float = 12f,
        matchAnchorWidth: Boolean = false,
    ): Rect {
        val safeLeft = safeInsets.left + edgeMarginPx
        val safeRight = max(safeLeft + 1f, windowSize.width - safeInsets.right - edgeMarginPx)
        val safeTop = safeInsets.top + edgeMarginPx
        val safeBottom = max(safeTop + 1f, windowSize.height - safeInsets.bottom - edgeMarginPx)

        val maxAvailW = (safeRight - safeLeft).coerceAtLeast(1f)
        val maxAvailH = (safeBottom - safeTop).coerceAtLeast(1f)

        val desiredW =
            if (matchAnchorWidth) max(menuSize.width, anchorRect.width) else menuSize.width
        val w = desiredW.coerceIn(1f, maxAvailW)
        val h = menuSize.height.coerceIn(1f, maxAvailH)

        val preferAlignRight = anchorRect.center.x >= windowSize.width * 0.5f
        val rawLeft =
            if (preferAlignRight) {
                anchorRect.right - w + offsetXPx
            } else {
                anchorRect.left + offsetXPx
            }
        val left = rawLeft.coerceIn(safeLeft, max(safeLeft, safeRight - w))

        val belowTop = anchorRect.bottom + verticalGapPx + offsetYPx
        val aboveTop = anchorRect.top - verticalGapPx - h + offsetYPx
        val spaceBelow = safeBottom - (anchorRect.bottom + verticalGapPx)
        val spaceAbove = (anchorRect.top - verticalGapPx) - safeTop

        val rawTop =
            when {
                belowTop + h <= safeBottom -> belowTop
                aboveTop >= safeTop -> aboveTop
                spaceAbove > spaceBelow -> safeTop
                else -> safeBottom - h
            }
        val top = rawTop.coerceIn(safeTop, max(safeTop, safeBottom - h))
        return Rect(left, top, left + w, top + h)
    }

    /** 模态弹窗在安全区域内居中的目标矩形。 */
    fun computeDialogTargetRect(
        dialogSize: Size,
        windowSize: Size,
        safeInsets: SafeInsetsPx = SafeInsetsPx(),
        horizontalMarginPx: Float = 24f,
        verticalMarginPx: Float = 16f,
    ): Rect {
        val safeLeft = safeInsets.left + horizontalMarginPx
        val safeRight = max(safeLeft + 1f, windowSize.width - safeInsets.right - horizontalMarginPx)
        val safeTop = safeInsets.top + verticalMarginPx
        val safeBottom = max(safeTop + 1f, windowSize.height - safeInsets.bottom - verticalMarginPx)

        val w = dialogSize.width.coerceIn(1f, (safeRight - safeLeft).coerceAtLeast(1f))
        val h = dialogSize.height.coerceIn(1f, (safeBottom - safeTop).coerceAtLeast(1f))

        val left = safeLeft + ((safeRight - safeLeft) - w) * 0.5f
        val top = safeTop + ((safeBottom - safeTop) - h) * 0.5f
        return Rect(left, top, left + w, top + h)
    }

    /**
     * 单帧形变后的矩形与圆角。[LiquidMorphMode.BUD_DETACH] 起飞初段（0..0.18）保持水珠体积以拉出明显脖子，
     * 断开后舒展到目标尺寸并带轻微过冲；[LiquidMorphMode.CONTAINER_MORPH] 位置与尺寸同步变形。
     */
    fun computeMorphRectAndRadius(
        spawnRect: Rect,
        spawnRadiusPx: Float,
        targetRect: Rect,
        targetRadiusPx: Float,
        progress: Float,
        mode: LiquidMorphMode,
        minDropPx: Float = 28f,
        maxDropPx: Float = 140f,
    ): Pair<Rect, Float> {
        // 弹簧可能轻微下冲到 0 以下
        val p = progress.coerceAtLeast(0f)
        if (mode == LiquidMorphMode.DROPLET_BLOOM) {
            return computeDropletBloomRectAndRadius(
                spawn = spawnRect,
                target = targetRect,
                targetRadiusPx = targetRadiusPx,
                p = p,
                minDropPx = minDropPx,
                maxDropPx = maxDropPx,
            )
        }
        if (mode == LiquidMorphMode.EDGE_DRIP) {
            return computeEdgeDripRectAndRadius(
                spawnRect,
                spawnRadiusPx,
                targetRect,
                targetRadiusPx,
                p,
            )
        }
        if (mode == LiquidMorphMode.SQUEEZE_MORPH) {
            // 此模式下 spawnRect 即母体胶囊矩形
            val s = computeSqueezeShapes(spawnRect, targetRect, targetRadiusPx, p, 0f, maxDropPx)
            return s.rectB to s.radiusB
        }
        val posT = p
        val sizeT =
            when (mode) {
                LiquidMorphMode.BUD_DETACH -> {
                    if (p <= 1f) {
                        val base = smoothstep(0.14f, 0.90f, p)
                        // 初段保留微弱水珠圆润感
                        lerp(p * 0.16f, 1f, base).coerceIn(0f, 1f)
                    } else {
                        1f + (p - 1f) * 0.65f
                    }
                }
                else -> {
                    if (p <= 1f) p else 1f + (p - 1f) * 0.7f
                }
            }

        // BUD_DETACH 起飞点以水珠圆为起点，视觉上更圆润流畅
        val effectiveSpawnRect =
            if (mode == LiquidMorphMode.BUD_DETACH) {
                val dropSize =
                    min(spawnRect.width, spawnRect.height)
                        .coerceIn(minDropPx, max(minDropPx, maxDropPx))
                Rect(
                    left = spawnRect.center.x - dropSize * 0.5f,
                    top = spawnRect.center.y - dropSize * 0.5f,
                    right = spawnRect.center.x + dropSize * 0.5f,
                    bottom = spawnRect.center.y + dropSize * 0.5f,
                )
            } else {
                spawnRect
            }
        val effectiveSpawnRadius =
            if (mode == LiquidMorphMode.BUD_DETACH) {
                min(effectiveSpawnRect.width, effectiveSpawnRect.height) * 0.5f
            } else {
                spawnRadiusPx
            }

        val rect = lerpRect(effectiveSpawnRect, targetRect, posT, sizeT)
        val radiusT = sizeT.coerceIn(0f, 1f)
        val rawRadius = lerp(effectiveSpawnRadius, targetRadiusPx, radiusT)
        val clampedRadius = rawRadius.coerceIn(0f, min(rect.width, rect.height) * 0.5f)
        return rect to clampedRadius
    }

    // 展开时落下成球，收起时从球形分界点直接回到锚点。
    const val DROPLET_DETACH_END = 0.30f
    const val DROPLET_SPHERE_SETTLED = 0.46f
    const val DROPLET_SPHERE_END = 0.54f
    const val DROPLET_CONTACT_END = DROPLET_DETACH_END

    private class DropletFrame(
        val dir: Float,
        val edgeY: Float,
        val emitX: Float,
        val dropDiameter: Float,
    )

    private fun dropletFrame(
        spawn: Rect,
        target: Rect,
        minDropPx: Float,
        maxDropPx: Float,
    ): DropletFrame {
        val growDown = target.center.y >= spawn.center.y
        val dir = if (growDown) 1f else -1f
        val edgeY = if (growDown) spawn.bottom else spawn.top

        val maxAllowedDrop =
            min(maxDropPx, min(target.width, target.height) * 0.56f).coerceAtLeast(1f)
        val effectiveMinDrop = min(minDropPx, maxAllowedDrop)
        val dropDiameter =
            (min(spawn.width, spawn.height) * 0.55f).coerceIn(effectiveMinDrop, maxAllowedDrop)

        val emitX =
            if (target.width > dropDiameter * 1.2f) {
                spawn.center.x.coerceIn(
                    target.left + dropDiameter * 0.6f,
                    target.right - dropDiameter * 0.6f,
                )
            } else {
                target.center.x
            }

        return DropletFrame(dir, edgeY, emitX, dropDiameter)
    }

    /** 锚点边缘的圆形接触点随滴尖脱离而收缩。 */
    fun computeDropletContactRectAndRadius(
        spawn: Rect,
        target: Rect,
        p: Float,
        minDropPx: Float = 14f,
        maxDropPx: Float = 24f,
    ): Pair<Rect, Float>? {
        if (p <= 0.004f || p >= DROPLET_CONTACT_END) return null
        val f = dropletFrame(spawn, target, minDropPx, maxDropPx)
        val shrink = 1f - smoothstep(0.20f, DROPLET_CONTACT_END, p)
        val r = f.dropDiameter * 0.06f * shrink
        if (r < 0.5f) return null
        return Rect(f.emitX - r, f.edgeY - r, f.emitX + r, f.edgeY + r) to r
    }

    fun computeDropletBloomRectAndRadius(
        spawn: Rect,
        target: Rect,
        targetRadiusPx: Float,
        p: Float,
        minDropPx: Float = 14f,
        maxDropPx: Float = 24f,
    ): Pair<Rect, Float> {
        val f = dropletFrame(spawn, target, minDropPx, maxDropPx)
        val dir = f.dir
        val edgeY = f.edgeY
        val dropDiameter = f.dropDiameter
        val emitX = f.emitX
        val dropW = dropDiameter * 0.94f
        val dropH = dropDiameter * 1.5f
        val gap = dropDiameter * 0.12f
        val detachY = edgeY + dir * (dropH * 0.5f + gap)
        val sphereCenterX = target.center.x
        val sphereCenterY = lerp(edgeY, target.center.y, 0.96f)

        if (p <= DROPLET_DETACH_END) {
            val t = (p / DROPLET_DETACH_END).coerceAtLeast(0f)
            val gather = smoothstep(0f, 1f, t)
            val w = lerp(dropDiameter * 0.46f, dropW, gather)
            val h = lerp(dropDiameter * 0.47f, dropH, gather)
            // 起初只露出圆底，主体逐渐探出锚点，最后滴尖加速脱离。
            val inset = dropDiameter * 0.35f * (1f - smoothstep(0f, 0.85f, t))
            val cy = edgeY + dir * (h * 0.5f - inset + gap * t.pow(6))
            val rect = Rect(emitX - w * 0.5f, cy - h * 0.5f, emitX + w * 0.5f, cy + h * 0.5f)
            return rect to min(w, h) * 0.5f
        }

        if (p <= DROPLET_SPHERE_END) {
            val round = smoothstep(DROPLET_DETACH_END, DROPLET_SPHERE_SETTLED, p)
            val w = lerp(dropW, dropDiameter, round)
            val h = lerp(dropH, dropDiameter, round)
            val duration = DROPLET_SPHERE_END - DROPLET_DETACH_END
            val t = (p - DROPLET_DETACH_END) / duration
            val fall = smoothstep(0f, 1f, t)
            val cx = lerp(emitX, sphereCenterX, fall)
            // Hermite 插值沿用脱离瞬间的速度，球心在展开前平滑减速。
            val tangent = dir * gap * 6f * duration / DROPLET_DETACH_END
            val cy = lerp(detachY, sphereCenterY, fall) + tangent * t * (1f - t) * (1f - t)
            val rect = Rect(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f)
            return rect to min(w, h) * 0.5f
        }

        val rawT3 = (p - DROPLET_SPHERE_END) / (1f - DROPLET_SPHERE_END)
        val bloomT = smoothstep(0f, 1f, rawT3)
        val sphereRect =
            Rect(
                left = sphereCenterX - dropDiameter * 0.5f,
                top = sphereCenterY - dropDiameter * 0.5f,
                right = sphereCenterX + dropDiameter * 0.5f,
                bottom = sphereCenterY + dropDiameter * 0.5f,
            )
        val rect = lerpRect(sphereRect, target, bloomT, bloomT)
        val radius =
            lerp(dropDiameter * 0.5f, targetRadiusPx, smoothstep(0.04f, 0.72f, rawT3))
                .coerceIn(0f, min(rect.width, rect.height) * 0.5f)
        return rect to radius
    }

    /** 收起后半程保持圆形，直至整个球越过锚点边缘。提前取消时从当前轮廓收圆。 */
    fun computeDropletReturnRectAndRadius(
        spawn: Rect,
        target: Rect,
        p: Float,
        returnFrom: Float,
        minDropPx: Float = 14f,
        maxDropPx: Float = 24f,
    ): Pair<Rect, Float> {
        val f = dropletFrame(spawn, target, minDropPx, maxDropPx)
        val start =
            computeDropletBloomRectAndRadius(spawn, target, 0f, returnFrom, minDropPx, maxDropPx)
                .first
        val r = start.width * 0.5f
        val t = 1f - smoothstep(0f, returnFrom, p)
        val x = lerp(start.center.x, f.emitX, t)
        val y = lerp(start.center.y, f.edgeY - f.dir * r, t)
        val halfHeight = lerp(start.height * 0.5f, r, smoothstep(0f, 0.35f, t))
        return Rect(x - r, y - halfHeight, x + r, y + halfHeight) to r
    }

    /** 同一进度对应同一清晰度，开合中途反向时文字不会闪现。 */
    fun computeDropletContentTransition(
        progress: Float,
        maxBlurDp: Float = 6f,
    ): Pair<Float, Float> {
        val alpha = smoothstep(0.59f, 0.94f, progress)
        val blur = maxBlurDp * (1f - smoothstep(DROPLET_SPHERE_END, 0.92f, progress))
        return blur to alpha
    }

    /** EDGE_DRIP：从锚点贴近菜单的一侧边缘帘式下垂，贴锚边滞后、远端边领先。 */
    private fun computeEdgeDripRectAndRadius(
        spawn: Rect,
        spawnRadiusPx: Float,
        target: Rect,
        targetRadiusPx: Float,
        p: Float,
    ): Pair<Rect, Float> {
        val growDown = target.center.y >= spawn.center.y
        val inset = min(spawn.height * 0.5f, spawn.width * 0.12f)
        val stripH = (spawn.height * 0.45f).coerceAtLeast(1f)
        val startLeft = spawn.left + inset
        val startRight = spawn.right - inset
        val startTop = if (growDown) spawn.bottom - stripH else spawn.top
        val startBottom = if (growDown) spawn.bottom else spawn.top + stripH

        val attachT = if (p <= 1f) smoothstep(0.2f, 0.9f, p) else 1f + (p - 1f) * 0.3f
        val sweepT = p
        val sideT = if (p <= 1f) smoothstep(0f, 0.55f, p) else 1f

        val left = lerp(startLeft, target.left, sideT)
        var right = lerp(startRight, target.right, sideT)
        var top: Float
        var bottom: Float
        if (growDown) {
            top = lerp(startTop, target.top, attachT)
            bottom = lerp(startBottom, target.bottom, sweepT)
        } else {
            bottom = lerp(startBottom, target.bottom, attachT)
            top = lerp(startTop, target.top, sweepT)
        }
        if (right < left + 1f) right = left + 1f
        if (bottom < top + 1f) {
            if (growDown) bottom = top + 1f else top = bottom - 1f
        }

        val startR = min(spawnRadiusPx, stripH * 0.5f)
        val w = right - left
        val h = bottom - top
        val radius =
            lerp(startR, targetRadiusPx, smoothstep(0f, 0.6f, p)).coerceIn(0f, min(w, h) * 0.5f)
        return Rect(left, top, right, bottom) to radius
    }

    /** 母体与形变体此刻是否处于融球桥接阶段。 */
    fun isBridging(mode: LiquidMorphMode, progress: Float): Boolean =
        when (mode) {
            LiquidMorphMode.DROPLET_BLOOM -> progress > 0.004f && progress < DROPLET_CONTACT_END
            LiquidMorphMode.BUD_DETACH -> progress > 0.004f && progress < 0.54f
            LiquidMorphMode.EDGE_DRIP -> progress > 0.004f && progress < 0.88f
            LiquidMorphMode.CONTAINER_MORPH -> progress > 0.004f
            LiquidMorphMode.SQUEEZE_MORPH -> progress > 0.004f
        }

    /** 收缩阶段（胶囊缩成水团）占整个进度的比例。 */
    const val SQUEEZE_PHASE = 0.3f

    fun computeSqueezeShapes(
        hostRect: Rect,
        targetRect: Rect,
        targetRadiusPx: Float,
        progress: Float,
        maxKPx: Float,
        maxDropPx: Float,
    ): SqueezeShapes {
        val p = progress.coerceAtLeast(0f)
        val p1 = SQUEEZE_PHASE
        val d =
            (hostRect.height * 1.8f)
                .coerceAtMost(min(maxDropPx, min(targetRect.width, targetRect.height)))
                .coerceAtLeast(1f)
        val hc = hostRect.center
        // 水团只在胶囊正下方附近成形：偏移上限保证收缩末端的胶囊（0.6h 小圆）仍完全包在水团内，
        // 否则目标较远（如居中弹窗）时小圆会与水团分离并在阶段末突兀消失
        val rawDx = (targetRect.center.x - hc.x) * 0.3f
        val rawDy = (targetRect.center.y - hc.y) * 0.3f
        val rawLen = hypot(rawDx, rawDy)
        val maxOffset = (d * 0.5f - hostRect.height * 0.3f - 1f).coerceAtLeast(0f)
        val offsetScale = if (rawLen > maxOffset && rawLen > 0f) maxOffset / rawLen else 1f
        val dropCenterX = hc.x + rawDx * offsetScale
        val dropCenterY = hc.y + rawDy * offsetScale
        val e1 = smoothstep(0f, p1, p)

        // A：始终以母体中心为中心收缩
        val wA = lerp(hostRect.width, hostRect.height * 0.6f, e1).coerceAtLeast(1f)
        val hA = lerp(hostRect.height, hostRect.height * 0.6f, e1).coerceAtLeast(1f)
        val rectA = Rect(hc.x - wA * 0.5f, hc.y - hA * 0.5f, hc.x + wA * 0.5f, hc.y + hA * 0.5f)
        val radiusA = min(wA, hA) * 0.5f

        val rectB: Rect
        val radiusB: Float
        if (p <= p1) {
            val cx = lerp(hc.x, dropCenterX, e1)
            val cy = lerp(hc.y, dropCenterY, e1)
            val size = lerp(hostRect.height * 0.9f, d, e1).coerceAtLeast(1f)
            rectB = Rect(cx - size * 0.5f, cy - size * 0.5f, cx + size * 0.5f, cy + size * 0.5f)
            radiusB = size * 0.5f
        } else {
            val t2 = (p - p1) / (1f - p1)
            val dropRect =
                Rect(
                    dropCenterX - d * 0.5f,
                    dropCenterY - d * 0.5f,
                    dropCenterX + d * 0.5f,
                    dropCenterY + d * 0.5f,
                )
            rectB = lerpRect(dropRect, targetRect, t2, t2)
            radiusB =
                lerp(d * 0.5f, targetRadiusPx, smoothstep(0f, 0.6f, t2))
                    .coerceIn(0f, min(rectB.width, rectB.height) * 0.5f)
        }

        var k = maxKPx * smoothstep(0.004f, 0.05f, p) * (1f - smoothstep(p1 * 0.75f, p1, p))
        if (k < 0.6f) k = 0f
        return SqueezeShapes(rectA, radiusA, p < p1, rectB, radiusB, k)
    }

    /** SQUEEZE_MORPH 内容的模糊（dp）与透明度。 */
    fun computeSqueezeContentTransition(
        progress: Float,
        opening: Boolean,
        maxBlurDp: Float = 7f,
    ): Pair<Float, Float> {
        val p = progress.coerceIn(0f, 1f)
        val alpha: Float
        val blur: Float
        if (opening) {
            alpha = smoothstep(0.42f, 0.8f, p)
            blur = if (p >= 0.95f) 0f else maxBlurDp * (1f - smoothstep(0.5f, 0.95f, p))
        } else {
            alpha = smoothstep(0.32f, 0.85f, p)
            blur = if (p >= 0.98f) 0f else maxBlurDp * (1f - smoothstep(0.6f, 0.98f, p))
        }
        return blur.coerceAtLeast(0f) to alpha
    }

    fun computeSqueezeForeground(progress: Float): SqueezeForeground {
        val p = progress.coerceIn(0f, 1f)
        val s = smoothstep(0f, 0.28f, p)
        return SqueezeForeground(
            alpha = 1f - smoothstep(0.04f, 0.26f, p),
            blurDp = 8f * smoothstep(0f, 0.2f, p),
            scaleX = lerp(1f, 0.5f, s),
            scaleY = lerp(1f, 0.8f, s),
            follow = 0.8f * s,
        )
    }

    /** 融球平滑系数 `k`（px）：近距离鼓包拉丝，拉到临界距离迅速归零完成断开；稳态（progress -> 1）强制为 0，保证近距离菜单到位后干净分离。 */
    fun computeMetaballK(
        progress: Float,
        hostRect: Rect,
        currentRect: Rect,
        maxKPx: Float,
        mode: LiquidMorphMode,
    ): Float {
        if (maxKPx <= 0.5f || progress <= 0.004f) return 0f

        val phaseEnvelope =
            when (mode) {
                LiquidMorphMode.DROPLET_BLOOM ->
                    when {
                        progress < 0.22f -> smoothstep(0.004f, 0.06f, progress)
                        progress < DROPLET_CONTACT_END ->
                            1f - smoothstep(0.22f, DROPLET_CONTACT_END, progress)
                        else -> 0f
                    }
                LiquidMorphMode.BUD_DETACH ->
                    when {
                        progress < 0.34f -> smoothstep(0.004f, 0.06f, progress)
                        progress < 0.54f -> 1f - smoothstep(0.34f, 0.54f, progress)
                        else -> 0f
                    }
                LiquidMorphMode.CONTAINER_MORPH ->
                    when {
                        progress < 0.24f -> smoothstep(0.004f, 0.06f, progress) * 0.75f
                        progress < 0.42f -> (1f - smoothstep(0.24f, 0.42f, progress)) * 0.75f
                        else -> 0f
                    }
                LiquidMorphMode.EDGE_DRIP ->
                    when {
                        progress < 0.55f -> smoothstep(0.004f, 0.08f, progress)
                        progress < 0.86f -> 1f - smoothstep(0.55f, 0.86f, progress)
                        else -> 0f
                    }
                LiquidMorphMode.SQUEEZE_MORPH -> {
                    // 无距离因子：直接按包络返回
                    val env =
                        smoothstep(0.004f, 0.05f, progress) *
                            (1f - smoothstep(0.225f, 0.3f, progress))
                    val k = maxKPx * env
                    return if (k < 0.6f) 0f else k
                }
            }
        if (phaseEnvelope <= 0.001f) return 0f

        val gapPx = rectEdgeDistance(hostRect, currentRect)
        val detachDistance =
            if (mode == LiquidMorphMode.EDGE_DRIP) {
                max(maxKPx * 0.9f, 1f)
            } else {
                max(maxKPx * 1.6f, 36f)
            }
        val distRatio = (gapPx / detachDistance).coerceIn(0f, 1f)
        val distFactor = (1f - distRatio).pow(1.3f)
        val k = maxKPx * phaseEnvelope * distFactor
        return if (k < 0.6f) 0f else k
    }

    /** 沿运动方向的轻微液态拉伸（飞行期）。 */
    fun computeVelocityStretch(
        vxPxPerSec: Float,
        vyPxPerSec: Float,
        maxStretch: Float = 1.13f,
        referenceSpeedPxPerSec: Float = 2400f,
    ): VelocityStretch {
        val speed = hypot(vxPxPerSec, vyPxPerSec)
        if (speed < 40f || referenceSpeedPxPerSec <= 1f) {
            return VelocityStretch(angleRad = 0f, stretch = 1f)
        }
        val normalized = (speed / referenceSpeedPxPerSec).coerceIn(0f, 1f)
        val eased = sqrt(normalized)
        val stretch = 1f + (maxStretch - 1f) * eased
        val angle = atan2(vyPxPerSec, vxPxPerSec)
        return VelocityStretch(angleRad = angle, stretch = stretch)
    }

    /** 目标内容的模糊半径（dp）与透明度：飞行期糊，落定变清晰。 */
    fun computeTargetContentTransition(
        progress: Float,
        maxBlurDp: Float = 14f,
    ): Pair<Float, Float> {
        val p = progress.coerceIn(0f, 1f)
        val alpha = smoothstep(0.26f, 0.72f, p)
        val blur =
            if (p >= 0.96f) {
                0f
            } else {
                maxBlurDp * (1f - smoothstep(0.36f, 0.95f, p))
            }
        return blur.coerceAtLeast(0f) to alpha
    }

    /** 菜单内容的模糊半径（dp）与透明度：打开时随展开清晰，关闭时较早淡出。 */
    fun computeMenuContentTransition(
        progress: Float,
        opening: Boolean,
        maxBlurDp: Float = 5f,
    ): Pair<Float, Float> {
        val p = progress.coerceIn(0f, 1f)
        val alpha: Float
        val blur: Float
        if (opening) {
            alpha = smoothstep(0.18f, 0.6f, p)
            blur = if (p >= 0.6f) 0f else maxBlurDp * (1f - smoothstep(0.2f, 0.6f, p))
        } else {
            alpha = smoothstep(0.5f, 0.95f, p)
            blur = if (p >= 0.95f) 0f else maxBlurDp * 0.5f * (1f - smoothstep(0.5f, 0.95f, p))
        }
        return blur.coerceAtLeast(0f) to alpha
    }

    /** 锚点图标的模糊半径（dp）与透明度：流出瞬间糊掉融入水珠，回来再清晰。 */
    fun computeAnchorIconTransition(
        progress: Float,
        maxBlurDp: Float = 10f,
    ): Pair<Float, Float> {
        val p = progress.coerceIn(0f, 1f)
        val alpha = 1f - smoothstep(0.04f, 0.28f, p)
        val blur =
            if (p <= 0.01f) {
                0f
            } else {
                maxBlurDp * smoothstep(0.01f, 0.24f, p)
            }
        return blur.coerceAtLeast(0f) to alpha
    }

    /** 两矩形并集外扩 [paddingPx]（阴影）后夹在窗口内的包围盒。 */
    fun computeUnionBounds(
        rectA: Rect,
        enableA: Boolean,
        rectB: Rect,
        paddingPx: Float,
        windowSize: Size,
    ): Rect {
        val rawLeft = if (enableA) min(rectA.left, rectB.left) else rectB.left
        val rawTop = if (enableA) min(rectA.top, rectB.top) else rectB.top
        val rawRight = if (enableA) max(rectA.right, rectB.right) else rectB.right
        val rawBottom = if (enableA) max(rectA.bottom, rectB.bottom) else rectB.bottom

        val left = (rawLeft - paddingPx).coerceIn(0f, windowSize.width)
        val top = (rawTop - paddingPx).coerceIn(0f, windowSize.height)
        val right = (rawRight + paddingPx).coerceIn(left, windowSize.width)
        val bottom = (rawBottom + paddingPx).coerceIn(top, windowSize.height)
        return Rect(left, top, right, bottom)
    }

    fun degreesToRadians(deg: Float): Float = (deg * PI / 180.0).toFloat()
}
