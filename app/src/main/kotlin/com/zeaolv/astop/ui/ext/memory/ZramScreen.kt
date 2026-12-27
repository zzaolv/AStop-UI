package com.zeaolv.astop.ui.ext.memory

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardDensity
import com.zeaolv.astop.designsystem.theme.LocalCardDensity
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.tnum
import com.zeaolv.astop.sdk.ZramControllerInfo
import com.zeaolv.astop.sdk.ZramMonitor
import com.zeaolv.astop.sdk.ZramPoint
import com.zeaolv.astop.sdk.ZramStatus
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.InfoRow
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.rememberAppLabel
import com.zeaolv.astop.ui.common.rememberBytes
import com.zeaolv.astop.ui.common.rememberDateTime
import kotlinx.coroutines.delay

private const val REFRESH_MS = 2_000L

@Composable
fun ZramRoute(vm: ZramViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                vm.refresh()
                delay(REFRESH_MS)
            }
        }
    }
    ZramScreen(state, vm::messageShown, onBack, onOpen)
}

@Composable
fun ZramScreen(
    state: ZramState,
    onMessageDismiss: () -> Unit,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
) {
    PageScaffold(
        title = stringResource(R.string.ext_memory_zram),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
    ) { padding ->
        CompositionLocalProvider(LocalCardDensity provides CardDensity.Compact) {
            PageList(padding, cardGap = Spacing.CardGapCompact) {
                val status = state.status
                if (status == null) {
                    item(key = "empty", contentType = "card") {
                        GroupCard {
                            if (state.loading) LoadingBox()
                            else EmptyHint(stringResource(R.string.ext_memory_load_failed))
                        }
                    }
                    return@PageList
                }
                if (state.stale) {
                    item(key = "stale", contentType = "card") {
                        NoticeCard(
                            stringResource(R.string.ext_memory_stale),
                            icon = AStopIcons.warning.outline,
                            tint = AStopTheme.colors.warning,
                        )
                    }
                }
                if (!status.available) {
                    item(key = "unavailable", contentType = "card") {
                        GroupCard {
                            EmptyHint(stringResource(R.string.ext_memory_zram_unavailable))
                        }
                    }
                    return@PageList
                }
                val c = status.controller
                if (status.fuseTripped) {
                    item(key = "fuse", contentType = "card") {
                        NoticeCard(
                            stringResource(R.string.ext_memory_fuse_tripped),
                            icon = AStopIcons.warning.outline,
                            tint = AStopTheme.colors.warning,
                        )
                    }
                }
                val drift = driftKinds(c.drift)
                if (drift.isNotEmpty()) {
                    item(key = "drift", contentType = "card") {
                        val sep = stringResource(R.string.ext_memory_list_separator)
                        val kinds =
                            drift.map { stringResource(memoryDriftKindRes(it)) }.joinToString(sep)
                        NoticeCard(
                            stringResource(R.string.ext_memory_drift_notice, kinds),
                            icon = AStopIcons.warning.outline,
                            tint = AStopTheme.colors.warning,
                        )
                    }
                }
                if (c.degradeReason.isNotBlank()) {
                    item(key = "degrade", contentType = "card") {
                        NoticeCard(
                            stringResource(R.string.ext_memory_degraded),
                            icon = AStopIcons.warning.outline,
                            tint = AStopTheme.colors.warning,
                        )
                    }
                }
                item(key = "compression", contentType = "card") { CompressionCard(status) }
                item(key = "trend", contentType = "card") { TrendCard(state.points) }
                item(key = "controller", contentType = "card") { ControllerCard(c) }
                item(key = "health", contentType = "card") { HealthCard(status) }
                if (status.apps.isNotEmpty())
                    item(key = "apps", contentType = "card") { AppsCard(status) }
                item(key = "settings", contentType = "card") {
                    GroupCard {
                        ListRow(
                            stringResource(R.string.ext_memory_zram_settings),
                            leadingIcon = AStopIcons.sliders.outline,
                            showChevron = true,
                            onClick = { onOpen(MemoryRoutes.ZRAM_SETTINGS) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompressionCard(s: ZramStatus) {
    val m: ZramMonitor = s.monitor
    val ratio = if (m.memUsedTotal > 0) m.origDataSize.toDouble() / m.memUsedTotal else 0.0
    GroupCard(title = stringResource(R.string.ext_memory_compression)) {
        InfoRow(
            stringResource(R.string.ext_memory_swap),
            stringResource(
                R.string.ext_memory_used_of_total,
                rememberBytes(m.swapUsedKb * 1024),
                rememberBytes(m.swapTotalKb * 1024),
            ),
        )
        if (m.swapTotalKb > 0) {
            CardBody { UsageBar(m.swapUsedKb.toFloat() / m.swapTotalKb) }
        }
        InfoRow(
            stringResource(R.string.ext_memory_ratio),
            String.format(LocalConfiguration.current.locales[0], "%.1f×", ratio),
        )
        InfoRow(stringResource(R.string.ext_memory_orig_data), rememberBytes(m.origDataSize))
        InfoRow(stringResource(R.string.ext_memory_compr_data), rememberBytes(m.comprDataSize))
        InfoRow(stringResource(R.string.ext_memory_zram_used), rememberBytes(m.memUsedTotal))
        InfoRow(
            stringResource(R.string.ext_memory_saved_memory),
            rememberBytes((m.origDataSize - m.memUsedTotal).coerceAtLeast(0)),
        )
        InfoRow(stringResource(R.string.ext_memory_peak), rememberBytes(m.memUsedMax))
        InfoRow(
            stringResource(R.string.ext_memory_limit),
            if (m.memLimit > 0) rememberBytes(m.memLimit)
            else stringResource(R.string.ext_memory_unlimited),
        )
    }
}

@Composable
private fun TrendCard(points: List<ZramPoint>) {
    val locale = LocalConfiguration.current.locales[0]
    val colors = AStopTheme.colors
    val swapValues = remember(points) { points.map { it.swapUsedKb.toFloat() } }
    val usedValues = remember(points) { points.map { it.memUsedTotal / 1024f } }
    val inValues = remember(points) { points.map { it.swapInPagesPerSec.toFloat() } }
    val outValues = remember(points) { points.map { it.swapOutPagesPerSec.toFloat() } }
    val psiValues = remember(points) { points.map { it.psiSomeAvg10.toFloat() } }
    val last = points.lastOrNull()
    val swapLabel = stringResource(R.string.ext_memory_trend_swap)
    val usedLabel = stringResource(R.string.ext_memory_trend_zram)
    val inLabel = stringResource(R.string.ext_memory_trend_in)
    val outLabel = stringResource(R.string.ext_memory_trend_out)
    val psiLabel = stringResource(R.string.ext_memory_trend_pressure)
    val swapLatest = last?.let { rememberBytes(it.swapUsedKb * 1024) }.orEmpty()
    val usedLatest = last?.let { rememberBytes(it.memUsedTotal) }.orEmpty()
    val inLatest =
        last
            ?.let {
                val formatted =
                    remember(locale, it.swapInPagesPerSec) {
                        String.format(locale, "%.1f", it.swapInPagesPerSec)
                    }
                stringResource(R.string.ext_memory_pages_per_sec, formatted)
            }
            .orEmpty()
    val outLatest =
        last
            ?.let {
                val formatted =
                    remember(locale, it.swapOutPagesPerSec) {
                        String.format(locale, "%.1f", it.swapOutPagesPerSec)
                    }
                stringResource(R.string.ext_memory_pages_per_sec, formatted)
            }
            .orEmpty()
    val psiLatest =
        last
            ?.let {
                remember(locale, it.psiSomeAvg10) {
                    String.format(locale, "%.1f%%", it.psiSomeAvg10)
                }
            }
            .orEmpty()
    val swapSeries =
        remember(
            swapLabel,
            swapLatest,
            colors.primary,
            swapValues,
            usedLabel,
            usedLatest,
            colors.info,
            usedValues,
        ) {
            listOf(
                TrendSeries(swapLabel, swapLatest, colors.primary, swapValues),
                TrendSeries(usedLabel, usedLatest, colors.info, usedValues),
            )
        }
    val rateSeries =
        remember(
            inLabel,
            inLatest,
            colors.success,
            inValues,
            outLabel,
            outLatest,
            colors.warning,
            outValues,
        ) {
            listOf(
                TrendSeries(inLabel, inLatest, colors.success, inValues),
                TrendSeries(outLabel, outLatest, colors.warning, outValues),
            )
        }
    val psiSeries =
        remember(psiLabel, psiLatest, colors.danger, psiValues) {
            listOf(TrendSeries(psiLabel, psiLatest, colors.danger, psiValues))
        }
    GroupCard(title = stringResource(R.string.ext_memory_trend)) {
        TrendBlock(swapSeries)
        TrendBlock(rateSeries)
        TrendBlock(psiSeries)
    }
}

@Composable
private fun ControllerCard(c: ZramControllerInfo) {
    GroupCard(title = stringResource(R.string.ext_memory_controller)) {
        InfoRow(stringResource(R.string.ext_memory_zram_state), controllerStateLabel(c.state))
        InfoRow(stringResource(R.string.ext_memory_zram_algorithm), c.algorithm)
        InfoRow(stringResource(R.string.ext_memory_zram_capacity), rememberBytes(c.disksizeBytes))
        val actual =
            if (c.swappinessActual < 0) stringResource(R.string.ext_memory_unknown)
            else c.swappinessActual.toString()
        val target =
            if (c.swappinessTarget < 0) stringResource(R.string.ext_memory_follow_system)
            else c.swappinessTarget.toString()
        InfoRow(
            stringResource(R.string.ext_memory_swappiness),
            stringResource(R.string.ext_memory_swappiness_value, actual, target),
        )
        InfoRow(
            stringResource(R.string.ext_memory_load_mode),
            stringResource(
                if (c.heavy) R.string.ext_memory_load_heavy else R.string.ext_memory_load_normal
            ),
        )
        InfoRow(stringResource(R.string.ext_memory_bg_frozen), c.bgFrozenCount.toString())
        if (c.pendingRebuild) {
            InfoRow(
                stringResource(R.string.ext_memory_pending),
                stringResource(R.string.ext_memory_pending_value),
            )
        }
        if (c.lastRebuildResult.isNotBlank()) {
            InfoRow(
                stringResource(R.string.ext_memory_last_rebuild_result),
                rebuildResultLabel(c.lastRebuildResult),
            )
        }
        if (c.consecutiveFailures > 0) {
            InfoRow(
                stringResource(R.string.ext_memory_failures),
                c.consecutiveFailures.toString(),
            )
        }
        c.lastEvaluate?.let {
            InfoRow(stringResource(R.string.ext_memory_last_evaluate), rememberDateTime(it))
        }
        c.lastRebuild?.let {
            InfoRow(stringResource(R.string.ext_memory_last_rebuild), rememberDateTime(it))
        }
    }
}

@Composable
private fun rebuildResultLabel(result: String): String =
    stringResource(
        when (result) {
            "ok" -> R.string.ext_memory_rebuild_ok
            "unchanged" -> R.string.ext_memory_rebuild_unchanged
            "deferred" -> R.string.ext_memory_rebuild_deferred
            else -> memoryReasonRes(result)
        }
    )

@Composable
private fun HealthCard(s: ZramStatus) {
    val m = s.monitor
    val locale = LocalConfiguration.current.locales[0]
    GroupCard(title = stringResource(R.string.ext_memory_health)) {
        InfoRow(
            stringResource(R.string.ext_memory_health),
            healthLabel(s.health),
        )
        InfoRow(
            stringResource(R.string.ext_memory_pressure_some),
            String.format(locale, "%.1f%% / %.1f%%", m.psiSomeAvg10, m.psiSomeAvg60),
        )
        InfoRow(
            stringResource(R.string.ext_memory_pressure_full),
            String.format(locale, "%.1f%% / %.1f%%", m.psiFullAvg10, m.psiFullAvg60),
        )
        InfoRow(stringResource(R.string.ext_memory_failed_reads), m.failedReads.toString())
    }
}

@Composable
private fun AppsCard(s: ZramStatus) {
    val top = remember(s.apps) { s.apps.maxOf { it.swapKb }.coerceAtLeast(1) }
    GroupCard(title = stringResource(R.string.ext_memory_swap_ranking)) {
        s.apps.forEach { a ->
            key(a.key) {
                Column {
                    ListRow(
                        title = rememberAppLabel(a.key.packageName),
                        leading = { AppIcon(a.key, 36.dp) },
                        trailing = {
                            if (a.frozen) {
                                StatusBadge(
                                    stringResource(R.string.ext_memory_frozen),
                                    AStopTheme.colors.frozen,
                                )
                            }
                            Text(
                                rememberBytes(a.swapKb * 1024),
                                style = AStopTheme.typography.bodySmall.tnum(),
                                color = AStopTheme.colors.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(start = Spacing.Sm),
                            )
                        },
                    )
                    CardBody { UsageBar(a.swapKb.toFloat() / top) }
                }
            }
        }
    }
}
