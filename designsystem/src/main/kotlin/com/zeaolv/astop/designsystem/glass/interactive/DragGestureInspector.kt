package com.zeaolv.astop.designsystem.glass.interactive

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.util.fastFirstOrNull

/**
 * 拖拽手势检查器：与 `detectDragGestures` 不同，按下即回调 [onDragStart]（不等 touch slop），
 * 也不要求事件未被消费。用于按压即有反馈的组件（底栏、开关、滑块）。
 *
 * 改编自 Kyant0/AndroidLiquidGlass catalog（Apache-2.0）。
 *
 * @param onDragStart 按下时回调。
 * @param onDragEnd 抬起时回调。
 * @param onDragCancel 指针丢失时回调。
 * @param consume 是否消费位移。传 `false` 时只旁观，不妨碍同一位置的点击与外层滚动；位移被别人（如列表滚动）消费后按取消处理。
 * @param onDrag 每次位移回调。
 */
suspend fun PointerInputScope.inspectDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit = {},
    onDragEnd: (change: PointerInputChange) -> Unit = {},
    onDragCancel: () -> Unit = {},
    consume: Boolean = true,
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        onDragStart(down)
        var pointerId: PointerId = down.id

        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.fastFirstOrNull { it.id == pointerId }
            if (change == null) {
                onDragCancel()
                break
            }

            if (change.changedToUpIgnoreConsumed()) {
                onDragEnd(change)
                break
            }

            val dragAmount = change.positionChange()
            if (dragAmount != Offset.Zero) {
                if (consume) change.consume()
                onDrag(change, dragAmount)
            }
            if (!consume) {
                val settled = awaitPointerEvent(PointerEventPass.Final)
                if (settled.changes.fastFirstOrNull { it.id == pointerId }?.isConsumed == true) {
                    onDragCancel()
                    break
                }
            }
        }
    }
}
