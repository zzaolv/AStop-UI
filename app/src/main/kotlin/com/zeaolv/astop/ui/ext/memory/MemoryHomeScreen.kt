package com.zeaolv.astop.ui.ext.memory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.MetricText
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardDensity
import com.zeaolv.astop.designsystem.theme.LocalCardDensity
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.MemoryPolicyMode
import com.zeaolv.astop.sdk.MemoryStatus
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.InfoRow
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.formatPercent
import com.zeaolv.astop.ui.common.rememberBytes
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val REFRESH_MS = 5_000L
private const val SHM_META_REFRESH_MS = 15_000L

@Composable
fun MemoryHomeRoute(vm: MemoryHomeViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val shmActive by vm.liveShmActive.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    // SHM 激活时内存 / Swap 读数由通道 C 实时补丁，其余元数据降到 15s 轮询；未激活时退回 5s 轮询。随 STARTED 启停。
    LaunchedEffect(owner, shmActive) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.refresh()
            if (shmActive) {
                launch {
                    runCatching { vm.liveMetrics.collect(vm::patchLiveMetrics) }
                }
                while (true) {
                    delay(SHM_META_REFRESH_MS)
                    vm.refresh()
                }
            } else {
                while (true) {
                    delay(REFRESH_MS)
                    vm.refresh()
                }
            }
        }
    }
    MemoryHomeScreen(
        state = state,
        onRunOnce = vm::runOnce,
        onRetry = vm::refresh,
        onMessageDismiss = vm::messageShown,
        onBack = onBack,
        onOpen = onOpen,
    )
}

@Composable
fun MemoryHomeScreen(
    state: MemoryHomeState,
    onRunOnce: () -> Unit,
    onRetry: () -> Unit,
    onMessageDismiss: () -> Unit,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
) {
    PageScaffold(
        title = stringResource(R.string.ext_memory_home_title),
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
                            if (state.loading) {
                                LoadingBox()
                            } else {
                                EmptyHint(stringResource(R.string.ext_memory_load_failed))
                                TextButton(stringResource(R.string.action_retry), onRetry)
                            }
                        }
                    }
                    return@PageList
                }
                if (state.failed) {
                    item(key = "stale", contentType = "card") {
                        NoticeCard(
                            stringResource(R.string.ext_memory_stale),
                            icon = AStopIcons.warning.outline,
                            tint = AStopTheme.colors.warning,
                        )
                    }
                }
                item(key = "overview", contentType = "card") { OverviewCard(status) }
                if (status.swapFuseTripped) {
                    item(key = "fuse", contentType = "card") {
                        NoticeCard(
                            stringResource(R.string.ext_memory_fuse_tripped),
                            icon = AStopIcons.warning.outline,
                            tint = AStopTheme.colors.warning,
                        )
                    }
                }
                if (!status.capabilities.procReclaim && !status.capabilities.processMadvise) {
                    item(key = "unsupported", contentType = "card") {
                        NoticeCard(stringResource(R.string.ext_memory_reclaim_unsupported))
                    }
                }
                item(key = "butler", contentType = "card") {
                    ButlerCard(state, status, onRunOnce, onOpen)
                }
                item(key = "zram", contentType = "card") { ZramBriefCard(status, onOpen) }
            }
        }
    }
}

@Composable
private fun OverviewCard(s: MemoryStatus) {
    GroupCard(title = stringResource(R.string.ext_memory_overview)) {
        CardBody {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetricText(
                    formatPercent(s.usedPercent),
                    unit = stringResource(R.string.ext_memory_used),
                )
                StatusBadge(healthLabel(s.health), healthColor(s.health))
            }
            UsageBar(s.usedPercent / 100f, color = healthColor(s.health))
        }
        InfoRow(
            stringResource(R.string.ext_memory_total),
            rememberBytes(s.memTotalKb * 1024),
        )
        InfoRow(
            stringResource(R.string.ext_memory_available),
            rememberBytes(s.memAvailableKb * 1024),
        )
        if (s.swapTotalKb > 0) {
            InfoRow(
                stringResource(R.string.ext_memory_swap),
                stringResource(
                    R.string.ext_memory_used_of_total,
                    rememberBytes((s.swapTotalKb - s.swapFreeKb).coerceAtLeast(0) * 1024),
                    rememberBytes(s.swapTotalKb * 1024),
                ),
            )
        }
    }
}

@Composable
private fun ButlerCard(
    state: MemoryHomeState,
    s: MemoryStatus,
    onRunOnce: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val b = s.butler
    GroupCard(title = stringResource(R.string.ext_memory_butler)) {
        InfoRow(stringResource(R.string.ext_memory_butler_mode), policyLabel(b.mode))
        b.lastCycle?.let { c ->
            ListRow(
                title =
                    stringResource(R.string.ext_memory_last_cycle) +
                        (c.time?.let { " · " + shortTime(it) } ?: ""),
                subtitle = cycleSummary(c),
            )
        }
        val next = b.nextRun
        if (next != null && b.mode != MemoryPolicyMode.OFF) {
            InfoRow(stringResource(R.string.ext_memory_next_run), shortTime(next))
        }
        InfoRow(
            stringResource(R.string.ext_memory_total_freed),
            rememberBytes(b.totalFreedBytes),
            subtitle = stringResource(R.string.ext_memory_total_cycles, b.totalCycles),
        )
        state.lastRun?.let { c ->
            InfoRow(stringResource(R.string.ext_memory_run_result), cycleSummary(c))
        }
        CardBody {
            CardActions {
                PrimaryButton(
                    text =
                        stringResource(
                            if (state.running || b.running) R.string.ext_memory_running
                            else R.string.ext_memory_run_once
                        ),
                    onClick = onRunOnce,
                    enabled = !state.running && !b.running,
                )
            }
        }
        ListRow(
            stringResource(R.string.ext_memory_history),
            leadingIcon = AStopIcons.log.outline,
            showChevron = true,
            onClick = { onOpen(MemoryRoutes.HISTORY) },
        )
        ListRow(
            stringResource(R.string.ext_memory_settings),
            leadingIcon = AStopIcons.sliders.outline,
            showChevron = true,
            onClick = { onOpen(MemoryRoutes.SETTINGS) },
        )
    }
}

@Composable
private fun ZramBriefCard(s: MemoryStatus, onOpen: (String) -> Unit) {
    val z = s.zram
    GroupCard(title = stringResource(R.string.ext_memory_zram)) {
        if (!z.available) {
            EmptyHint(stringResource(R.string.ext_memory_zram_unavailable))
        } else {
            InfoRow(stringResource(R.string.ext_memory_zram_state), controllerStateLabel(z.state))
            InfoRow(stringResource(R.string.ext_memory_zram_algorithm), z.algorithm)
            InfoRow(
                stringResource(R.string.ext_memory_zram_capacity),
                rememberBytes(z.disksizeBytes),
            )
            InfoRow(
                stringResource(R.string.ext_memory_zram_swap_used),
                rememberBytes(z.swapUsedBytes),
            )
            ListRow(
                stringResource(R.string.ext_memory_zram_details),
                leadingIcon = AStopIcons.sliders.outline,
                showChevron = true,
                onClick = { onOpen(MemoryRoutes.ZRAM) },
            )
        }
    }
}

@Composable
private fun shortTime(instant: Instant): String {
    val zone = ZoneId.systemDefault()
    return remember(instant, zone) {
        DateTimeFormatter.ofPattern("MM-dd HH:mm").format(instant.atZone(zone))
    }
}
