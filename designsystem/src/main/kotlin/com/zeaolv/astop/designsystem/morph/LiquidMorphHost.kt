// AStop 液态形变浮层宿主。
package com.zeaolv.astop.designsystem.morph

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardStyle

/**
 * 同窗口液态形变浮层宿主（菜单 / 弹窗从触发控件融球流出）。
 *
 * 内容子树被包进"条件式单遍 LayerBackdrop"：没有活跃浮层时直接绘制内容，零离屏录制；
 * 只有液态玻璃风格且存在活跃浮层时才录制一遍，供融球折射取样。宿主包住整棵界面树，录制结果已含各页面的 背景与内容，所以 [backdrop]
 * 通常不用传。[LocalLiquidMorphController] 由本宿主提供，没有宿主时 `GlassDropdownMenu` 与 `AnchoredDialog` 回退为 M3
 * `DropdownMenu` / `Dialog`。
 *
 * 安装：撑满窗口，放在 `AStopTheme` 之内（浮层读取主题色、卡片风格与动效令牌）、主导航外层， 且在 `AStopPage` / `GlassChromeLayer`
 * 之外（浮层才能折射页面背景与滚动内容）：
 *
 * ```
 * AStopTheme(appearance) {
 *     LiquidMorphHost { AStopNavHost(...) }
 * }
 * ```
 *
 * 同一窗口只装一个；`ModalBottomSheet` 等独立窗口里需要菜单时，在其内容里再装一个并传 `fillMaxSize = false`。
 *
 * @param backdrop 额外的取样源（如窗口底层壁纸）。
 * @param fillMaxSize 是否撑满父级；弹层窗口里传 `false`。
 */
@Composable
fun LiquidMorphHost(
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    fillMaxSize: Boolean = true,
    content: @Composable () -> Unit,
) {
    val controller = remember { LiquidMorphController() }
    val pageContentBackdrop = rememberLayerBackdrop()
    val combinedBackdrop: Backdrop =
        if (backdrop != null) rememberCombinedBackdrop(backdrop, pageContentBackdrop)
        else pageContentBackdrop
    val liquid = AStopTheme.cardStyle == CardStyle.LiquidGlass
    var hostTopLeftInWindow by remember { mutableStateOf(Offset.Zero) }

    val rootModifier = if (fillMaxSize) modifier.fillMaxSize() else modifier
    val contentModifier = if (fillMaxSize) Modifier.fillMaxSize() else Modifier
    val active = controller.hasActiveEntries

    Box(
        modifier =
            rootModifier.onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    hostTopLeftInWindow = coords.positionInWindow()
                }
            }
    ) {
        // 内容层：仅液态玻璃且有活跃浮层时才挂 layerBackdrop 录制
        Box(
            modifier =
                contentModifier.then(
                    if (liquid && active) Modifier.layerBackdrop(pageContentBackdrop) else Modifier
                )
        ) {
            CompositionLocalProvider(
                LocalLiquidMorphController provides controller,
                LocalPageContentBackdrop provides combinedBackdrop,
            ) {
                content()
            }
        }

        // 覆盖层用 matchParentSize 与宿主对齐，不撑高弹层窗口
        if (active) {
            CompositionLocalProvider(
                LocalLiquidMorphController provides controller,
                LocalPageContentBackdrop provides combinedBackdrop,
            ) {
                Box(modifier = Modifier.matchParentSize()) {
                    controller.entries.forEach { entry ->
                        key(entry.id) {
                            LiquidMorphOverlayItem(
                                entry = entry,
                                backdrop = combinedBackdrop,
                                hostTopLeftInWindow = hostTopLeftInWindow,
                                onExited = controller::remove,
                            )
                        }
                    }
                }
            }
        }
    }
}
