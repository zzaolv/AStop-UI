package com.zeaolv.astop.ui.apps

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AppStatusKind
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.color
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.AppFilter
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppState
import com.zeaolv.astop.sdk.AppSummary
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.FreezeMode
import com.zeaolv.astop.sdk.RunningScopeCounts
import com.zeaolv.astop.ui.common.AppIcon

/**
 * 概览页「正在运行」卡与「核心」页配置摘要共用。
 *
 * @param configTotal 三方应用总数（应用配置页默认不含系统应用）。
 * @param configFreeze 三方应用里"冻结"模式的数量；[configExempt] 为"豁免"模式的数量。
 * @param runningIcons 运行中应用的前几个（前台优先，三方优先），用作入口卡的小图标。
 */
@Immutable
data class AppsDigest(
    val configTotal: Int,
    val configFreeze: Int,
    val configExempt: Int,
    val runningIcons: List<AppKey>,
    val thirdParty: RunningScopeCounts? = null,
    val system: RunningScopeCounts? = null,
    val systemIcons: Set<AppKey> = emptySet(),
)

/** 按运行范围取计数：全部 = 三方 + 系统；缺分范围计数时为 null。 */
fun scopeCounts(
    scope: AppScope,
    thirdParty: RunningScopeCounts?,
    system: RunningScopeCounts?,
): RunningScopeCounts? =
    when (scope) {
        AppScope.THIRD_PARTY -> thirdParty
        AppScope.SYSTEM -> system
        AppScope.ALL -> if (thirdParty != null && system != null) thirdParty + system else null
    }

private fun List<AppSummary>.runningCounts() =
    RunningScopeCounts(
        foreground = count { it.state == AppState.FOREGROUND },
        background = count { it.state == AppState.BACKGROUND },
        frozen = count { it.state == AppState.FROZEN },
    )

private const val DIGEST_PAGE = 200
private const val DIGEST_MAX_PAGES = 50
private const val DIGEST_ICONS = 30

/** 拉取全部应用并汇总；由调用方在计数变化等时机调用。 */
suspend fun loadAppsDigest(client: CoreClient): AppsDigest {
    val all = ArrayList<AppSummary>()
    var cursor: String? = null
    var pages = 0
    do {
        val page = client.apps.list(AppFilter(), cursor, DIGEST_PAGE)
        all += page.items
        cursor = page.nextCursor
        pages++
    } while (cursor != null && pages < DIGEST_MAX_PAGES)
    val thirdParty = all.filter { !it.system }
    val running = all.filter { it.state != AppState.NOT_RUNNING }
    val icons =
        running
            .sortedWith(
                compareBy<AppSummary> { if (it.state == AppState.FOREGROUND) 0 else 1 }
                    .thenBy { if (it.system) 1 else 0 }
            )
            .take(DIGEST_ICONS)
            .map { it.key }
    return AppsDigest(
        configTotal = thirdParty.size,
        configFreeze = thirdParty.count { it.mode == FreezeMode.FREEZE && !it.critical },
        configExempt = thirdParty.count { it.mode == FreezeMode.EXEMPT && !it.critical },
        runningIcons = icons,
        thirdParty = running.filter { !it.system }.runningCounts(),
        system = running.filter { it.system }.runningCounts(),
        systemIcons = running.filter { it.system }.mapTo(HashSet()) { it.key },
    )
}

/** 「正在运行」入口卡，整卡可点；[counts] 为 null（尚未取到）时计数显示 0、比例条为空轨道，布局高度不变。 */
@Composable
fun RunningEntryCard(counts: RunningScopeCounts?, icons: List<AppKey>, onClick: () -> Unit) {
    val colors = AStopTheme.colors
    val overview = counts
    val foreground = counts?.foreground ?: 0
    val background = counts?.background ?: 0
    val frozen = counts?.frozen ?: 0
    val total = foreground + background + frozen
    val foregroundColor = AppStatusKind.Foreground.color(colors)
    val backgroundColor = colors.onSurfaceVariant
    val frozenColor = AppStatusKind.Frozen.color(colors)
    AStopCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.running_card_title),
                style = AStopTheme.typography.title,
                color = colors.onSurface,
            )
            Spacer(Modifier.size(Spacing.Sm))
            StatusBadge(
                text = if (overview == null) "–" else total.toString(),
                color = colors.primary,
                size = BadgeSize.Small,
            )
            Spacer(Modifier.weight(1f))
            Icon(
                imageVector = AStopIcons.chevronRight.outline,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconSmall),
            )
        }
        Spacer(Modifier.size(Spacing.Md))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
            CountBadge(R.string.filter_foreground, foreground, foregroundColor)
            CountBadge(R.string.filter_background, background, backgroundColor)
            CountBadge(R.string.filter_frozen, frozen, frozenColor)
        }
        if (total > 0 || overview == null) {
            Spacer(Modifier.size(Spacing.Md))
            StatusProportionBar(
                counts = listOf(foreground, background, frozen),
                colors = listOf(foregroundColor, backgroundColor, frozenColor),
            )
        }
        if (icons.isNotEmpty()) {
            Spacer(Modifier.size(Spacing.Md))
            StackedIcons(icons)
        }
    }
}

@Composable
private fun CountBadge(@StringRes label: Int, count: Int, color: Color) {
    StatusBadge(
        text = stringResource(R.string.apps_filter_count, stringResource(label), count),
        color = color,
        size = BadgeSize.Small,
    )
}

/** 三段比例条，数值变化时动画过渡（系统"移除动画"时直接切换）。 */
@Composable
private fun StatusProportionBar(counts: List<Int>, colors: List<Color>) {
    val motion = AStopTheme.motion
    val sum = counts.sum()
    val fractions = counts.map { c ->
        val target = if (sum > 0) c.toFloat() / sum else 0f
        val animated by
            animateFloatAsState(
                targetValue = target,
                animationSpec = if (motion.reduced) snap() else tween(PROPORTION_ANIM_MS),
                label = "runningProportion",
            )
        animated
    }
    Row(
        Modifier.fillMaxWidth()
            .height(PROPORTION_BAR_HEIGHT)
            .clip(CircleShape)
            .background(AStopTheme.colors.onSurface.copy(alpha = TRACK_ALPHA))
    ) {
        fractions.forEachIndexed { i, f ->
            if (f > 0f) Box(Modifier.fillMaxHeight().weight(f).background(colors[i]))
        }
    }
}

private const val PROPORTION_ANIM_MS = 1000
private const val TRACK_ALPHA = 0.1f
private val PROPORTION_BAR_HEIGHT = 8.dp

/** 圆形叠放的应用图标，个数按可用宽度自适应。 */
@Composable
private fun StackedIcons(icons: List<AppKey>) {
    val colors = AStopTheme.colors
    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val effectivePx = with(density) { (STACK_ICON - STACK_OVERLAP).toPx() }
        val maxIcons =
            if (effectivePx > 0f) (constraints.maxWidth / effectivePx).toInt().coerceAtLeast(1)
            else 1
        Row(
            modifier = Modifier.clipToBounds(),
            horizontalArrangement = Arrangement.spacedBy(-STACK_OVERLAP),
        ) {
            icons.take(maxIcons).forEach { key ->
                key(key.userId, key.packageName) {
                    AppIcon(
                        key = key,
                        size = STACK_ICON,
                        shape = CircleShape,
                        modifier =
                            Modifier.border(
                                BorderStroke(STACK_STROKE, colors.surface),
                                CircleShape,
                            ),
                    )
                }
            }
        }
    }
}

private val STACK_ICON = 32.dp
private val STACK_OVERLAP = 12.dp
private val STACK_STROKE = 2.dp
