package com.zeaolv.astop.ui.usage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.data.LocalAppInfo
import com.zeaolv.astop.designsystem.components.ChipGroup
import com.zeaolv.astop.designsystem.components.FilterChip
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.MetricText
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.SwitchRow
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.RankingKind
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.formatDuration
import com.zeaolv.astop.ui.common.formatTime
import com.zeaolv.astop.ui.common.rememberAppLabel
import java.time.Duration
import java.time.format.DateTimeFormatter

/** 使用统计页；点排行里的应用进入其使用页，并带上当前范围。 */
@Composable
fun UsageRoute(
    vm: UsageViewModel,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenApp: (AppKey, UsageRange) -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    PageScaffold(
        title = stringResource(R.string.usage_page_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
        actions = {
            GlassIconButton(
                AStopIcons.sliders.outline,
                stringResource(R.string.usage_cd_settings),
                onOpenSettings,
            )
        },
    ) { padding ->
        PageList(padding) {
            if (!state.enabled) {
                item(key = "disabled", contentType = "notice") {
                    NoticeCard(
                        text = stringResource(R.string.usage_summary_disabled),
                        actionText = stringResource(R.string.usage_open_settings),
                        onAction = onOpenSettings,
                    )
                }
                return@PageList
            }
            if (state.pending) {
                item(key = "pending", contentType = "notice") {
                    NoticeCard(stringResource(R.string.usage_pending_hint))
                }
            }
            item(key = "range", contentType = "segmented") {
                SegmentedControl(
                    options =
                        listOf(
                            stringResource(R.string.usage_range_today),
                            stringResource(R.string.usage_range_7d),
                            stringResource(R.string.usage_range_30d),
                        ),
                    selectedIndex = state.range.ordinal,
                    onSelect = { vm.setRange(UsageRange.entries[it]) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(key = "launcher", contentType = "card") {
                GroupCard {
                    SwitchRow(
                        title = stringResource(R.string.usage_exclude_launcher),
                        help = stringResource(R.string.usage_exclude_launcher_hint),
                        checked = state.excludeLauncher,
                        onCheckedChange = vm::setExcludeLauncher,
                    )
                }
            }
            val data = state.data
            when {
                state.loading && data == null ->
                    item(key = "loading", contentType = "loading") { LoadingBox() }
                state.failed && data == null ->
                    item(key = "error", contentType = "notice") {
                        NoticeCard(
                            text = stringResource(R.string.usage_load_failed),
                            icon = AStopIcons.refresh.outline,
                            tint = AStopTheme.colors.danger,
                            actionText = stringResource(R.string.action_retry),
                            onAction = vm::refresh,
                        )
                    }
                data == null || data.isEmpty ->
                    item(key = "empty", contentType = "empty") {
                        EmptyHint(stringResource(R.string.usage_range_empty))
                    }
                else -> {
                    item(key = "total", contentType = "card") { TotalCard(data) }
                    if (data.days.size > 1) {
                        item(key = "daily", contentType = "card") { DailyCard(data.days) }
                    }
                    if (data.hourly.any { it > 0 }) {
                        item(key = "hourly", contentType = "card") { HourlyCard(data.hourly) }
                    }
                    item(key = "ranking", contentType = "card") {
                        RankingCard(data, state.rankingKind, vm::setRankingKind) {
                            onOpenApp(it, state.range)
                        }
                    }
                    if (data.categories.isNotEmpty()) {
                        item(key = "categories", contentType = "card") {
                            CategoriesCard(data.categories)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TotalCard(data: UsageData) {
    val context = LocalContext.current
    GroupCard(title = stringResource(R.string.usage_total_title)) {
        CardBody {
            MetricText(value = formatDuration(context, data.total))
            CompareText(data.total, data.previousTotal)
            StatGrid(
                listOf(
                    stringResource(R.string.usage_stat_sessions) to
                        stringResource(R.string.usage_count_times, data.sessions),
                    stringResource(R.string.usage_stat_screen_on) to
                        stringResource(R.string.usage_count_times, data.screenOns),
                    stringResource(R.string.usage_stat_unlocks) to
                        stringResource(R.string.usage_count_times, data.unlocks),
                    stringResource(R.string.usage_stat_first_unlock) to
                        (data.firstUnlock?.let { formatTime(context, it) } ?: "–"),
                )
            )
        }
    }
}

/** [days] 至少两天。 */
@Composable
internal fun DailyCard(days: List<DayBar>) {
    val context = LocalContext.current
    val (max, values) = remember(days) { days.maxOf { it.seconds } to days.map { it.seconds } }
    val description = stringResource(R.string.usage_chart_cd, days.size)
    GroupCard(title = stringResource(R.string.usage_daily_title)) {
        CardBody {
            Text(
                text = formatDuration(context, Duration.ofSeconds(max)),
                style = AStopTheme.typography.label,
                color = AStopTheme.colors.onSurfaceVariant,
            )
            UsageBars(
                values = values,
                modifier =
                    Modifier.fillMaxWidth().height(CHART_HEIGHT).semantics {
                        contentDescription = description
                    },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val labelStyle = AStopTheme.typography.label
                val labelColor = AStopTheme.colors.onSurfaceVariant
                Text(
                    DAY_FORMATTER.format(days.first().date),
                    style = labelStyle,
                    color = labelColor,
                )
                Text(
                    DAY_FORMATTER.format(days.last().date),
                    style = labelStyle,
                    color = labelColor,
                )
            }
        }
    }
}

private val CHART_HEIGHT = 120.dp
private val DAY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d")

@Composable
private fun RankingCard(
    data: UsageData,
    kind: RankingKind,
    onKind: (RankingKind) -> Unit,
    onOpenApp: (AppKey) -> Unit,
) {
    val top = (data.ranking.firstOrNull()?.value ?: 0L).coerceAtLeast(1L)
    GroupCard(title = stringResource(R.string.usage_ranking_title)) {
        ChipGroup(contentPadding = PaddingValues(horizontal = Spacing.Lg)) {
            RankingKind.entries.forEach { k ->
                FilterChip(
                    text = stringResource(rankingKindRes(k)),
                    selected = k == kind,
                    onClick = { onKind(k) },
                )
            }
        }
        if (data.ranking.isEmpty()) {
            CardBody { BodyText(stringResource(R.string.usage_ranking_empty)) }
        }
        data.ranking.forEach { item ->
            RankRow(
                item,
                kind,
                fraction = item.value.toFloat() / top,
                onClick = { onOpenApp(item.key) },
            )
        }
    }
}

@Composable
private fun CategoriesCard(items: List<CategoryItem>) {
    val context = LocalContext.current
    val info = LocalAppInfo.current
    val other = stringResource(R.string.usage_category_other)
    val top = items.first().seconds.coerceAtLeast(1L)
    GroupCard(title = stringResource(R.string.usage_categories_title)) {
        items.forEach { c ->
            val title = c.category?.let { info.categoryTitle(it) } ?: other
            Column(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.Lg, vertical = Spacing.Sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = AStopTheme.typography.body,
                        color = AStopTheme.colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatDuration(context, Duration.ofSeconds(c.seconds)),
                        style = AStopTheme.typography.bodySmall,
                        color = AStopTheme.colors.onSurfaceVariant,
                    )
                }
                ProportionBar(c.seconds.toFloat() / top)
            }
        }
    }
}

@Composable
private fun ProportionBar(fraction: Float) {
    val colors = AStopTheme.colors
    Box(
        Modifier.fillMaxWidth().height(BAR_HEIGHT).clip(BAR_SHAPE).background(colors.outlineVariant)
    ) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                .height(BAR_HEIGHT)
                .clip(BAR_SHAPE)
                .background(colors.primary)
        )
    }
}

@Composable
private fun RankRow(item: RankItem, kind: RankingKind, fraction: Float, onClick: () -> Unit) {
    val context = LocalContext.current
    val colors = AStopTheme.colors
    Column(
        Modifier.fillMaxWidth()
            .pressable(onClick = onClick, pressedScale = 0.98f)
            .padding(horizontal = Spacing.Lg, vertical = Spacing.Sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs + 2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            AppIcon(item.key, 36.dp)
            Text(
                text = rememberAppLabel(item.key.packageName),
                style = AStopTheme.typography.body,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text =
                    if (kind.isDuration()) formatDuration(context, Duration.ofSeconds(item.value))
                    else stringResource(R.string.usage_count_times, item.value.toInt()),
                style = AStopTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        ProportionBar(fraction)
    }
}

private val BAR_HEIGHT = 6.dp
private val BAR_SHAPE = Radii.full
