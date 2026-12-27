package com.zeaolv.astop.ui.common

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex

/**
 * 堆叠效果：卡片滚到内容区顶部（顶栏下沿）后钉住，下一张卡片从下方滑上来盖住它；被盖住的部分越多，它缩得越小、越透明， 完全被盖住时透明度为 0，不会文字压文字。序号大的画在上面。在
 * graphicsLayer 绘制阶段读取 [LazyListState.layoutInfo]，滚动不触发重组。只用于卡片类条目：日期标题等无背景的行不要钉住。
 *
 * @param key 与 `items(key = …)` 相同，用来在可见项里找到自己。
 * @param index 列表序号，决定叠放次序。
 */
fun Modifier.stackEffect(state: LazyListState, key: Any, index: Int, enabled: Boolean): Modifier =
    if (!enabled) this
    else
        zIndex(STACK_Z_BASE + index).graphicsLayer {
            val info = state.layoutInfo
            val visible = info.visibleItemsInfo
            val pos = visible.indexOfFirst { it.key == key }
            if (pos < 0) return@graphicsLayer
            val item = visible[pos]
            // 内容区顶部：viewportStartOffset 为 -beforeContentPadding，两者相加即顶栏下沿
            val top = info.viewportStartOffset + info.beforeContentPadding
            val distance = item.offset - top
            if (distance >= 0) return@graphicsLayer
            translationY = -distance.toFloat()
            val height = item.size.coerceAtLeast(1).toFloat()
            val next = visible.getOrNull(pos + 1)
            val covered =
                if (next != null) {
                    ((top + item.size - next.offset) / height).coerceIn(0f, 1f)
                } else {
                    (-distance / height).coerceIn(0f, 1f)
                }
            val eased = covered * covered * (3f - 2f * covered)
            val scale = 1f - (1f - STACK_MIN_SCALE) * eased
            scaleX = scale
            scaleY = scale
            // 缩小以顶边为原点，钉住的位置不动
            transformOrigin = TransformOrigin(0.5f, 0f)
            alpha = 1f - eased
        }

/** 淡入 400 ms、淡出 200 ms、位移弹簧；减少动态效果时不做动画。 */
fun LazyItemScope.listItemMotion(reduced: Boolean): Modifier =
    if (reduced) Modifier.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null)
    else
        Modifier.animateItem(
            fadeInSpec = tween(durationMillis = 400, easing = LinearOutSlowInEasing),
            placementSpec =
                spring<IntOffset>(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
            fadeOutSpec = tween(durationMillis = 200),
        )

private const val STACK_Z_BASE = 100f

private const val STACK_MIN_SCALE = 0.92f
