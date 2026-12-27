package com.zeaolv.astop.ui.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.designsystem.components.InsetPanel
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.tnum
import com.zeaolv.astop.ui.common.CardBody
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.delay

internal const val DASH = "—"

internal const val MONITOR_INTERVAL_MS = 2_000L

/** 微秒耗时：>= 1 s 用秒，>= 1 ms 用毫秒，否则微秒；无样本（null）显示 [DASH]。 */
internal fun formatMicros(micros: Long?): String =
    when {
        micros == null -> DASH
        micros >= 1_000_000 -> String.format(Locale.US, "%.2f s", micros / 1_000_000.0)
        micros >= 1_000 -> String.format(Locale.US, "%.1f ms", micros / 1_000.0)
        else -> "$micros μs"
    }

internal fun formatCount(value: Long): String = NumberFormat.getIntegerInstance().format(value)

/** Binder 冻结成功率（整数百分比）；从未尝试为 null。 */
internal fun binderSuccessPercent(ok: Long, failed: Long): Int? {
    val total = ok + failed
    return if (total <= 0) null else (ok * 100 / total).toInt()
}

/** 一格指标；[warn] 用警告色（性能偏慢，不用红色），[danger] 用危险色（有损失）。 */
internal data class MetricCell(
    val label: String,
    val value: String,
    val warn: Boolean = false,
    val danger: Boolean = false,
)

/** 两列指标格；奇数个时最后一格右侧留空。 */
@Composable
internal fun MetricGrid(cells: List<MetricCell>) {
    CardBody {
        cells.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                pair.forEach { MetricTile(it, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MetricTile(cell: MetricCell, modifier: Modifier = Modifier) {
    val colors = AStopTheme.colors
    val tint =
        when {
            cell.danger -> colors.danger
            cell.warn -> colors.warning
            else -> colors.onSurface
        }
    InsetPanel(modifier, contentPadding = PaddingValues(Spacing.Md)) {
        Text(
            cell.label,
            style = AStopTheme.typography.label,
            color = colors.onSurfaceVariant,
            maxLines = 2,
        )
        Text(
            cell.value,
            style = AStopTheme.typography.titleSmall.tnum(),
            color = tint,
            modifier = Modifier.padding(top = Spacing.Xs),
        )
    }
}

/** STARTED 期间每 2 秒静默刷新，不可见时停止。 */
@Composable
internal fun MonitorPollEffect(vm: HealthMonitorViewModel) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, vm) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(MONITOR_INTERVAL_MS)
                vm.refresh(silent = true)
            }
        }
    }
}
