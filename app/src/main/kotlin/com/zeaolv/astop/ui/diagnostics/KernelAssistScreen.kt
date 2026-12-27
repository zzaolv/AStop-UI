package com.zeaolv.astop.ui.diagnostics

import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopLinearProgress
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.sdk.EbpfTrack
import com.zeaolv.astop.sdk.KernelEventInfo
import com.zeaolv.astop.sdk.KernelSource
import com.zeaolv.astop.sdk.NetSpeedSource
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.InfoRow
import com.zeaolv.astop.ui.common.NoticeCard
import java.util.Locale

/** 冻结 PID 表容量，与守护进程一致（千分比据此换算条目数）。 */
internal const val PID_TABLE_CAPACITY = 4_096

/** PID 表使用率达到该千分比时转警告色。 */
internal const val PID_TABLE_WARN_PERMILLE = 800

@StringRes
internal fun ebpfTrackRes(t: EbpfTrack): Int =
    when (t) {
        EbpfTrack.NONE -> R.string.diagv4_track_none
        EbpfTrack.CORE -> R.string.diagv4_track_core
        EbpfTrack.COMPAT -> R.string.diagv4_track_compat
    }

@StringRes
internal fun netSpeedSourceRes(s: NetSpeedSource): Int =
    when (s) {
        NetSpeedSource.NONE -> R.string.diagv4_netspeed_none
        NetSpeedSource.BPF -> R.string.diagv4_netspeed_bpf
        NetSpeedSource.QTAGUID -> R.string.diagv4_netspeed_qtaguid
        NetSpeedSource.DUMPSYS -> R.string.diagv4_netspeed_dumpsys
    }

/** 未知名称返回 null，界面显示原名。 */
@StringRes
internal fun attachNameRes(name: String): Int? =
    when (name) {
        "binder" -> R.string.diagv4_attach_binder
        "signal" -> R.string.diagv4_attach_signal
        "net" -> R.string.diagv4_attach_net
        "pressure" -> R.string.diagv4_attach_pressure
        "rpc_name" -> R.string.diagv4_attach_rpc_name
        else -> null
    }

/** 内核事件有损失的总数：转发丢弃 + RingBuf 丢弃 + Re:Kernel 溢出。 */
internal fun KernelEventInfo.lossTotal(): Long = eventsDropped + ebpfRingDrops + rekernelOverflow

internal fun permilleText(permille: Int): String =
    String.format(Locale.US, "%.1f%%", permille / 10.0)

/** 内核辅助的内容（服务健康 · 内核事件页）：丢失提示、拓扑与指标；守护进程未上报时给说明。 */
internal fun LazyListScope.kernelAssistContent(
    health: com.zeaolv.astop.sdk.Health,
    effective: KernelSource?,
    onOpenNetApps: () -> Unit,
) {
    val kernel = health.kernelEvents
    if (kernel == null) {
        item(key = "not-reported", contentType = "card") {
            GroupCard(title = stringResource(R.string.diagv4_topology_title)) {
                CardBody { BodyText(stringResource(R.string.diagv4_not_reported)) }
            }
        }
        return
    }
    if (kernel.lossTotal() > 0)
        item(key = "loss", contentType = "notice") {
            NoticeCard(
                stringResource(
                    R.string.diagv4_loss_notice,
                    kernel.eventsDropped,
                    kernel.ebpfRingDrops,
                    kernel.rekernelOverflow,
                ),
                icon = AStopIcons.warning.outline,
                tint = AStopTheme.colors.danger,
            )
        }
    topologyCard(
        kernel,
        effective,
        health.nobtfPidTableInUse,
        health.nobtfPidTableUsage,
        onOpenNetApps,
    )
    metricsCard(kernel)
}

private fun LazyListScope.topologyCard(
    kernel: KernelEventInfo,
    effective: KernelSource?,
    nobtfInUse: Boolean,
    nobtfUsage: Float,
    onOpenNetApps: () -> Unit,
) {
    item(key = "topology", contentType = "card") {
        GroupCard(title = stringResource(R.string.diagv4_topology_title)) {
            InfoRow(
                stringResource(R.string.diagv4_topo_source),
                stringResource(kernelSourceRes(effective)),
            )
            InfoRow(
                stringResource(R.string.diagv4_topo_running),
                stringResource(
                    if (kernel.running) R.string.diagv4_topo_running_yes
                    else R.string.diagv4_topo_running_no
                ),
            )
            InfoRow(
                stringResource(R.string.diagv4_topo_mode),
                stringResource(kernelSourceRes(kernel.mode)),
            )
            InfoRow(
                stringResource(R.string.diagv4_topo_track),
                stringResource(ebpfTrackRes(kernel.ebpfTrack)),
            )
            InfoRow(
                stringResource(R.string.diagv4_topo_netspeed),
                stringResource(netSpeedSourceRes(kernel.netSpeedSource)),
            )
            if (kernel.netSpeedUidCount > 0) {
                ListRow(
                    stringResource(R.string.diagv4_topo_netspeed_apps),
                    trailing = {
                        Text(
                            formatCount(kernel.netSpeedUidCount.toLong()),
                            style = AStopTheme.typography.body,
                            color = AStopTheme.colors.onSurfaceVariant,
                        )
                    },
                    showChevron = true,
                    onClick = onOpenNetApps,
                )
            } else {
                InfoRow(
                    stringResource(R.string.diagv4_topo_netspeed_apps),
                    formatCount(kernel.netSpeedUidCount.toLong()),
                )
            }
            // 无 BTF PID 表：只在兼容轨道或守护进程声明在用时显示
            if (nobtfInUse || kernel.ebpfTrack == EbpfTrack.COMPAT) {
                val permille =
                    if (kernel.pidTablePermille > 0) kernel.pidTablePermille
                    else (nobtfUsage * 1000).toInt()
                val warn = permille >= PID_TABLE_WARN_PERMILLE
                InfoRow(
                    stringResource(R.string.diagv4_topo_pid_table),
                    stringResource(
                        R.string.diagv4_pid_table_value,
                        permilleText(permille),
                        kernel.pidTableLen,
                        PID_TABLE_CAPACITY,
                    ),
                )
                CardBody {
                    AStopLinearProgress(
                        progress = { permille / 1000f },
                        color = if (warn) AStopTheme.colors.warning else AStopTheme.colors.primary,
                    )
                }
            }
        }
    }
    if (kernel.attaches.isEmpty()) return
    item(key = "probes", contentType = "card") {
        GroupCard(title = stringResource(R.string.diagv4_probes_title)) {
            kernel.attaches.forEach { a ->
                ListRow(
                    attachNameRes(a.name)?.let { stringResource(it) } ?: a.name,
                    leadingIcon =
                        if (a.attached) AStopIcons.checkCircle.outline
                        else AStopIcons.error.outline,
                    iconTint =
                        if (a.attached) AStopTheme.colors.success else AStopTheme.colors.danger,
                    trailing = {
                        StatusBadge(
                            if (a.attached) a.hookType
                            else stringResource(R.string.diagv4_probe_not_attached),
                            if (a.attached) AStopTheme.colors.success else AStopTheme.colors.danger,
                            size = BadgeSize.Small,
                        )
                    },
                )
            }
        }
    }
}

/** 累计指标；有损失的格子标红。 */
private fun LazyListScope.metricsCard(kernel: KernelEventInfo) {
    item(key = "metrics", contentType = "card") {
        GroupCard(title = stringResource(R.string.diagv4_metrics_title)) {
            MetricGrid(
                listOf(
                    MetricCell(
                        stringResource(R.string.diagv4_m_forwarded),
                        formatCount(kernel.eventsForwarded),
                    ),
                    MetricCell(
                        stringResource(R.string.diagv4_m_dropped),
                        formatCount(kernel.eventsDropped),
                        danger = kernel.eventsDropped > 0,
                    ),
                    MetricCell(
                        stringResource(R.string.diagv4_m_ring_drops),
                        formatCount(kernel.ebpfRingDrops),
                        danger = kernel.ebpfRingDrops > 0,
                    ),
                    MetricCell(
                        stringResource(R.string.diagv4_m_rekernel_overflow),
                        formatCount(kernel.rekernelOverflow),
                        danger = kernel.rekernelOverflow > 0,
                    ),
                    MetricCell(
                        stringResource(R.string.diagv4_m_pid_len),
                        formatCount(kernel.pidTableLen.toLong()),
                    ),
                )
            )
        }
    }
}
