package com.zeaolv.astop.designsystem.theme

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** 动效时长换算的纯逻辑（便于 JVM 单元测试）。 */
object MotionMath {
    /** 缩放为 0（开发者选项里关闭了动画）时返回 0；其他缩放值由 Compose 的 `MotionDurationScale` 处理，这里不重复缩放。 */
    fun scaledDuration(baseMillis: Int, durationScale: Float): Int =
        if (durationScale <= 0f) 0 else baseMillis

    fun isReducedMotion(durationScale: Float): Boolean = durationScale <= 0f
}

/**
 * 动效令牌：基于黄金比例时间节奏（160 / 260 / 420 ms）与高帧率物理弹簧曲线。
 *
 * | 令牌                 | 值               |
 * |--------------------|-----------------|
 * | [fast]             | 160 ms，柔和减速     |
 * | [normal]           | 260 ms（160 × φ） |
 * | [slow]             | 420 ms（260 × φ） |
 * | [springDefault]    | 阻尼比 1.0，刚度 420  |
 * | [springExpressive] | 阻尼比 0.82，刚度 380 |
 * | [springSnappy]     | 阻尼比 0.92，刚度 560 |
 *
 * `ANIMATOR_DURATION_SCALE = 0` 时所有动效立即完成：[tween] 时长为 0，弹簧改为 `snap`。
 */
@Immutable
class Motion(val durationScale: Float = 1f) {
    /** 系统"移除动画"已开启。 */
    val reduced: Boolean = MotionMath.isReducedMotion(durationScale)

    val fastMillis: Int = MotionMath.scaledDuration(FAST_MS, durationScale)
    val normalMillis: Int = MotionMath.scaledDuration(NORMAL_MS, durationScale)
    val slowMillis: Int = MotionMath.scaledDuration(SLOW_MS, durationScale)

    /** 按压反馈、开关、勾选。 */
    fun <T> fast(): FiniteAnimationSpec<T> = tween(fastMillis, easing = StandardDecelerate)

    /** 展开收起、淡入淡出、徽章变化。 */
    fun <T> normal(): FiniteAnimationSpec<T> = tween(normalMillis, easing = StandardDecelerate)

    /** 页面转场、底部弹层。 */
    fun <T> slow(): FiniteAnimationSpec<T> = tween(slowMillis, easing = EmphasizedCurve)

    /** 手势跟随、位置变化（临界阻尼无回弹）。 */
    fun <T> springDefault(): FiniteAnimationSpec<T> =
        if (reduced) snap() else spring(dampingRatio = 1f, stiffness = 420f)

    /** 菜单、对话框从锚点展开（带克制呼吸弹性）。 */
    fun <T> springExpressive(): FiniteAnimationSpec<T> =
        if (reduced) snap() else spring(dampingRatio = 0.82f, stiffness = 380f)

    /** 快速跟手切换、滑动吸附、图标态形变。 */
    fun <T> springSnappy(): FiniteAnimationSpec<T> =
        if (reduced) snap() else spring(dampingRatio = 0.92f, stiffness = 560f)

    override fun equals(other: Any?): Boolean =
        other is Motion && other.durationScale == durationScale

    override fun hashCode(): Int = durationScale.hashCode()

    companion object {
        const val FAST_MS = 160
        const val NORMAL_MS = 260
        const val SLOW_MS = 420

        /** 柔和减速曲线（高帧率无急刹感）。 */
        val StandardDecelerate = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

        /** 强调转场曲线（用于弹层与页面级大位移）。 */
        val EmphasizedCurve = CubicBezierEasing(0.38f, 0.0f, 0.20f, 1.0f)
    }
}

/** 读取并监听系统 `ANIMATOR_DURATION_SCALE`，设置变化时更新；读取失败按 1.0。 */
@Composable
fun rememberAnimatorDurationScale(): State<Float> {
    val context = LocalContext.current
    val state = remember { mutableFloatStateOf(1f) }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        fun read() {
            state.floatValue =
                try {
                    Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
                } catch (_: Exception) {
                    1f
                }
        }
        read()
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = read()
            }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return state
}
