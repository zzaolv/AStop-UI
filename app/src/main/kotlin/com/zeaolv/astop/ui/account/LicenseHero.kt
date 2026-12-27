package com.zeaolv.astop.ui.account

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.LicenseRole
import com.zeaolv.astop.sdk.LicenseState
import com.zeaolv.astop.ui.common.LocalClock
import com.zeaolv.astop.ui.common.rememberAmbientSeconds
import com.zeaolv.astop.ui.settings.licenseSummary
import java.time.Duration
import java.time.Instant
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** 剩余天数环的参照周期；授权总时长未知时按 30 天计。 */
private const val REFERENCE_DAYS = 30f

/** 循环动画的基准周期（秒）；各层转速是它的整数倍，循环处无接缝。 */
private const val LOOP_S = 12f

private const val PARTICLE_COUNT = 12
private const val CONFETTI_COUNT = 40
private const val CONFETTI_MS = 1_200

private enum class EmblemMode {
    Locked,
    Busy,
    Authorized,
}

internal fun remainingDays(expiry: Instant, now: Instant = Instant.now()): Int {
    val seconds = Duration.between(now, expiry).seconds
    return ((seconds + 86_399L) / 86_400L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
}

/**
 * 授权英雄卡。
 *
 * @param busy 激活进行中：显示钥匙图标与不定进度环。
 * @param celebrate 递增的触发计数；每次变化（且大于 0）播放一次彩纸，减弱动效时跳过。
 * @param compact 紧凑版（账户中心用）：左图标右文字，无粒子与彩纸。
 */
@Composable
fun LicenseHero(
    license: LicenseState,
    busy: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    celebrate: Int = 0,
    onClick: (() -> Unit)? = null,
) {
    val colors = AStopTheme.colors
    val reduced = AStopTheme.motion.reduced
    val clock = LocalClock.current
    val grace = license.authorized && license.graceUntil != null
    val mode =
        when {
            busy -> EmblemMode.Busy
            license.authorized -> EmblemMode.Authorized
            else -> EmblemMode.Locked
        }
    val tint = licenseTint(license, busy, colors)
    val days =
        if (license.authorized)
            license.expiry?.let { remember(it) { remainingDays(it, clock.instant()) } }
        else null
    val fraction = days?.let { (it / REFERENCE_DAYS).coerceIn(0f, 1f) }

    // 紧凑版没有粒子，已授权的徽标又是静止的，不需要计时
    val seconds = rememberAmbientSeconds(enabled = !compact || mode != EmblemMode.Authorized)

    AStopCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        if (compact) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
            ) {
                Emblem(mode, fraction, tint, 64.dp, seconds, reduced)
                HeroText(license, busy, days, grace, Modifier.weight(1f), centered = false)
                Icon(
                    AStopIcons.chevronRight.outline,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            Box(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
                ) {
                    Box(Modifier.size(HERO_AREA), contentAlignment = Alignment.Center) {
                        Particles(tint, seconds, Modifier.matchParentSize())
                        Emblem(mode, fraction, tint, HERO_EMBLEM, seconds, reduced)
                    }
                    HeroText(license, busy, days, grace, Modifier.fillMaxWidth(), centered = true)
                }
                ConfettiBurst(celebrate, Modifier.matchParentSize())
            }
        }
    }
}

private val HERO_EMBLEM = 120.dp
private val HERO_AREA = 168.dp

@Composable
private fun HeroText(
    license: LicenseState,
    busy: Boolean,
    days: Int?,
    grace: Boolean,
    modifier: Modifier,
    centered: Boolean,
) {
    val colors = AStopTheme.colors
    val align = if (centered) Alignment.CenterHorizontally else Alignment.Start
    Column(
        modifier,
        horizontalAlignment = align,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        HeroTitle(
            if (busy) stringResource(R.string.license_busy_title) else licenseSummary(license),
            centered,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (grace) {
                StatusBadge(
                    stringResource(R.string.license_grace_badge),
                    colors.warning,
                    size = BadgeSize.Small,
                )
            }
            license.role?.let {
                StatusBadge(
                    stringResource(
                        if (it == LicenseRole.PRIMARY) R.string.role_primary
                        else R.string.role_secondary
                    ),
                    colors.info,
                    size = BadgeSize.Small,
                )
            }
        }
        if (days != null) {
            Text(
                stringResource(R.string.license_days_left, days),
                style = AStopTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HeroTitle(text: String, centered: Boolean) {
    Text(
        text,
        style = AStopTheme.typography.title,
        color = AStopTheme.colors.onSurface,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
    )
}

/** 徽标：未授权为反向转动的双层虚线弧 + 锁；激活中为不定进度环 + 钥匙；已授权为实心环（有到期日时为剩余天数环），对勾弹簧弹入。 */
@Composable
private fun Emblem(
    mode: EmblemMode,
    fraction: Float?,
    tint: Color,
    size: Dp,
    seconds: FloatState,
    reduced: Boolean,
) {
    val density = LocalDensity.current
    val strokePx = with(density) { (size * 0.045f).toPx() }
    val solid = remember(strokePx) { Stroke(strokePx, cap = StrokeCap.Round) }
    val thin = remember(strokePx) { Stroke(strokePx * 0.55f, cap = StrokeCap.Round) }
    val dashed =
        remember(strokePx) {
            Stroke(
                strokePx,
                cap = StrokeCap.Round,
                pathEffect =
                    PathEffect.dashPathEffect(floatArrayOf(strokePx * 2.4f, strokePx * 2.4f)),
            )
        }

    // 对勾弹入：scale 0 -> 1，低回弹
    val pop = remember { Animatable(0f) }
    LaunchedEffect(mode, reduced) {
        if (mode != EmblemMode.Authorized) {
            pop.snapTo(0f)
        } else if (reduced) {
            pop.snapTo(1f)
        } else {
            pop.snapTo(0f)
            pop.animateTo(
                1f,
                spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow),
            )
        }
    }

    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val inset = strokePx
            val outerR = this.size.minDimension / 2f - inset
            val topLeftOuter = Offset(center.x - outerR, center.y - outerR)
            val outerSize = Size(outerR * 2, outerR * 2)
            val innerR = outerR * 0.78f
            val topLeftInner = Offset(center.x - innerR, center.y - innerR)
            val innerSize = Size(innerR * 2, innerR * 2)
            when (mode) {
                EmblemMode.Locked -> {
                    val t = seconds.floatValue / LOOP_S % 1f
                    rotate(t * 360f) {
                        drawArc(
                            tint.copy(alpha = 0.85f),
                            0f,
                            280f,
                            false,
                            topLeftOuter,
                            outerSize,
                            style = dashed,
                        )
                    }
                    rotate(-t * 720f) {
                        drawArc(
                            tint.copy(alpha = 0.55f),
                            40f,
                            200f,
                            false,
                            topLeftInner,
                            innerSize,
                            style = thin,
                        )
                    }
                }
                EmblemMode.Busy -> {
                    val t = seconds.floatValue / LOOP_S % 1f
                    drawArc(
                        tint.copy(alpha = 0.18f),
                        0f,
                        360f,
                        false,
                        topLeftOuter,
                        outerSize,
                        style = solid,
                    )
                    rotate(t * 1080f) {
                        drawArc(tint, 0f, 100f, false, topLeftOuter, outerSize, style = solid)
                    }
                    rotate(-t * 720f) {
                        drawArc(
                            tint.copy(alpha = 0.5f),
                            90f,
                            120f,
                            false,
                            topLeftInner,
                            innerSize,
                            style = thin,
                        )
                    }
                }
                EmblemMode.Authorized -> {
                    drawArc(
                        tint.copy(alpha = 0.18f),
                        0f,
                        360f,
                        false,
                        topLeftOuter,
                        outerSize,
                        style = solid,
                    )
                    val sweep = 360f * (fraction ?: 1f)
                    drawArc(tint, -90f, sweep, false, topLeftOuter, outerSize, style = solid)
                    drawArc(
                        tint.copy(alpha = 0.25f),
                        0f,
                        360f,
                        false,
                        topLeftInner,
                        innerSize,
                        style = thin,
                    )
                }
            }
        }
        val icon =
            when (mode) {
                EmblemMode.Locked -> AStopIcons.lock.outline
                EmblemMode.Busy -> AStopIcons.key.outline
                EmblemMode.Authorized -> AStopIcons.check.outline
            }
        Icon(
            icon,
            contentDescription = null,
            tint = tint,
            modifier =
                Modifier.size(size * 0.38f).graphicsLayer {
                    if (mode == EmblemMode.Authorized) {
                        val s = pop.value
                        scaleX = s
                        scaleY = s
                    }
                },
        )
    }
}

private class ParticleSet(count: Int) {
    val phase = FloatArray(count)
    val radius = FloatArray(count)
    val speed = IntArray(count)
    val twinkle = FloatArray(count)
    val dot = FloatArray(count)

    init {
        val r = Random(7)
        for (i in 0 until count) {
            phase[i] = r.nextFloat()
            radius[i] = 0.55f + r.nextFloat() * 0.45f
            speed[i] = if (i % 3 == 0) 2 else 1
            twinkle[i] = r.nextFloat()
            dot[i] = 1.5f + r.nextFloat() * 2.5f
        }
    }
}

/** 徽标背后的柔光粒子（最多 12 个）；绘制阶段读取 [seconds]，不触发重组。 */
@Composable
private fun Particles(tint: Color, seconds: FloatState, modifier: Modifier) {
    val set = remember { ParticleSet(PARTICLE_COUNT) }
    val density = LocalDensity.current.density
    Canvas(modifier.graphicsLayer()) {
        val t = seconds.floatValue / LOOP_S % 1f
        val c = center
        val reach = min(size.width, size.height) / 2f
        for (i in 0 until PARTICLE_COUNT) {
            val a = 2f * PI.toFloat() * (set.speed[i] * t + set.phase[i])
            val r = reach * set.radius[i]
            val x = c.x + cos(a) * r
            val y = c.y + sin(a) * r * 0.85f
            val tw = 0.5f + 0.5f * sin(2f * PI.toFloat() * (t * 2f + set.twinkle[i]))
            drawCircle(tint.copy(alpha = 0.12f + 0.28f * tw), set.dot[i] * density, Offset(x, y))
        }
    }
}

private class ConfettiSet(count: Int) {
    val angle = FloatArray(count)
    val speed = FloatArray(count)
    val spin = FloatArray(count)
    val size = FloatArray(count)
    val color = IntArray(count)

    init {
        val r = Random(21)
        for (i in 0 until count) {
            angle[i] = r.nextFloat() * 2f * PI.toFloat()
            speed[i] = 0.35f + r.nextFloat() * 0.65f
            spin[i] = (r.nextFloat() - 0.5f) * 3f
            size[i] = 4f + r.nextFloat() * 4f
            color[i] = r.nextInt(5)
        }
    }
}

/** [trigger] 每变化一次（且 > 0）播放约 1.2 秒；减弱动效时不播放。 */
@Composable
private fun ConfettiBurst(trigger: Int, modifier: Modifier) {
    val reduced = AStopTheme.motion.reduced
    val set = remember { ConfettiSet(CONFETTI_COUNT) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger <= 0 || reduced) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(CONFETTI_MS, easing = LinearEasing))
        progress.snapTo(0f)
    }
    val colors = AStopTheme.colors
    val c0 = colors.success
    val c1 = colors.info
    val c2 = colors.warning
    val c3 = colors.danger
    val c4 = colors.primary
    val density = LocalDensity.current.density
    Canvas(modifier.graphicsLayer()) {
        val p = progress.value
        if (p <= 0f || p >= 1f) return@Canvas
        val ease = 1f - (1f - p) * (1f - p) * (1f - p)
        val reach = size.width * 0.5f
        val origin = Offset(center.x, size.height * 0.38f)
        val alpha = if (p < 0.6f) 1f else (1f - p) / 0.4f
        for (i in 0 until CONFETTI_COUNT) {
            val x = origin.x + cos(set.angle[i]) * set.speed[i] * reach * ease
            val y =
                origin.y + sin(set.angle[i]) * set.speed[i] * reach * ease + p * p * reach * 0.7f
            val base =
                when (set.color[i]) {
                    0 -> c0
                    1 -> c1
                    2 -> c2
                    3 -> c3
                    else -> c4
                }
            val w = set.size[i] * density
            rotate(set.spin[i] * p * 360f, Offset(x, y)) {
                drawRect(
                    base.copy(alpha = alpha),
                    topLeft = Offset(x - w / 2f, y - w / 4f),
                    size = Size(w, w / 2f),
                )
            }
        }
    }
}
