@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.zeaolv.astop.ui.ext.power

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopDialog
import com.zeaolv.astop.designsystem.components.AStopLinearProgress
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.GlassDropdownMenu
import com.zeaolv.astop.designsystem.components.GlassDropdownMenuItem
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.InsetPanel
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.MetricText
import com.zeaolv.astop.designsystem.components.SectionHeader
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.SwipeRevealDeleteRow
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.morph.liquidMorphAnchor
import com.zeaolv.astop.designsystem.morph.rememberLiquidMorphAnchor
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.PowerAppUsage
import com.zeaolv.astop.sdk.PowerSamplingState
import com.zeaolv.astop.sdk.PowerSession
import com.zeaolv.astop.sdk.PowerSessionDetail
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.formatDuration
import com.zeaolv.astop.ui.common.formatPercent
import com.zeaolv.astop.ui.common.rememberAppLabel
import com.zeaolv.astop.ui.common.rememberDuration
import java.time.Duration

// 耗电统计首页；页面函数只依赖状态与回调。

@Composable
fun PowerHomeScreen(
    state: PowerHomeState,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onSort: (PowerAppSort) -> Unit,
    onLoadHistory: () -> Unit,
    onSelectSession: (Long) -> Unit,
    onDelete: () -> Unit,
    onDeleteSession: (Long) -> Unit,
    onMessageDismiss: () -> Unit,
) {
    var historyOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    var helpOpen by remember { mutableStateOf(false) }
    var selectedApp by remember { mutableStateOf<PowerAppUsage?>(null) }
    val session = state.session
    val totalMah = remember(state.apps) { state.apps.sumOf { it.consumedMah } }
    val statusState = state.status?.state
    val charging =
        remember(state.points, state.selectedId, statusState) {
            state.points.lastOrNull { it.level >= 0 }?.charging == true ||
                (state.selectedId == 0L && statusState == PowerSamplingState.CHARGING)
        }
    PageScaffold(
        title = stringResource(R.string.ext_power_home_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
        actions = {
            GlassIconButton(
                icon = AStopIcons.history.outline,
                contentDescription = stringResource(R.string.ext_power_history),
                onClick = {
                    onLoadHistory()
                    historyOpen = true
                },
            )
            GlassIconButton(
                icon = AStopIcons.delete.outline,
                contentDescription = stringResource(R.string.ext_power_delete_current),
                onClick = { deleteOpen = true },
                enabled = session != null,
            )
        },
    ) { padding ->
        PageList(padding) {
            if (state.loading && state.status == null) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
            }
            val status = state.status
            if (status == null) {
                val error = state.error
                if (error != null)
                    item(key = "error", contentType = "card") { EmptyHint(error.text()) }
            } else if (session == null) {
                item(key = "empty", contentType = "card") {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        EmptyHint(stringResource(R.string.ext_power_no_data))
                        BodyText(
                            stringResource(R.string.ext_power_no_data_desc),
                            Modifier.fillMaxWidth().padding(horizontal = Spacing.Lg),
                        )
                    }
                }
            } else {
                item(key = "process", contentType = "card") {
                    UsageProcessCard(state, session, charging) { helpOpen = true }
                }
                item(key = "summary", contentType = "card") { UsageSummaryCard(session) }
                if (!session.session.totals.screenOff.isZero) {
                    item(key = "screen-off", contentType = "card") { ScreenOffCard(session) }
                }
                if (state.apps.isNotEmpty()) {
                    item(key = "scenes", contentType = "header") {
                        SectionHeader(
                            title = stringResource(R.string.ext_power_usage_scenes),
                            action = { SortButton(state.sort, onSort) },
                        )
                    }
                    items(
                        state.apps,
                        key = { "${it.key.userId}:${it.key.packageName}" },
                        contentType = { "app" },
                    ) { app ->
                        UsageSceneCard(
                            app = app,
                            share =
                                if (totalMah > 0) (app.consumedMah / totalMah).toFloat() else 0f,
                            modifier = Modifier.animateItem(),
                            onClick = { selectedApp = app },
                        )
                    }
                }
            }
            item(key = "nav", contentType = "card") {
                GroupCard {
                    NavRow(R.string.ext_power_nav_settings, AStopIcons.sliders.outline) {
                        onOpen(PowerRoutes.SETTINGS)
                    }
                }
            }
        }
    }
    if (helpOpen) ChartHelpDialog { helpOpen = false }
    selectedApp?.let { app ->
        PowerAppDetailDialog(
            app = app,
            sessionPoints = state.points,
            onDismiss = { selectedApp = null },
        )
    }
    if (historyOpen) {
        HistoryDialog(
            sessions = state.history,
            deletingIds = state.deletingIds,
            shownId = session?.session?.id ?: 0L,
            onSelect = {
                historyOpen = false
                onSelectSession(it)
            },
            onDelete = onDeleteSession,
            onDismiss = { historyOpen = false },
        )
    }
    if (deleteOpen) {
        ConfirmDialog(
            title = stringResource(R.string.ext_power_session_delete_title),
            text = stringResource(R.string.ext_power_session_delete_text),
            confirmText = stringResource(R.string.action_delete),
            danger = true,
            onConfirm = {
                deleteOpen = false
                onDelete()
            },
            onDismiss = { deleteOpen = false },
        )
    }
}

@Composable
private fun NavRow(title: Int, icon: ImageVector, onClick: () -> Unit) {
    ListRow(
        title = stringResource(title),
        leadingIcon = icon,
        showChevron = true,
        onClick = onClick,
    )
}

/** 曲线卡：标题行（点按看图表说明）、电量曲线、底部状态数值。 */
@Composable
private fun UsageProcessCard(
    state: PowerHomeState,
    detail: PowerSessionDetail,
    charging: Boolean,
    onHelp: () -> Unit,
) {
    val colors = AStopTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    val last = remember(state.points) { state.points.lastOrNull { it.level >= 0 } }
    val tempPoint = remember(state.points) { state.points.lastOrNull { it.tempC > 0.0 } }
    val hasCurve = remember(state.points) { state.points.count { it.level >= 0 } >= 2 }
    var showAppIcons by remember { mutableStateOf(true) }
    GroupCard {
        CardBody {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onHelp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
            ) {
                Text(
                    stringResource(R.string.ext_power_usage_process),
                    style = AStopTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
                Icon(
                    AStopIcons.help.outline,
                    contentDescription = stringResource(R.string.ext_power_chart_help),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Box(Modifier.weight(1f))
                Text(
                    if (last != null) formatPercent(last.level) else "--%",
                    style = AStopTheme.typography.titleSmall,
                    color = colors.primary,
                )
            }
            if (!hasCurve) {
                BodyText(
                    stringResource(R.string.ext_power_curve_empty),
                    Modifier.padding(vertical = Spacing.Xl),
                )
            } else {
                BatteryChart(
                    points = state.points,
                    estRemaining = detail.estRemaining,
                    estTotal = detail.estTotal,
                    showAppIcons = showAppIcons,
                    onToggleIcons = { showAppIcons = !showAppIcons },
                )
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
            ) {
                StatItem(
                    AStopIcons.battery.outline,
                    if (detail.capacityWh > 0) {
                        String.format(locale, "%.2f Wh", detail.capacityWh)
                    } else "-- Wh",
                    colors.primary,
                )
                StatItem(
                    AStopIcons.gauge.outline,
                    if (tempPoint != null) formatCelsius(tempPoint.tempC) else "-- ℃",
                    colors.primary,
                )
                StatItem(
                    AStopIcons.bolt.outline,
                    if (detail.voltageV > 0) {
                        String.format(locale, "%.3f V", detail.voltageV)
                    } else "-- V",
                    colors.primary,
                )
                StatItem(
                    if (charging) AStopIcons.charging.outline else AStopIcons.power.outline,
                    stringResource(
                        if (charging) R.string.ext_power_charging
                        else R.string.ext_power_not_charging
                    ),
                    if (charging) colors.success else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatItem(icon: ImageVector, text: String, tint: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(
            text,
            style = AStopTheme.typography.bodySmall,
            color = AStopTheme.colors.onSurface,
        )
    }
}

/** 2x2 摘要：已使用 / 平均功耗 / 本次续航 / 剩余续航。 */
@Composable
private fun UsageSummaryCard(detail: PowerSessionDetail) {
    val locale = LocalConfiguration.current.locales[0]
    val totals = detail.session.totals
    val dash = stringResource(R.string.ext_power_value_none)
    GroupCard {
        CardBody {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                MetricTile(
                    stringResource(R.string.ext_power_used_time),
                    formatCompactDuration(totals.screenOn),
                    "/ " + formatCompactDuration(totals.screenOn.plus(totals.screenOff)),
                    Modifier.weight(1f),
                )
                MetricTile(
                    stringResource(R.string.ext_power_avg_consumption),
                    String.format(locale, "%.2f", totals.avgPowerMw / 1000.0),
                    "W",
                    Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                MetricTile(
                    stringResource(R.string.ext_power_session_endurance),
                    detail.estTotal?.let(::formatCompactDuration) ?: dash,
                    null,
                    Modifier.weight(1f),
                )
                MetricTile(
                    stringResource(R.string.ext_power_remaining_endurance),
                    detail.estRemaining?.let(::formatCompactDuration) ?: dash,
                    null,
                    Modifier.weight(1f),
                )
            }
        }
    }
}

/** 息屏卡：累计息屏 / 息屏耗电 / 深睡占比 / 息屏功耗。 */
@Composable
private fun ScreenOffCard(detail: PowerSessionDetail) {
    val colors = AStopTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    val totals = detail.session.totals
    val doze = dozePercent(detail.deepSleepRatio)
    val dozeColor =
        when {
            doze >= 70 -> colors.success
            doze >= 40 -> colors.warning
            else -> colors.danger
        }
    GroupCard(title = stringResource(R.string.ext_power_screen_off_title)) {
        CardBody {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                MetricTile(
                    stringResource(R.string.ext_power_screen_off_total),
                    formatCompactDuration(totals.screenOff),
                    null,
                    Modifier.weight(1f),
                )
                MetricTile(
                    stringResource(R.string.ext_power_screen_off_consumed),
                    String.format(locale, "%.1f", totals.offMah),
                    "mAh",
                    Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                MetricTile(
                    stringResource(R.string.ext_power_doze),
                    doze.toString(),
                    "%",
                    Modifier.weight(1f),
                    valueColor = dozeColor,
                )
                MetricTile(
                    stringResource(R.string.ext_power_screen_off_power),
                    String.format(
                        locale,
                        "%.2f",
                        offPowerW(totals.offMwh, totals.screenOff),
                    ),
                    "W",
                    Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    unit: String?,
    modifier: Modifier = Modifier,
    valueColor: Color = AStopTheme.colors.onSurface,
) {
    InsetPanel(modifier, contentPadding = PaddingValues(Spacing.Sm)) {
        Text(
            label,
            style = AStopTheme.typography.label,
            color = AStopTheme.colors.onSurfaceVariant,
            maxLines = 2,
        )
        MetricText(
            value,
            style = AStopTheme.typography.titleSmall,
            color = valueColor,
            unit = unit,
            modifier = Modifier.padding(top = Spacing.Xs),
        )
    }
}

@Composable
private fun SortButton(current: PowerAppSort, onSort: (PowerAppSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val anchor = rememberLiquidMorphAnchor()
    Box {
        TextButton(
            text = stringResource(R.string.ext_power_sort_by, stringResource(current.label)),
            onClick = { open = true },
            modifier = Modifier.liquidMorphAnchor(anchor, cornerRadius = Radii.Sm),
            compact = true,
        )
        GlassDropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            anchor = anchor,
        ) {
            PowerAppSort.entries.forEach { sort ->
                GlassDropdownMenuItem(
                    text = stringResource(sort.label),
                    isSelected = sort == current,
                    onClick = {
                        open = false
                        onSort(sort)
                    },
                )
            }
        }
    }
}

@Composable
private fun UsageSceneCard(
    app: PowerAppUsage,
    share: Float,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = AStopTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    val label = rememberAppLabel(app.key.packageName)
    GroupCard(modifier, onClick = onClick) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.Lg, vertical = Spacing.Sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
            ) {
                AppIcon(app.key, 36.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                    ) {
                        Text(
                            label,
                            style = AStopTheme.typography.titleSmall,
                            color = colors.onSurface,
                            maxLines = 1,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (app.key.userId != 0) {
                            StatusBadge("U${app.key.userId}", colors.info, size = BadgeSize.Small)
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
                    ) {
                        StatusBadge(
                            formatMah(app.consumedMah),
                            colors.primary,
                            size = BadgeSize.Small,
                        )
                        StatusBadge(
                            formatPowerShort(app.avgPowerMw),
                            colors.info,
                            size = BadgeSize.Small,
                        )
                        if (app.maxTempC > 0) {
                            StatusBadge(
                                formatCelsius(app.maxTempC),
                                colors.warning,
                                size = BadgeSize.Small,
                            )
                        }
                    }
                }
                StatusBadge(
                    rememberDuration(app.foreground),
                    colors.primary,
                    size = BadgeSize.Small,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                AStopLinearProgress({ share }, Modifier.weight(1f))
                Text(
                    String.format(locale, "%.1f%%", share * 100f),
                    style = AStopTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(48.dp),
                )
            }
        }
    }
}

/** 图表说明：各线型对应的状态。 */
@Composable
private fun ChartHelpDialog(onDismiss: () -> Unit) {
    val colors = AStopTheme.colors
    AStopDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.ext_power_chart_help),
        confirmButton = { TextButton(stringResource(R.string.action_dismiss), onDismiss) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Md)) {
                LegendRow(colors.primary, false, R.string.ext_power_legend_screen_on)
                LegendRow(colors.onSurfaceVariant, true, R.string.ext_power_legend_screen_off)
                LegendRow(colors.success, false, R.string.ext_power_legend_charging)
                LegendRow(colors.danger, true, R.string.ext_power_legend_gap)
                LegendRow(colors.warning, true, R.string.ext_power_legend_forecast)
                MILESTONE_LEVELS.forEach { level ->
                    val label =
                        when (level) {
                            70 -> R.string.ext_power_legend_m70
                            50 -> R.string.ext_power_legend_m50
                            else -> R.string.ext_power_legend_m30
                        }
                    LegendRow(milestoneColor(level, colors.isDark), true, label)
                }
                Text(
                    stringResource(R.string.ext_power_legend_apps),
                    style = AStopTheme.typography.body,
                    color = colors.onSurface,
                )
            }
        },
    )
}

private val LEGEND_DASH_EFFECT = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))

@Composable
private fun LegendRow(color: Color, dashed: Boolean, label: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
    ) {
        Canvas(Modifier.size(width = 28.dp, height = 4.dp)) {
            drawLine(
                color,
                Offset(0f, size.height / 2f),
                Offset(size.width, size.height / 2f),
                size.height,
                StrokeCap.Round,
                if (dashed) LEGEND_DASH_EFFECT else null,
            )
        }
        Text(
            stringResource(label),
            style = AStopTheme.typography.body,
            color = AStopTheme.colors.onSurface,
        )
    }
}

/** 历史会话：点选后在首页查看；左滑露出红色圆形删除钮，首次点击原地变对勾确认，二次点击平滑折叠删除。 */
@Composable
private fun HistoryDialog(
    sessions: List<PowerSession>,
    deletingIds: Set<Long>,
    shownId: Long,
    onSelect: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = AStopTheme.colors
    var revealedId by remember { mutableStateOf<Long?>(null) }
    val deleteDesc = stringResource(R.string.action_delete)
    val confirmDeleteDesc = stringResource(R.string.action_confirm_delete)
    val currentTag = stringResource(R.string.ext_power_session_current)

    AStopDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.ext_power_history_title),
        confirmButton = {
            TextButton(stringResource(R.string.action_dismiss), onDismiss, compact = true)
        },
        text = {
            if (sessions.isEmpty()) {
                BodyText(stringResource(R.string.ext_power_no_data))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
                ) {
                    items(sessions, key = { it.id }) { s ->
                        val drop =
                            if (s.startLevel >= 0 && s.endLevel >= 0) {
                                formatPercent((s.startLevel - s.endLevel).coerceAtLeast(0))
                            } else "-"
                        val start = formatShortDateTime(context, s.start)
                        val selected = s.id == shownId
                        val cardFill =
                            if (selected) {
                                colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.09f)
                            } else if (colors.isDark) {
                                Color.White.copy(alpha = 0.06f)
                            } else {
                                colors.onSurface.copy(alpha = 0.04f)
                            }
                        val cardBorder =
                            if (selected) colors.primary.copy(alpha = 0.35f)
                            else colors.outlineVariant.copy(alpha = 0.25f)

                        SwipeRevealDeleteRow(
                            revealed = revealedId == s.id,
                            onRevealChange = { open ->
                                revealedId =
                                    if (open) s.id else if (revealedId == s.id) null else revealedId
                            },
                            onDelete = { onDelete(s.id) },
                            deleting = s.id in deletingIds,
                            deleteDescription = deleteDesc,
                            confirmDeleteDescription = confirmDeleteDesc,
                            shape = Radii.medium,
                            onCardClick = { onSelect(s.id) },
                            modifier = Modifier.animateItem(),
                        ) {
                            Row(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .background(cardFill, Radii.medium)
                                        .border(0.8.dp, cardBorder, Radii.medium)
                                        .padding(horizontal = Spacing.Md, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = if (s.current) "$start · $currentTag" else start,
                                        style =
                                            AStopTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.Medium
                                            ),
                                        color = colors.onSurface,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text =
                                            stringResource(
                                                R.string.ext_power_history_desc,
                                                formatDuration(
                                                    context,
                                                    Duration.between(s.start, s.end),
                                                ),
                                                drop,
                                            ),
                                        style = AStopTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = AStopIcons.check.outline,
                                        contentDescription = null,
                                        tint = colors.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}
