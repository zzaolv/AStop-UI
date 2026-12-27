package com.zeaolv.astop.ui.ext.memory

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppContainer
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardDensity
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppMemory
import com.zeaolv.astop.sdk.MemoryCompactionMode
import com.zeaolv.astop.sdk.MemoryGcMode
import com.zeaolv.astop.sdk.MemoryPolicyMode
import com.zeaolv.astop.sdk.MemoryTrimMode
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.ChoiceRow
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.InfoRow
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.common.rememberBytes
import com.zeaolv.astop.ui.common.rememberDateTime
import com.zeaolv.astop.ui.common.rememberDuration
import java.time.Duration

/** 应用详情里的内存管理卡：策略（选自定义时才展开各项）、累计释放、累计动作、最近一次整理与「立即整理」，结果用提示条告知。 标题由外层分区给出，卡内不再重复。 */
@Composable
@Suppress("UNUSED_PARAMETER")
fun MemoryAppSection(key: AppKey, c: AppContainer, onOpen: (String) -> Unit) {
    val vm =
        appViewModel("memory-app-${key.userId}-${key.packageName}") {
            MemoryAppViewModel(it.client, it.bus, key, it.cache)
        }
    val state by vm.uiState.collectAsStateWithLifecycle()
    MemoryAppSectionContent(state, vm)
}

@Composable
internal fun MemoryAppSectionContent(state: MemoryAppState, vm: MemoryAppViewModel) {
    val lastRun = state.lastRun
    if (lastRun != null) {
        val context = LocalContext.current
        val text = cycleSummary(lastRun)
        LaunchedEffect(lastRun) {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            vm.lastRunShown()
        }
    }
    GroupCard(density = CardDensity.Compact) {
        val data = state.data
        if (data == null) {
            if (state.loading) LoadingBox()
            else {
                CardBody { BodyText(stringResource(R.string.ext_memory_load_failed)) }
                TextButton(stringResource(R.string.action_retry), vm::load, compact = true)
            }
            return@GroupCard
        }
        state.message?.let { m ->
            CardBody { BodyText(m.text(), color = AStopTheme.colors.danger) }
            TextButton(stringResource(R.string.action_dismiss), vm::messageShown, compact = true)
        }
        PolicyRows(data, state.saving, vm)
        StatsRows(data)
        CardBody {
            CardActions {
                SecondaryButton(
                    stringResource(
                        if (state.running) R.string.ext_memory_running
                        else R.string.ext_memory_run_once_app
                    ),
                    vm::runOnce,
                    enabled = !state.running,
                    compact = true,
                )
            }
        }
    }
}

@Composable
private fun PolicyRows(data: AppMemory, saving: Boolean, vm: MemoryAppViewModel) {
    val p = data.policy
    val inheritLabel =
        if (p.mode == MemoryPolicyMode.INHERIT) {
            stringResource(
                R.string.ext_memory_follow_global_current,
                policyLabel(data.effective.mode),
            )
        } else {
            stringResource(R.string.ext_memory_follow_global)
        }
    ChoiceRow(
        stringResource(R.string.ext_memory_app_policy),
        p.mode,
        listOf(
            MemoryPolicyMode.INHERIT to inheritLabel,
            MemoryPolicyMode.OFF to policyLabel(MemoryPolicyMode.OFF),
            MemoryPolicyMode.AUTO to policyLabel(MemoryPolicyMode.AUTO),
            MemoryPolicyMode.CUSTOM to policyLabel(MemoryPolicyMode.CUSTOM),
        ),
        { v -> vm.updatePolicy { it.copy(mode = v) } },
        enabled = !saving,
    )
    if (p.mode != MemoryPolicyMode.CUSTOM) return
    ChoiceRow(
        stringResource(R.string.ext_memory_trim),
        p.trimMode,
        MemoryTrimMode.entries.map { it to trimLabel(it) },
        { v -> vm.updatePolicy { it.copy(trimMode = v) } },
        enabled = !saving,
    )
    ChoiceRow(
        stringResource(R.string.ext_memory_gc),
        p.gcMode,
        MemoryGcMode.entries.map { it to gcLabel(it) },
        { v -> vm.updatePolicy { it.copy(gcMode = v) } },
        enabled = !saving,
    )
    ChoiceRow(
        stringResource(R.string.ext_memory_compaction),
        p.compactionMode,
        MemoryCompactionMode.entries.map { it to compactionLabel(it) },
        { v -> vm.updatePolicy { it.copy(compactionMode = v) } },
        enabled = !saving,
    )
    ChoiceRow(
        stringResource(R.string.ext_memory_runtime_threshold),
        p.runtimeThresholdSec,
        secondsOptions(p.runtimeThresholdSec),
        { v -> vm.updatePolicy { it.copy(runtimeThresholdSec = v) } },
        enabled = !saving,
    )
    ChoiceRow(
        stringResource(R.string.ext_memory_gc_cooldown),
        p.gcCooldownSec,
        secondsOptions(p.gcCooldownSec),
        { v -> vm.updatePolicy { it.copy(gcCooldownSec = v) } },
        enabled = !saving,
    )
    ChoiceRow(
        stringResource(R.string.ext_memory_compaction_cooldown),
        p.compactionCooldownSec,
        secondsOptions(p.compactionCooldownSec),
        { v -> vm.updatePolicy { it.copy(compactionCooldownSec = v) } },
        enabled = !saving,
    )
}

/** 时长选项：0 表示跟随全局；当前值不在预设档时补上，避免显示为空。 */
@Composable
private fun secondsOptions(current: Int): List<Pair<Int, String>> {
    val values = (listOf(0, 300, 900, 1_800, 3_600, 7_200) + current).distinct().sorted()
    return values.map { s ->
        s to
            if (s == 0) stringResource(R.string.ext_memory_follow_global)
            else rememberDuration(Duration.ofSeconds(s.toLong()))
    }
}

@Composable
private fun StatsRows(data: AppMemory) {
    val s = data.stats
    InfoRow(stringResource(R.string.ext_memory_total_freed), rememberBytes(s.freedBytes))
    InfoRow(
        stringResource(R.string.ext_memory_app_counts),
        stringResource(
            R.string.ext_memory_app_counts_value,
            s.trimCount,
            s.gcCount,
            s.fileCount + s.anonCount + s.fullCount,
        ),
    )
    s.lastReclaim?.let { t ->
        InfoRow(
            stringResource(R.string.ext_memory_app_last_reclaim),
            rememberDateTime(t),
            subtitle = s.lastAction?.let { stringResource(memoryActionRes(it)) },
        )
    }
}
