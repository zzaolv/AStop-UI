package com.zeaolv.astop.ui.account

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import com.zeaolv.astop.designsystem.theme.AStopColors
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.sdk.LicenseState
import com.zeaolv.astop.ui.common.rememberAmbientSeconds
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

// 授权页的柔光粒子背景。

/** 25 个圆点，每帧 25 次 drawCircle，开销可忽略。 */
private const val BACKDROP_COUNT = 25

/** 循环周期（秒）；各粒子转速是它的整数倍，循环处无接缝。 */
private const val BACKDROP_LOOP_S = 24f

/** 起始时间：不播放动画时，粒子也散在页面各处而不是挤在底部。 */
private const val BACKDROP_START_S = 7.2f

/** 激活中为主色，未授权为危险色，已授权为成功色（试用 / 宽限期为警告色）。 */
internal fun licenseTint(license: LicenseState, busy: Boolean, colors: AStopColors): Color {
    val grace = license.authorized && license.graceUntil != null
    return when {
        busy -> colors.primary
        !license.authorized -> colors.danger
        license.trial || grace -> colors.warning
        else -> colors.success
    }
}

private class BackdropParticles(count: Int) {
    val x = FloatArray(count)
    val phase = FloatArray(count)
    val sway = FloatArray(count)
    val radiusDp = FloatArray(count)
    val rise = IntArray(count)
    val swayCycles = IntArray(count)

    init {
        val r = Random(12345)
        for (i in 0 until count) {
            x[i] = r.nextFloat()
            phase[i] = r.nextFloat()
            sway[i] = 0.02f + r.nextFloat() * 0.04f
            radiusDp[i] = 2f + r.nextFloat() * 12f
            rise[i] = if (i % 4 == 0) 2 else 1
            swayCycles[i] = 1 + i % 3
        }
    }
}

/** 整页柔光背景：自上而下渐隐的主色底 + 缓慢上升的光点，颜色随 [tint] 渐变（800 ms）；光点位置由 0..1 的循环时间推算，绘制阶段读取，不触发重组。 */
@Composable
fun GlowingBackdrop(tint: Color, modifier: Modifier = Modifier) {
    val set = remember { BackdropParticles(BACKDROP_COUNT) }
    val color by
        animateColorAsState(
            targetValue = tint,
            animationSpec = if (AStopTheme.motion.reduced) snap() else tween(800),
            label = "backdropTint",
        )
    val seconds = rememberAmbientSeconds(BACKDROP_START_S)
    val density = LocalDensity.current.density
    Canvas(modifier.graphicsLayer()) {
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, color.copy(alpha = 0.08f))))
        val t = seconds.floatValue / BACKDROP_LOOP_S % 1f
        val w = size.width
        val h = size.height
        for (i in 0 until BACKDROP_COUNT) {
            var y = (set.phase[i] + set.rise[i] * t) % 1f
            y = 1f - y
            val dx = sin(2f * PI.toFloat() * (set.swayCycles[i] * t + set.phase[i])) * set.sway[i]
            drawCircle(
                color.copy(alpha = 0.16f),
                set.radiusDp[i] * density,
                Offset((set.x[i] + dx) * w, y * h),
            )
        }
    }
}

internal fun copyCredential(context: Context, label: String, text: String): Boolean {
    val cm =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    return runCatching { cm.setPrimaryClip(ClipData.newPlainText(label, text)) }.isSuccess
}
