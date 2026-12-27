package com.zeaolv.astop.designsystem.glass

import android.os.SystemClock
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

object ScrollDegradationPolicy {
    /** 静止多久后恢复完整效果。 */
    const val RESTORE_DELAY_MS = 150L

    /** 降级期间模糊半径的缩放系数（减半）。 */
    const val BLUR_FACTOR = 0.5f
}

/**
 * 滚动降级的时序逻辑（纯 Kotlin，便于 JVM 单元测试）：滚动或惯性滑动期间降级，停止后再静止 [restoreDelayMs]
 * 才恢复，静止期间再次滚动则重新计时。调用方传入单调时间（毫秒）。
 */
class ScrollDegradationMachine(
    private val restoreDelayMs: Long = ScrollDegradationPolicy.RESTORE_DELAY_MS
) {
    private var scrolling = false
    private var hasEnded = false
    private var lastEndMs = 0L

    /** 报告 `ScrollableState.isScrollInProgress`（含惯性滑动）的变化。 */
    fun onScrollInProgress(inProgress: Boolean, nowMs: Long) {
        if (inProgress) {
            scrolling = true
        } else if (scrolling) {
            scrolling = false
            hasEnded = true
            lastEndMs = nowMs
        }
    }

    fun isDegraded(nowMs: Long): Boolean =
        scrolling || (hasEnded && nowMs - lastEndMs < restoreDelayMs)

    /** 距离恢复还需多少毫秒；正在滚动或已经恢复时返回 `null`。 */
    fun millisUntilRestore(nowMs: Long): Long? {
        if (scrolling || !hasEnded) return null
        val remaining = lastEndMs + restoreDelayMs - nowMs
        return if (remaining > 0) remaining else null
    }
}

/**
 * 页面级滚动降级状态。[degraded] 是 Compose `State`，**只能在绘制阶段读取** （`drawBackdrop` 的 `effects` / `onDraw*`
 * lambda 内），这样滚动开始 / 结束只触发重绘，不触发重组。
 */
@Stable
class ScrollDegradationState(
    restoreDelayMs: Long = ScrollDegradationPolicy.RESTORE_DELAY_MS,
    private val clock: () -> Long = SystemClock::uptimeMillis,
) {
    private val machine = ScrollDegradationMachine(restoreDelayMs)

    /** 是否降级：关闭透镜、模糊半径减半。请在绘制阶段读取。 */
    var degraded: Boolean by mutableStateOf(false)
        private set

    /** 跟踪滚动状态流直到协程取消，通常由 [ScrollDegradationTracker] 驱动。 */
    suspend fun track(isScrollInProgress: Flow<Boolean>) {
        isScrollInProgress.collectLatest { inProgress ->
            val now = clock()
            machine.onScrollInProgress(inProgress, now)
            degraded = machine.isDegraded(now)
            val wait = machine.millisUntilRestore(now)
            if (wait != null) {
                // 被下一次 isScrollInProgress 变化（collectLatest）取消时，不会恢复。
                delay(wait)
                degraded = machine.isDegraded(clock())
            }
        }
    }
}

/** 当前页面的滚动降级状态；由 `AStopPage` 提供，页面外为 `null`（不降级）。 */
val LocalScrollDegradation = compositionLocalOf<ScrollDegradationState?> { null }

/**
 * 把列表 / 滚动容器接入页面的滚动降级，放在列表所在的组合里即可，支持所有 `ScrollableState`：
 *
 * ```
 * val listState = rememberLazyListState()
 * ScrollDegradationTracker(listState)
 * LazyColumn(state = listState) { ... }
 * ```
 *
 * `isScrollInProgress` 在 `snapshotFlow` 内读取，不会触发这里的重组。
 */
@Composable
fun ScrollDegradationTracker(state: ScrollableState) {
    ScrollDegradationTracker { state.isScrollInProgress }
}

/** 同上，接受任意"是否正在滚动"的读取函数。 */
@Composable
fun ScrollDegradationTracker(isScrollInProgress: () -> Boolean) {
    val page = LocalScrollDegradation.current ?: return
    val latest by rememberUpdatedState(isScrollInProgress)
    LaunchedEffect(page) { page.track(snapshotFlow { latest() }) }
}
