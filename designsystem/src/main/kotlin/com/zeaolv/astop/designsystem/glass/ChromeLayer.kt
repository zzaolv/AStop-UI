package com.zeaolv.astop.designsystem.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardStyle

/** 悬浮界面框架（顶栏、底栏、悬浮按钮）的取样源，由 [GlassChromeLayer] 提供，层外为 `null`；含页面背景层与滚动内容层，框架玻璃因此能折射滚到下面的内容。 */
val LocalChromeBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * 内容 + 悬浮框架的取样结构：
 *
 * ```
 * AStopPage
 * ├─ Box(layerBackdrop(bgLayer))            // 背景：底色 + 流光 / 图片 / 视频（LocalLayerBackdrop）
 * └─ GlassChromeLayer
 *      ├─ Box(layerBackdrop(contentLayer))  // [content]：可滚动内容（卡片等）
 *      └─ [chrome]                          // 顶栏 / 底栏 / 悬浮按钮，同一 Box 的后续兄弟
 *           取样源 = combined(bgLayer, contentLayer)  → [LocalChromeBackdrop]
 * ```
 *
 * - 卡片仍只从 bgLayer 取样，不互相取样；只有 [chrome] 看得到 [content]。
 * - 没有页面背景层（[LocalLayerBackdrop] 为 `null`）时，chrome 只取样内容层。
 * - 可嵌套（Tab 容器一层放底栏，Tab 内页面一层放顶栏）：各层 chrome 取样"页面背景 + 本层内容"， 外层内容已包含内层的全部绘制结果。
 *
 * @param chrome 叠在 [content] 之上的悬浮框架，内部经 [LocalChromeBackdrop] 取得取样源。
 * @param content 可滚动内容，被 chrome 取样。
 */
@Composable
fun GlassChromeLayer(
    modifier: Modifier = Modifier,
    chrome: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    // Material 风格下顶/底栏不取样背景，跳过整屏 layerBackdrop 离屏录制以消除滚动额外纹理拷贝
    if (AStopTheme.cardStyle == CardStyle.Material) {
        Box(modifier = modifier) {
            Box(modifier = Modifier.fillMaxSize(), content = content)
            CompositionLocalProvider(LocalChromeBackdrop provides null) { chrome() }
        }
        return
    }
    val pageBackdrop = LocalLayerBackdrop.current
    val contentLayer = rememberLayerBackdrop()
    val chromeBackdrop: Backdrop =
        if (pageBackdrop != null) rememberCombinedBackdrop(pageBackdrop, contentLayer)
        else contentLayer

    Box(modifier = modifier) {
        Box(modifier = Modifier.fillMaxSize().layerBackdrop(contentLayer), content = content)
        CompositionLocalProvider(LocalChromeBackdrop provides chromeBackdrop) { chrome() }
    }
}
