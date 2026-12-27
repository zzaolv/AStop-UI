package com.zeaolv.astop.designsystem.glass

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.LocalCardStyle
import kotlin.math.ceil
import kotlinx.coroutines.delay

@Immutable
data class ProbeVerdict(
    /** 建议的默认卡片风格。证据不足（[conclusive] 为 false）时保持液态玻璃，不擅自降级。 */
    val recommended: CardStyle,
    /** 帧时间 P90（毫秒）；无样本时为 0。 */
    val p90Ms: Double,
    /** 预算（毫秒）：一个刷新周期，120 Hz 约 8.3 ms。 */
    val budgetMs: Double,
    /** 参与统计的帧数（已去掉预热帧）。 */
    val sampleCount: Int,
    /** 样本数是否足够下结论。 */
    val conclusive: Boolean,
)

/**
 * 设备分级判定：由帧时间序列与刷新率得出建议风格，纯函数。
 * - 预算 = 一个刷新周期 = `1000 / 刷新率`（120 Hz 为 8.3 ms，60 Hz 为 16.7 ms）；
 * - P90 ≤ 预算：液态玻璃；
 * - P90 ≤ 预算 × [GLASS_FACTOR]：玻璃（去掉透镜，模糊成本约减半）；
 * - 更差：Material（不取样）。
 */
object GlassPerformanceEvaluator {
    /** "玻璃"风格可承受的预算倍数。 */
    const val GLASS_FACTOR = 2.0

    /** 丢弃的预热帧数（首帧含着色器编译与布局）。 */
    const val DEFAULT_WARM_UP_FRAMES = 10

    /** 下结论所需的最少样本数。 */
    const val DEFAULT_MIN_SAMPLES = 30

    /** 刷新率对应的帧预算（毫秒）；刷新率不合法时按 60 Hz。 */
    fun budgetMs(refreshRateHz: Float): Double =
        if (refreshRateHz.isFinite() && refreshRateHz >= 24f) 1000.0 / refreshRateHz
        else 1000.0 / 60.0

    /** 最近秩百分位（`percent` 取 0..100）；空序列返回 0。 */
    fun percentile(values: List<Double>, percent: Double): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val rank = ceil(percent / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    fun evaluate(
        frameTimesMs: List<Double>,
        refreshRateHz: Float,
        warmUpFrames: Int = DEFAULT_WARM_UP_FRAMES,
        minSamples: Int = DEFAULT_MIN_SAMPLES,
    ): ProbeVerdict {
        val budget = budgetMs(refreshRateHz)
        val samples = frameTimesMs.drop(warmUpFrames.coerceAtLeast(0)).filter { it.isFinite() }
        if (samples.size < minSamples) {
            return ProbeVerdict(CardStyle.LiquidGlass, 0.0, budget, samples.size, false)
        }
        val p90 = percentile(samples, 90.0)
        val style =
            when {
                p90 <= budget -> CardStyle.LiquidGlass
                p90 <= budget * GLASS_FACTOR -> CardStyle.Glass
                else -> CardStyle.Material
            }
        return ProbeVerdict(style, p90, budget, samples.size, true)
    }
}

/**
 * 首次启动的玻璃性能探测：把 [GlassProbeContent] 放进窗口（放在启动页之下；不要用 alpha = 0， 完全透明的内容不会被绘制），同时调用 [measure]，约 2
 * 秒后得到 [ProbeVerdict]。结果的持久化与是否采纳由 App 负责。
 *
 * 帧时间取 `FrameMetrics.TOTAL_DURATION`（vsync 到 GPU 完成的总耗时），比相邻帧间隔更能反映渲染成本， 因为帧间隔被 vsync
 * 对齐，健康设备也恰好贴着预算。
 */
class GlassPerformanceProbe(private val durationMs: Long = 2_000L) {
    /**
     * 在 [window] 上采集 [durationMs] 毫秒的帧时间并给出结论。必须在主线程的协程里调用。
     *
     * @param refreshRateHz 实际刷新率，见 [currentRefreshRate]。
     */
    suspend fun measure(window: Window, refreshRateHz: Float): ProbeVerdict {
        val frames = ArrayList<Double>(512)
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            // metrics 对象会被复用，必须在回调里取值。
            frames += metrics.getMetric(FrameMetrics.TOTAL_DURATION) / NANOS_PER_MILLI
        }
        window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper()))
        try {
            delay(durationMs)
        } finally {
            window.removeOnFrameMetricsAvailableListener(listener)
        }
        return GlassPerformanceEvaluator.evaluate(frames.toList(), refreshRateHz)
    }

    companion object {
        private const val NANOS_PER_MILLI = 1_000_000.0

        /** 当前显示器刷新率；取不到时按 60 Hz。 */
        fun currentRefreshRate(context: Context): Float =
            try {
                context.display.refreshRate
            } catch (_: UnsupportedOperationException) {
                60f
            }
    }
}

/**
 * 探测负载：一页带透镜的液态玻璃卡片在渐变背景上持续纵向移动，模拟滚动时每帧重新取样。 自带取样层，不依赖外层 `AStopPage`。
 *
 * @param cardCount 同屏卡片数量，默认 8（约一屏的卡片数）。
 */
@Composable
fun GlassProbeContent(modifier: Modifier = Modifier, cardCount: Int = 8) {
    val backdrop = rememberLayerBackdrop {
        drawRect(Color(0xFF30343A))
        drawContent()
    }
    val transition = rememberInfiniteTransition(label = "glass-probe")
    val progress by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
            label = "glass-probe-offset",
        )
    CompositionLocalProvider(
        LocalLayerBackdrop provides backdrop,
        LocalScrollDegradation provides null,
        LocalCardStyle provides CardStyle.LiquidGlass,
    ) {
        Box(modifier.fillMaxSize().clipToBounds()) {
            Box(
                Modifier.fillMaxSize()
                    .layerBackdrop(backdrop)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF3A7BD5), Color(0xFFB06AB3), Color(0xFFF2994A))
                        )
                    )
            )
            Column(
                Modifier.fillMaxWidth().graphicsLayer { translationY = -progress * 160.dp.toPx() }
            ) {
                repeat(cardCount) {
                    GlassSurface(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Box(Modifier.fillMaxWidth().height(88.dp))
                    }
                }
            }
        }
    }
}
