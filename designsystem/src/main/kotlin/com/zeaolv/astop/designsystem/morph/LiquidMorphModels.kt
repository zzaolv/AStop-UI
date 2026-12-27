// AStop 液态形变浮层数据模型：锚点、请求条目、控制器与注册入口。
package com.zeaolv.astop.designsystem.morph

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.zeaolv.astop.designsystem.theme.Radii
import kotlin.math.abs

/**
 * 液态形变模式：
 * - [DROPLET_BLOOM]：从锚点平边鼓包拉丝滴落 → 空中聚成正圆水球 → 瞬间绽放为圆角弹窗（方向自适应），选择弹窗默认使用；
 * - [BUD_DETACH]：锚点容器原地保留，从触发位鼓包拉丝吐出水珠并展开为目标；
 * - [EDGE_DRIP]：宽锚点专用的帘式下垂：目标从锚点贴边的同宽扁条出发，贴锚点的边滞后、远端边领先；
 * - [CONTAINER_MORPH]：独立按钮 / 卡片 / FAB 自身连续形变为目标容器；
 * - [SQUEEZE_MORPH]：顶栏胶囊 / 按钮整体收缩成圆水团（图标随之糊掉），再胀开成目标并盖住原位置，关闭时缩回水团飞回原处摊开。
 */
enum class LiquidMorphMode {
    DROPLET_BLOOM,
    BUD_DETACH,
    EDGE_DRIP,
    CONTAINER_MORPH,
    SQUEEZE_MORPH,
}

/** 决定定位策略、最大尺寸与默认遮罩。 */
enum class LiquidMorphPresentation {
    MENU,
    DIALOG,
}

/** 液态形变锚点状态：绑定在触发按钮 / 胶囊 / FAB / 卡片上，记录窗口坐标与圆角，并在桥接期与浮层宿主协同控制显隐以消除重影。 */
@Stable
class LiquidMorphAnchor {
    var hostBoundsInWindow by mutableStateOf<Rect?>(null)
    var spawnBoundsInWindow by mutableStateOf<Rect?>(null)
    var hostCornerRadiusPx by mutableFloatStateOf(0f)
    var spawnCornerRadiusPx by mutableFloatStateOf(0f)

    /** 浮层宿主是否接管母体玻璃绘制（仅融球桥接或整体形变期间为 true）。 */
    var isHostHiddenByMorph by mutableStateOf(false)

    /** 浮层是否处于打开或动画中。 */
    var isMorphActive by mutableStateOf(false)

    /** 实时形变进度（0..1），绘制层读取不重组。 */
    var morphProgress by mutableFloatStateOf(0f)

    /**
     * 锚点偏好的形变模式（如顶栏按钮的 [LiquidMorphMode.SQUEEZE_MORPH]），仅在调用方用默认 [LiquidMorphMode.BUD_DETACH] 时生效。
     */
    var preferredMode: LiquidMorphMode? = null

    /** 独立锚点的整体快照（由 [liquidMorphAnchor] 录制）：桥接期锚点本体不再就地绘制，由浮层在融球玻璃之上重放，避免被玻璃盖住或出现双层描边。 */
    var foregroundLayer: GraphicsLayer? = null

    /** [foregroundLayer] 录制原点的窗口坐标。 */
    var foregroundTopLeftInWindow: Offset = Offset.Unspecified

    fun effectiveForegroundLayer(): GraphicsLayer? = foregroundLayer

    fun effectiveForegroundTopLeftInWindow(): Offset = foregroundTopLeftInWindow

    /** 锚点本体此刻是否已交出绘制（录进快照）。浮层的母体玻璃与快照重放都以此为准，与锚点自身读同一份状态，避免差一帧的闪烁 / 遮挡。 */
    fun isForegroundCaptured(): Boolean = isHostHiddenByMorph

    /** 锚点是否为宽胶囊（宽高比 ≥ [minAspect]），用于自动选择 [LiquidMorphMode.EDGE_DRIP]。 */
    fun isWide(minAspect: Float = 2.2f): Boolean {
        val rect = spawnBoundsInWindow ?: return false
        return rect.height >= 1f && rect.width / rect.height >= minAspect
    }

    fun effectiveHostBounds(): Rect? = hostBoundsInWindow ?: spawnBoundsInWindow

    fun effectiveHostCornerRadiusPx(): Float =
        hostCornerRadiusPx.takeIf { it > 0f } ?: spawnCornerRadiusPx

    fun effectiveSpawnBounds(): Rect? = spawnBoundsInWindow ?: hostBoundsInWindow

    fun effectiveSpawnCornerRadiusPx(): Float =
        spawnCornerRadiusPx.takeIf { it > 0f } ?: effectiveHostCornerRadiusPx()

    internal fun updateSelfBounds(newBounds: Rect, newRadiusPx: Float) {
        val old = spawnBoundsInWindow
        if (
            old == null ||
                abs(old.left - newBounds.left) > 0.5f ||
                abs(old.top - newBounds.top) > 0.5f ||
                abs(old.right - newBounds.right) > 0.5f ||
                abs(old.bottom - newBounds.bottom) > 0.5f ||
                abs(spawnCornerRadiusPx - newRadiusPx) > 0.5f
        ) {
            spawnBoundsInWindow = newBounds
            spawnCornerRadiusPx = newRadiusPx
            hostBoundsInWindow = newBounds
            hostCornerRadiusPx = newRadiusPx
        }
    }

    internal fun setBridgeHidden(hidden: Boolean) {
        isHostHiddenByMorph = hidden
    }

    internal fun setActiveState(active: Boolean, progress: Float) {
        isMorphActive = active
        morphProgress = progress
    }
}

@Composable fun rememberLiquidMorphAnchor(): LiquidMorphAnchor = remember { LiquidMorphAnchor() }

/**
 * 将 Composable 标记为液态形变锚点。
 *
 * @param cornerRadius 显式圆角；为 null 且 [isCircular] 为 true 时取 min(width, height) / 2。
 * @param snapshotHost 为 true 时，在 [LiquidMorphAnchor.isHostHiddenByMorph] 期间把本修饰符之内的绘制
 *   录进快照图层，由浮层在融球玻璃之上重放（桥接期）或保持隐藏（整体形变期）。
 */
fun Modifier.liquidMorphAnchor(
    anchor: LiquidMorphAnchor,
    cornerRadius: Dp? = null,
    isCircular: Boolean = false,
    snapshotHost: Boolean = true,
): Modifier = composed {
    val density = LocalDensity.current
    val explicitRadiusPx = cornerRadius?.let { with(density) { it.toPx() } }
    val snapshotLayer = rememberGraphicsLayer()

    SideEffect {
        if (snapshotHost) {
            anchor.foregroundLayer = snapshotLayer
        } else if (anchor.foregroundLayer === snapshotLayer) {
            anchor.foregroundLayer = null
        }
    }

    this.onGloballyPositioned { coordinates ->
            if (!coordinates.isAttached) return@onGloballyPositioned
            val rect = coordinates.boundsInWindow()
            if (rect.width < 1f || rect.height < 1f) return@onGloballyPositioned
            val resolvedRadius =
                when {
                    explicitRadiusPx != null -> explicitRadiusPx
                    isCircular -> minOf(rect.width, rect.height) * 0.5f
                    else ->
                        with(density) { Radii.Md.toPx() }
                            .coerceAtMost(minOf(rect.width, rect.height) * 0.5f)
                }
            anchor.updateSelfBounds(rect, resolvedRadius)
            if (snapshotHost) {
                // 与下方 drawWithContent 位于修饰符链同一位置，坐标原点一致
                anchor.foregroundTopLeftInWindow = coordinates.positionInWindow()
            }
        }
        .drawWithContent {
            if (
                snapshotHost && anchor.isHostHiddenByMorph && size.width >= 1f && size.height >= 1f
            ) {
                recordLayer(snapshotLayer) { this@drawWithContent.drawContent() }
            } else {
                drawContent()
            }
        }
}

@Immutable
data class LiquidMorphEntry(
    val id: String,
    val visible: Boolean,
    val presentation: LiquidMorphPresentation,
    val mode: LiquidMorphMode,
    val anchor: LiquidMorphAnchor?,
    val scrimAlpha: Float = if (presentation == LiquidMorphPresentation.DIALOG) 0.28f else 0f,
    val targetCornerRadius: Dp =
        if (presentation == LiquidMorphPresentation.DIALOG) Radii.Sheet else Radii.Md,
    val offset: DpOffset = DpOffset.Zero,
    val matchAnchorWidth: Boolean = false,
    val minWidth: Dp = if (presentation == LiquidMorphPresentation.DIALOG) 260.dp else 72.dp,
    val maxWidth: Dp = if (presentation == LiquidMorphPresentation.DIALOG) 380.dp else 280.dp,
    val maxHeightFraction: Float =
        if (presentation == LiquidMorphPresentation.DIALOG) 0.82f else 0.60f,
    val dismissOnClickOutside: Boolean = true,
    val dismissOnBackPress: Boolean = true,
    val onDismissRequest: () -> Unit,
    val content: @Composable () -> Unit,
) {
    /** 默认 BUD_DETACH 时让位于锚点偏好的模式。 */
    fun effectiveMode(): LiquidMorphMode =
        if (mode == LiquidMorphMode.BUD_DETACH) anchor?.preferredMode ?: mode else mode
}

/** 管理当前窗口内所有液态形变浮层（菜单 / 弹窗），支持嵌套及中断倒放。 */
@Stable
class LiquidMorphController {
    internal val entries = mutableStateListOf<LiquidMorphEntry>()

    /** 是否存在活跃浮层，供外层条件式 LayerBackdrop 在空闲时零开销。 */
    val hasActiveEntries: Boolean
        get() = entries.isNotEmpty()

    /**
     * 注册或更新一条请求。同时最多一个菜单形变：新菜单出现时，通过 `onDismissRequest`
     * 请求其他仍可见的菜单自行关闭，避免两个菜单同时融球；菜单之上的对话框、对话框里的下拉菜单属嵌套，不受限。
     */
    fun upsert(entry: LiquidMorphEntry) {
        val index = entries.indexOfFirst { it.id == entry.id }
        if (index >= 0) {
            entries[index] = entry
        } else if (entry.visible) {
            if (entry.presentation == LiquidMorphPresentation.MENU) {
                entries
                    .filter {
                        it.visible &&
                            it.presentation == LiquidMorphPresentation.MENU &&
                            it.id != entry.id
                    }
                    .forEach { it.onDismissRequest() }
            }
            entries.add(entry)
        }
    }

    /** 触发倒放收起，条件组合（`if (show) { Dialog }`）离开时也能完整播放回流动画。 */
    fun dismiss(id: String) {
        val index = entries.indexOfFirst { it.id == id }
        if (index >= 0) {
            val existing = entries[index]
            if (existing.visible) {
                entries[index] = existing.copy(visible = false)
            }
        }
    }

    fun remove(id: String) {
        val index = entries.indexOfFirst { it.id == id }
        if (index >= 0) {
            val removed = entries.removeAt(index)
            removed.anchor?.setBridgeHidden(false)
            removed.anchor?.setActiveState(false, 0f)
        }
    }
}

/** 把浮层请求注册到最近的 [LiquidMorphHost]；离开组合时调用 [LiquidMorphController.dismiss]，保证条件渲染的弹窗播完回流动画。 */
@Composable
fun RegisterLiquidMorphOverlay(entry: LiquidMorphEntry) {
    val controller = LocalLiquidMorphController.current ?: return

    SideEffect {
        if (entry.visible || controller.entries.any { it.id == entry.id }) {
            controller.upsert(entry)
        }
    }

    DisposableEffect(controller, entry.id) {
        onDispose {
            controller.dismiss(entry.id)
        }
    }
}

val LocalLiquidMorphController = staticCompositionLocalOf<LiquidMorphController?> { null }
val LocalPageContentBackdrop = staticCompositionLocalOf<Backdrop?> { null }
