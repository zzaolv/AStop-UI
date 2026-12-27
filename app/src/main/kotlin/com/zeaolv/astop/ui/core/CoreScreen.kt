package com.zeaolv.astop.ui.core

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.data.LocalAppInfo
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.MetricText
import com.zeaolv.astop.designsystem.components.SectionLabel
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.TimelineKind
import com.zeaolv.astop.ui.apps.AppConfigListViewModel
import com.zeaolv.astop.ui.apps.TimelineText
import com.zeaolv.astop.ui.apps.configCounts
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LocalTabActive
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.common.collectWhileActive
import com.zeaolv.astop.ui.common.formatDuration
import com.zeaolv.astop.ui.common.formatTime
import com.zeaolv.astop.ui.common.rememberAppLabel
import com.zeaolv.astop.ui.nav.Routes
import kotlinx.coroutines.delay

/** 「核心」Tab 入口：收集状态，导航交给外层。 */
@Composable
fun CoreRoute(
    vm: CoreHubViewModel,
    bottomInset: Dp,
    onNavigate: (String) -> Unit,
    onOpenApp: (AppKey) -> Unit,
) {
    val state by vm.uiState.collectWhileActive()
    val active = LocalTabActive.current
    val config = appViewModel {
        AppConfigListViewModel(it.client, it.bus, it.appInfo, it.cache, it.appListDisk)
    }
    LaunchedEffect(active) { if (active) config.refresh(force = false) }
    val list by config.uiState.collectWhileActive()
    val apps = remember(list.apps) { list.apps.filterNot { it.summary.system } }
    val counts = remember(apps) { if (apps.isEmpty()) null else configCounts(apps) }
    val info = LocalAppInfo.current
    val px = with(LocalDensity.current) { 36.dp.roundToPx() }
    LaunchedEffect(active, apps, px) {
        if (!active) return@LaunchedEffect
        delay(350)
        // 只预热首屏和下一屏，避免首次滑动集中解码图标。
        for (app in apps.take(20)) {
            val key = app.summary.key
            info.icon(key.packageName, key.userId, px)
        }
    }
    CoreScreen(state, bottomInset, onNavigate, onOpenApp, counts)
}

/** 「核心」枢纽页：应用配置、最近事件、使用摘要、冻结设置四张卡（正在运行入口在概览页）。 */
@Composable
fun CoreScreen(
    state: CoreUiState,
    bottomInset: Dp,
    onNavigate: (String) -> Unit,
    onOpenApp: (AppKey) -> Unit,
    counts: IntArray? = null,
) {
    PageScaffold(
        title = stringResource(R.string.tab_core),
        hosted = true,
        bottomInset = bottomInset,
    ) { padding ->
        PageList(padding) {
            item(key = "apps", contentType = "card") {
                AppsEntryCard(counts) { onNavigate(Routes.CORE_APPS) }
            }
            item(key = "recent", contentType = "recent") {
                RecentCard(state, onOpenApp, onViewAll = { onNavigate(Routes.CORE_EVENTS) })
            }
            item(key = "usage", contentType = "usage") {
                UsageCard(state, onClick = { onNavigate(Routes.CORE_USAGE) })
            }
            item(key = "freeze", contentType = "card") {
                GroupCard {
                    ListRow(
                        stringResource(R.string.settings_freeze),
                        leadingIcon = AStopIcons.frozen.outline,
                        iconTint = TileColors.Blue,
                        showChevron = true,
                        onClick = { onNavigate(Routes.FREEZE) },
                    )
                }
            }
        }
    }
}

/** 应用配置入口卡：一行配置摘要（应用总数 / 冻结 / 豁免），不含运行状态。 */
@Composable
private fun AppsEntryCard(d: IntArray?, onClick: () -> Unit) {
    GroupCard {
        ListRow(
            stringResource(R.string.core_apps_title),
            leadingIcon = AStopIcons.apps.outline,
            iconTint = TileColors.Indigo,
            subtitle =
                if (d == null) {
                    stringResource(R.string.core_apps_summary_empty)
                } else {
                    stringResource(
                        R.string.core_apps_config_summary,
                        d[0],
                        d[1],
                        d[2],
                        d[3],
                    )
                },
            showChevron = true,
            onClick = onClick,
        )
    }
}

/** 最近事件：最新 3 条，点击进入该应用详情；标题行右侧"查看全部"。 */
@Composable
private fun RecentCard(state: CoreUiState, onOpenApp: (AppKey) -> Unit, onViewAll: () -> Unit) {
    val context = LocalContext.current
    val colors = AStopTheme.colors
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                SectionLabel(stringResource(R.string.recent_title))
            }
            TextButton(stringResource(R.string.core_events_view_all), onViewAll)
        }
        GroupCard {
            if (state.recent.isEmpty()) {
                EmptyHint(stringResource(R.string.recent_empty))
            } else {
                state.recent.take(RECENT_SHOWN).forEach { event ->
                    val label = rememberAppLabel(event.key.packageName)
                    val kindColor =
                        when (event.kind) {
                            TimelineKind.FREEZE -> colors.frozen
                            TimelineKind.UNFREEZE -> colors.success
                            TimelineKind.PROCESS_ENDED -> colors.onSurfaceVariant
                            TimelineKind.FREEZE_PAUSED -> colors.warning
                            TimelineKind.FREEZE_RESUMED -> colors.info
                        }
                    val time = formatTime(context, event.time)
                    val reason = event.reason?.let { stringResource(TimelineText.reasonRes(it)) }
                    ListRow(
                        title = label,
                        subtitle = if (reason != null) "$reason · $time" else time,
                        leading = { AppIcon(event.key, 36.dp) },
                        trailing = {
                            StatusBadge(
                                text = stringResource(TimelineText.kindRes(event.kind)),
                                color = kindColor,
                                size = BadgeSize.Small,
                            )
                        },
                        onClick = { onOpenApp(event.key) },
                    )
                }
            }
        }
    }
}

private const val RECENT_SHOWN = 3

/** 使用摘要：今日使用时长与最常用应用；整卡点击进入使用页。 */
@Composable
private fun UsageCard(state: CoreUiState, onClick: () -> Unit) {
    val context = LocalContext.current
    Column {
        SectionLabel(stringResource(R.string.usage_summary_title))
        GroupCard(onClick = onClick) {
            val usage = state.usage
            when {
                !state.usageEnabled -> EmptyHint(stringResource(R.string.usage_summary_disabled))
                usage == null || usage.todayForeground.isZero ->
                    EmptyHint(stringResource(R.string.usage_summary_empty))
                else -> {
                    ListRow(
                        title = stringResource(R.string.usage_today_duration),
                        leadingIcon = AStopIcons.clock.outline,
                        iconTint = TileColors.Blue,
                        trailing = {
                            MetricText(
                                value = formatDuration(context, usage.todayForeground),
                                style = AStopTheme.typography.titleSmall,
                            )
                        },
                    )
                    usage.topApp?.let { top ->
                        ListRow(
                            title = rememberAppLabel(top.packageName),
                            subtitle = stringResource(R.string.usage_top_app),
                            leading = { AppIcon(top.packageName, 36.dp) },
                        )
                    }
                }
            }
        }
    }
}
