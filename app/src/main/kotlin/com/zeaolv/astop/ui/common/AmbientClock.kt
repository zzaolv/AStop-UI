package com.zeaolv.astop.ui.common

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.zeaolv.astop.designsystem.theme.AStopTheme

/** 两次更新的最短间隔。60 / 90 Hz 屏幕逐帧更新，120 / 144 Hz 隔一帧更新；间隔始终是整数个屏幕帧，运动均匀。 */
private const val MIN_STEP_NANOS = 10_000_000L

/** 最近一次更新的帧时间，所有装饰动画共用，让同一页的多个动画落在同一帧，合并为一次重绘。只在主线程读写。 */
private var lastStep = 0L

/** 这一帧是否更新；与 [last] 同一帧时也更新。 */
internal fun ambientStepDue(frame: Long, last: Long): Boolean =
    frame - last !in 1 until MIN_STEP_NANOS

/**
 * 装饰动画共用的时间（秒），从 [initial] 开始，页面可见期间持续前进；在绘制阶段读取，不触发重组。
 *
 * 页面不可见、系统"移除动画"或 [enabled] 为 `false`（画面当前是静止的）时停在当前值，不唤醒 CPU。
 *
 * 读取它的绘制内容要放进单独的 `graphicsLayer`，否则每次更新都会带着所在的玻璃卡片重新取样、模糊。
 */
@Composable
internal fun rememberAmbientSeconds(initial: Float = 0f, enabled: Boolean = true): FloatState {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val running =
        enabled && lifecycle.isAtLeast(Lifecycle.State.STARTED) && !AStopTheme.motion.reduced
    val seconds = remember { mutableFloatStateOf(initial) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        val base = seconds.floatValue
        var start = 0L
        while (true) {
            withInfiniteAnimationFrameNanos { frame ->
                if (start == 0L) start = frame
                if (ambientStepDue(frame, lastStep)) {
                    lastStep = frame
                    seconds.floatValue = base + (frame - start) / 1_000_000_000f
                }
            }
        }
    }
    return seconds
}
