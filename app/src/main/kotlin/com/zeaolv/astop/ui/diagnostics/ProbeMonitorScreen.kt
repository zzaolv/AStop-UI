package com.zeaolv.astop.ui.diagnostics

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.sdk.EnginePerf
import com.zeaolv.astop.sdk.ProbeChannel
import com.zeaolv.astop.sdk.ProbeProcessKind
import com.zeaolv.astop.sdk.ProbeStatus
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.NoticeCard

@StringRes
internal fun probeKindRes(kind: ProbeProcessKind): Int =
    when (kind) {
        ProbeProcessKind.SYSTEM_SERVER -> R.string.diagv4_kind_system_server
        ProbeProcessKind.SYSTEMUI -> R.string.diagv4_kind_systemui
        ProbeProcessKind.GMS -> R.string.diagv4_kind_gms
        ProbeProcessKind.VENDOR -> R.string.diagv4_kind_vendor
        ProbeProcessKind.UNKNOWN -> R.string.diagv4_kind_unknown
    }

/** 通道数据还没到时按进程名归类。 */
private fun kindOfProcess(name: String): ProbeProcessKind =
    when {
        name == "system_server" -> ProbeProcessKind.SYSTEM_SERVER
        name.startsWith("com.android.systemui") -> ProbeProcessKind.SYSTEMUI
        name.startsWith("com.google.android.gms") -> ProbeProcessKind.GMS
        name.startsWith("com.oplus.battery") ||
            name.startsWith("com.oplus.athena") ||
            name.startsWith("com.miui.powerkeeper") -> ProbeProcessKind.VENDOR
        else -> ProbeProcessKind.UNKNOWN
    }

/** 探针识别到的系统特征对应的显示名；厂商类特征（`vivo`）由具体系统名代表，不单独显示。 */
private fun romLabel(trait: String): String? =
    when (trait) {
        "coloros" -> "ColorOS"
        "hyperos" -> "HyperOS"
        "miui" -> "MIUI"
        "originos" -> "OriginOS"
        "funtouchos" -> "Funtouch OS"
        "oneui" -> "One UI"
        "flyme" -> "Flyme"
        "aosp" -> "AOSP"
        else -> null
    }

/** 性能偏慢阈值（微秒）：超过只用警告色，不用红色。 */
internal const val LOOP_SLOW_MICROS = 100_000L
internal const val FREEZE_SLOW_MICROS = 50_000L
internal const val BINDER_RATE_MIN_PERCENT = 95
internal const val QUEUE_DEEP = 32

/** 探针丢弃了事件时的提示（服务健康 · 探针页）。 */
internal fun LazyListScope.probeDropNotice(channels: List<ProbeChannel>) {
    val dropped = channels.sumOf { it.probeDroppedEvents }
    if (dropped > 0)
        item(key = "drop-notice", contentType = "notice") {
            NoticeCard(
                stringResource(R.string.diagv4_probe_drop_notice, dropped),
                icon = AStopIcons.warning.outline,
                tint = AStopTheme.colors.warning,
            )
        }
}

/** 没有样本的项显示"—"，守护进程整体未上报时给说明。 */
internal fun LazyListScope.perfCard(perf: EnginePerf?) {
    item(key = "perf", contentType = "card") {
        GroupCard(title = stringResource(R.string.diagv4_perf_title)) {
            if (perf == null) {
                CardBody { BodyText(stringResource(R.string.diagv4_not_reported)) }
                return@GroupCard
            }
            val rate = binderSuccessPercent(perf.binderFreezeOk, perf.binderFreezeFailed)
            MetricGrid(
                listOf(
                    MetricCell(
                        stringResource(R.string.diagv4_perf_loop_last),
                        formatMicros(perf.loopLastMicros),
                        warn = perf.loopLastMicros >= LOOP_SLOW_MICROS,
                    ),
                    MetricCell(
                        stringResource(R.string.diagv4_perf_loop_avg),
                        formatMicros(perf.loopAvgMicros),
                        warn = (perf.loopAvgMicros ?: 0) >= LOOP_SLOW_MICROS,
                    ),
                    MetricCell(
                        stringResource(R.string.diagv4_perf_event_latency),
                        formatMicros(perf.eventLatencyAvgMicros),
                        warn = (perf.eventLatencyAvgMicros ?: 0) >= LOOP_SLOW_MICROS,
                    ),
                    MetricCell(
                        stringResource(R.string.diagv4_perf_freeze),
                        formatMicros(perf.freezeJobAvgMicros),
                        warn = (perf.freezeJobAvgMicros ?: 0) >= FREEZE_SLOW_MICROS,
                    ),
                    MetricCell(
                        stringResource(R.string.diagv4_perf_thaw),
                        formatMicros(perf.thawAvgMicros),
                        warn = (perf.thawAvgMicros ?: 0) >= FREEZE_SLOW_MICROS,
                    ),
                    MetricCell(
                        stringResource(R.string.diagv4_perf_binder_rate),
                        rate?.let { "$it%" } ?: DASH,
                        warn = rate != null && rate < BINDER_RATE_MIN_PERCENT,
                    ),
                    MetricCell(
                        stringResource(R.string.diagv4_perf_binder_counts),
                        "${formatCount(perf.binderFreezeOk)} / " +
                            formatCount(perf.binderFreezeFailed),
                    ),
                    MetricCell(
                        stringResource(R.string.diagv4_perf_queue),
                        perf.pendingJobs.toString(),
                        warn = perf.pendingJobs >= QUEUE_DEEP,
                    ),
                    MetricCell(
                        stringResource(R.string.diagv4_perf_eps),
                        perf.eventsPerSec.lastOrNull()?.let {
                            stringResource(R.string.unit_per_second, it.toString())
                        } ?: DASH,
                    ),
                    MetricCell(
                        stringResource(R.string.diagv4_perf_total),
                        formatCount(perf.eventsTotal),
                    ),
                )
            )
        }
    }
}

/** 探针卡：连接数与系统徽章，下面每个探针进程一行；正常的只打勾，有问题的写明状态。没有探针的常用作用域列在最后。 */
internal fun LazyListScope.probesCard(probes: List<ProbeStatus>?, channels: List<ProbeChannel>) {
    if (probes == null) {
        item(key = "loading", contentType = "loading") { LoadingBox() }
        return
    }
    item(key = "probes", contentType = "card") {
        val colors = AStopTheme.colors
        val kinds = channels.associate { it.processName to it.kind }
        val rows = probes.map { (kinds[it.process] ?: kindOfProcess(it.process)) to it }
        val traits = channels.flatMap { it.romTraits }.distinct()
        val expected = buildList {
            add(ProbeProcessKind.SYSTEMUI)
            add(ProbeProcessKind.GMS)
            // 只有这些系统有厂商作用域
            if (traits.any { it == "coloros" || it == "hyperos" || it == "miui" })
                add(ProbeProcessKind.VENDOR)
        }
        GroupCard {
            ListRow(
                stringResource(
                    R.string.diag_probes_value,
                    probes.count { it.connected },
                    probes.size,
                ),
                leadingIcon = AStopIcons.process.outline,
                iconTint = TileColors.Purple,
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                        traits.mapNotNull(::romLabel).forEach {
                            StatusBadge(it, colors.onSurfaceVariant, size = BadgeSize.Small)
                        }
                    }
                },
            )
            rows
                .sortedBy { it.first.ordinal }
                .forEach { (kind, probe) ->
                    ListRow(
                        stringResource(probeKindRes(kind)),
                        subtitle =
                            listOfNotNull(
                                    probe.process.takeIf { kind != ProbeProcessKind.SYSTEM_SERVER },
                                    probe.version.takeIf { probe.outdated },
                                )
                                .joinToString(" · ")
                                .ifEmpty { null },
                        trailing = { ProbeState(probe) },
                    )
                }
            expected
                .filter { kind -> rows.none { it.first == kind } }
                .forEach { kind ->
                    ListRow(
                        stringResource(probeKindRes(kind)),
                        trailing = {
                            StatusBadge(
                                stringResource(R.string.diagv4_scope_inactive),
                                colors.onSurfaceVariant,
                                size = BadgeSize.Small,
                            )
                        },
                    )
                }
        }
    }
}

@Composable
private fun ProbeState(probe: ProbeStatus) {
    val colors = AStopTheme.colors
    if (probe.connected && !probe.outdated) {
        Icon(
            AStopIcons.checkCircle.outline,
            contentDescription = stringResource(R.string.probe_connected),
            tint = colors.success,
            modifier = Modifier.size(Sizes.IconMedium),
        )
    } else {
        StatusBadge(
            stringResource(
                if (probe.connected) R.string.probe_pending_reboot else R.string.probe_disconnected
            ),
            colors.warning,
            size = BadgeSize.Small,
        )
    }
}
