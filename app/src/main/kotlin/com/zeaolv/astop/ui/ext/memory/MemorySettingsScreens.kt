package com.zeaolv.astop.ui.ext.memory

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.SwitchRow
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.sdk.MemoryCompactionMode
import com.zeaolv.astop.sdk.MemoryGcMode
import com.zeaolv.astop.sdk.MemoryPolicyMode
import com.zeaolv.astop.sdk.MemorySettingsInfo
import com.zeaolv.astop.sdk.MemoryTrimMode
import com.zeaolv.astop.sdk.ZramDisksizeMode
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.ChoiceRow
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.InfoRow
import com.zeaolv.astop.ui.common.IntField
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.SliderRow
import com.zeaolv.astop.ui.common.rememberBytes
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val GIB = 1L shl 30

@Composable
fun MemorySettingsRoute(vm: MemorySettingsViewModel, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    MemorySettingsScreen(state, vm, onBack)
}

/** 全局内存管理设置；保存后以扩展规整后的值回显。 */
@Composable
fun MemorySettingsScreen(
    state: MemorySettingsState,
    vm: MemorySettingsViewModel,
    onBack: () -> Unit,
) {
    val b = state.draft.butler
    PageScaffold(
        title = stringResource(R.string.ext_memory_settings),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
    ) { padding ->
        PageList(padding) {
            settingsStatus(state, vm)
            if (state.info == null) return@PageList
            item(key = "mode", contentType = "card") {
                GroupCard(title = stringResource(R.string.ext_memory_butler)) {
                    ChoiceRow(
                        stringResource(R.string.ext_memory_butler_mode),
                        b.mode,
                        listOf(
                            MemoryPolicyMode.AUTO to policyLabel(MemoryPolicyMode.AUTO),
                            MemoryPolicyMode.OFF to policyLabel(MemoryPolicyMode.OFF),
                            MemoryPolicyMode.CUSTOM to policyLabel(MemoryPolicyMode.CUSTOM),
                        ),
                        { v -> vm.editButler { it.copy(mode = v) } },
                    )
                }
            }
            if (b.mode == MemoryPolicyMode.CUSTOM) {
                item(key = "custom", contentType = "card") {
                    GroupCard(title = stringResource(R.string.ext_memory_custom)) {
                        ChoiceRow(
                            stringResource(R.string.ext_memory_trim),
                            b.trimMode,
                            MemoryTrimMode.entries.map { it to trimLabel(it) },
                            { v -> vm.editButler { it.copy(trimMode = v) } },
                            help = stringResource(R.string.ext_memory_trim_hint),
                        )
                        ChoiceRow(
                            stringResource(R.string.ext_memory_gc),
                            b.gcMode,
                            MemoryGcMode.entries.map { it to gcLabel(it) },
                            { v -> vm.editButler { it.copy(gcMode = v) } },
                            help = stringResource(R.string.ext_memory_gc_hint),
                        )
                        ChoiceRow(
                            stringResource(R.string.ext_memory_compaction),
                            b.compactionMode,
                            MemoryCompactionMode.entries.map { it to compactionLabel(it) },
                            { v -> vm.editButler { it.copy(compactionMode = v) } },
                            help = stringResource(R.string.ext_memory_compaction_hint),
                        )
                    }
                }
            }
            if (b.mode != MemoryPolicyMode.OFF) {
                item(key = "timing", contentType = "card") {
                    GroupCard(title = stringResource(R.string.ext_memory_timing)) {
                        MinutesSliderRow(
                            stringResource(R.string.ext_memory_runtime_threshold),
                            b.runtimeThresholdSec,
                            ButlerRanges.runtimeMinutes,
                        ) { v ->
                            vm.editButler { it.copy(runtimeThresholdSec = v) }
                        }
                        MinutesSliderRow(
                            stringResource(R.string.ext_memory_gc_cooldown),
                            b.gcCooldownSec,
                            ButlerRanges.gcCooldownMinutes,
                        ) { v ->
                            vm.editButler { it.copy(gcCooldownSec = v) }
                        }
                        MinutesSliderRow(
                            stringResource(R.string.ext_memory_compaction_cooldown),
                            b.compactionCooldownSec,
                            ButlerRanges.compactionCooldownMinutes,
                        ) { v ->
                            vm.editButler { it.copy(compactionCooldownSec = v) }
                        }
                    }
                }
            }
            item(key = "mglru", contentType = "card") {
                GroupCard(title = stringResource(R.string.ext_memory_other)) {
                    SwitchRow(
                        stringResource(R.string.ext_memory_mglru),
                        state.draft.mglruTune,
                        { v -> vm.edit { it.copy(mglruTune = v) } },
                        help = stringResource(R.string.ext_memory_mglru_hint),
                    )
                }
            }
            item(key = "save", contentType = "card") {
                SaveBar(state, vm, onReset = vm::resetButlerDefaults)
            }
        }
    }
}

private const val ZRAM_REFRESH_MS = 5_000L

@Composable
fun ZramSettingsRoute(vm: MemorySettingsViewModel, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                vm.refreshZram()
                delay(ZRAM_REFRESH_MS)
            }
        }
    }
    ZramSettingsScreen(state, vm, onBack)
}

/** ZRAM 设置；会触发重建的改动保存前要确认。 */
@Composable
fun ZramSettingsScreen(
    state: MemorySettingsState,
    vm: MemorySettingsViewModel,
    onBack: () -> Unit,
) {
    val z = state.draft.zram
    val info = state.info
    var confirm by remember { mutableStateOf(false) }
    PageScaffold(
        title = stringResource(R.string.ext_memory_zram_settings),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
    ) { padding ->
        PageList(padding) {
            settingsStatus(state, vm)
            if (info == null) return@PageList
            item(key = "takeover", contentType = "card") {
                GroupCard(title = stringResource(R.string.ext_memory_zram_takeover)) {
                    SwitchRow(
                        stringResource(R.string.ext_memory_zram_takeover_switch),
                        z.enabled,
                        { v -> vm.editZram { it.copy(enabled = v) } },
                        subtitle =
                            stringResource(
                                if (z.enabled) R.string.ext_memory_zram_takeover_on_hint
                                else R.string.ext_memory_zram_takeover_off_hint
                            ),
                    )
                }
            }
            item(key = "capacity", contentType = "card") { CapacityCard(state, info, vm) }
            item(key = "algorithm", contentType = "card") { AlgorithmCard(state, info, vm) }
            item(key = "swappiness", contentType = "card") { SwappinessCard(state, vm) }
            item(key = "background", contentType = "card") { BackgroundCard(state, vm) }
            item(key = "vendor", contentType = "card") {
                GroupCard(title = stringResource(R.string.ext_memory_other)) {
                    SwitchRow(
                        stringResource(R.string.ext_memory_vendor_props),
                        state.draft.vendorProps,
                        { v -> vm.edit { it.copy(vendorProps = v) } },
                        help = stringResource(R.string.ext_memory_vendor_props_hint),
                        enabled = z.enabled,
                    )
                }
            }
            item(key = "save", contentType = "card") {
                SaveBar(
                    state,
                    vm,
                    onReset = vm::resetZramDefaults,
                    onSave = { if (state.rebuildOnSave) confirm = true else vm.save() },
                )
            }
        }
    }
    if (confirm) {
        ConfirmDialog(
            title = stringResource(R.string.ext_memory_rebuild_title),
            text = stringResource(R.string.ext_memory_rebuild_text),
            confirmText = stringResource(R.string.action_save),
            onConfirm = {
                confirm = false
                vm.save()
            },
            onDismiss = { confirm = false },
        )
    }
}

@Composable
private fun CapacityCard(
    state: MemorySettingsState,
    info: MemorySettingsInfo,
    vm: MemorySettingsViewModel,
) {
    val z = state.draft.zram
    val on = z.enabled
    val modes = listOf(ZramDisksizeMode.SYSTEM, ZramDisksizeMode.AUTO, ZramDisksizeMode.FIXED)
    GroupCard(title = stringResource(R.string.ext_memory_zram_capacity)) {
        CardBody {
            SegmentedControl(
                options =
                    listOf(
                        stringResource(R.string.ext_memory_capacity_system),
                        stringResource(R.string.ext_memory_capacity_auto),
                        stringResource(R.string.ext_memory_capacity_fixed),
                    ),
                selectedIndex = modes.indexOf(z.disksizeMode).coerceAtLeast(0),
                onSelect = { i ->
                    val mode = modes[i]
                    vm.editZram { cur ->
                        if (
                            mode == ZramDisksizeMode.FIXED &&
                                cur.disksizeBytes < info.minDisksizeBytes
                        ) {
                            // 切到固定容量时以当前估算值（对齐 0.5 GiB）为起点
                            val estimate = estimateAutoDisksize(info, cur, state.saved?.zram ?: cur)
                            val half = GIB / 2
                            val start =
                                (estimate / half * half).coerceIn(
                                    info.minDisksizeBytes,
                                    maxOf(info.minDisksizeBytes, info.maxDisksizeBytes),
                                )
                            cur.copy(disksizeMode = mode, disksizeBytes = start)
                        } else {
                            cur.copy(disksizeMode = mode)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = on,
            )
        }
        when (z.disksizeMode) {
            ZramDisksizeMode.SYSTEM -> Unit
            ZramDisksizeMode.AUTO -> {
                val estimate = estimateAutoDisksize(info, z, state.saved?.zram ?: z)
                if (estimate > 0) {
                    InfoRow(
                        stringResource(R.string.ext_memory_capacity_estimate),
                        rememberBytes(estimate),
                    )
                }
                IntField(
                    z.largeRamThresholdGb,
                    { v -> vm.editZram { it.copy(largeRamThresholdGb = v) } },
                    stringResource(R.string.ext_memory_large_ram_threshold),
                    enabled = on,
                )
                IntField(
                    z.largeRamRatioPercent,
                    { v -> vm.editZram { it.copy(largeRamRatioPercent = v) } },
                    stringResource(R.string.ext_memory_large_ram_ratio),
                    enabled = on,
                )
                IntField(
                    z.zstdRatioPercent,
                    { v -> vm.editZram { it.copy(zstdRatioPercent = v) } },
                    stringResource(R.string.ext_memory_zstd_ratio),
                    enabled = on,
                )
                IntField(
                    z.defaultRatioPercent,
                    { v -> vm.editZram { it.copy(defaultRatioPercent = v) } },
                    stringResource(R.string.ext_memory_default_ratio),
                    enabled = on,
                )
            }
            ZramDisksizeMode.FIXED -> {
                val min = info.minDisksizeBytes
                val max = info.maxDisksizeBytes
                if (max > min) {
                    DraftSliderRow(
                        title = stringResource(R.string.ext_memory_fixed_size),
                        value = z.disksizeBytes.coerceIn(min, max) / GIB.toFloat(),
                        range = min / GIB.toFloat()..max / GIB.toFloat(),
                        label = { rememberBytes((it * GIB).toLong()) },
                        enabled = on,
                    ) { g ->
                        val bytes = ((g * 2).roundToInt() / 2.0 * GIB).toLong()
                        vm.editZram { it.copy(disksizeBytes = bytes.coerceIn(min, max)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlgorithmCard(
    state: MemorySettingsState,
    info: MemorySettingsInfo,
    vm: MemorySettingsViewModel,
) {
    val z = state.draft.zram
    val on = z.enabled
    GroupCard(title = stringResource(R.string.ext_memory_algorithm)) {
        CardBody {
            SegmentedControl(
                options =
                    listOf(
                        stringResource(R.string.ext_memory_follow_system),
                        stringResource(R.string.ext_memory_managed),
                    ),
                selectedIndex = if (z.algorithmFollowSystem) 0 else 1,
                onSelect = { i -> vm.editZram { it.copy(algorithmFollowSystem = i == 0) } },
                modifier = Modifier.fillMaxWidth(),
                enabled = on,
            )
        }
        val shown = algorithmRowValue(state.saved?.zram, z, info.currentAlgorithm)
        if (on && info.supportedAlgorithms.isNotEmpty()) {
            ChoiceRow(
                stringResource(R.string.ext_memory_algorithm_current),
                shown,
                algorithmOptions(info, shown),
                { v -> vm.editZram { it.withAlgorithm(v) } },
                subtitle =
                    if (state.zramPending && !algorithmDirty(state.saved?.zram, z)) {
                        stringResource(R.string.ext_memory_pending_value)
                    } else {
                        null
                    },
                help = stringResource(R.string.ext_memory_algorithm_current_hint),
            )
        } else {
            InfoRow(stringResource(R.string.ext_memory_algorithm_current), info.currentAlgorithm)
        }
        if (!z.algorithmFollowSystem && info.supportedAlgorithms.isNotEmpty()) {
            val perf = z.perfAlgorithms.firstOrNull().orEmpty()
            val cap = z.capAlgorithms.firstOrNull().orEmpty()
            ChoiceRow(
                stringResource(R.string.ext_memory_algorithm_normal),
                perf,
                algorithmOptions(info, perf),
                { v ->
                    vm.editZram { it.copy(perfAlgorithms = moveToFirst(it.perfAlgorithms, v)) }
                },
                help = stringResource(R.string.ext_memory_algorithm_normal_hint),
                enabled = on,
            )
            ChoiceRow(
                stringResource(R.string.ext_memory_algorithm_heavy),
                cap,
                algorithmOptions(info, cap),
                { v -> vm.editZram { it.copy(capAlgorithms = moveToFirst(it.capAlgorithms, v)) } },
                help = stringResource(R.string.ext_memory_algorithm_heavy_hint),
                enabled = on,
            )
        }
    }
}

private fun algorithmOptions(
    info: MemorySettingsInfo,
    current: String,
): List<Pair<String, String>> {
    val all = (info.supportedAlgorithms + current).filter { it.isNotEmpty() }.distinct()
    return all.map { it to it }
}

@Composable
private fun SwappinessCard(state: MemorySettingsState, vm: MemorySettingsViewModel) {
    val z = state.draft.zram
    val on = z.enabled
    GroupCard(
        title = stringResource(R.string.ext_memory_swappiness),
        help = stringResource(R.string.ext_memory_swappiness_hint),
    ) {
        CardBody {
            SegmentedControl(
                options =
                    listOf(
                        stringResource(R.string.ext_memory_follow_system),
                        stringResource(R.string.ext_memory_managed),
                    ),
                selectedIndex = if (z.swappinessFollowSystem) 0 else 1,
                onSelect = { i -> vm.editZram { it.copy(swappinessFollowSystem = i == 0) } },
                modifier = Modifier.fillMaxWidth(),
                enabled = on,
            )
        }
        if (!z.swappinessFollowSystem) {
            val range = ZramRanges.swappiness
            DraftSliderRow(
                title = stringResource(R.string.ext_memory_swappiness_normal),
                value = z.swappinessNormal.coerceIn(range).toFloat(),
                range = range.first.toFloat()..range.last.toFloat(),
                label = { it.roundToInt().toString() },
                enabled = on,
            ) { v ->
                vm.editZram { it.copy(swappinessNormal = v.roundToInt()) }
            }
            DraftSliderRow(
                title = stringResource(R.string.ext_memory_swappiness_heavy),
                value = z.swappinessAggressive.coerceIn(range).toFloat(),
                range = range.first.toFloat()..range.last.toFloat(),
                label = { it.roundToInt().toString() },
                enabled = on,
            ) { v ->
                vm.editZram { it.copy(swappinessAggressive = v.roundToInt()) }
            }
        }
    }
}

@Composable
private fun BackgroundCard(state: MemorySettingsState, vm: MemorySettingsViewModel) {
    val z = state.draft.zram
    val on = z.enabled
    GroupCard(
        title = stringResource(R.string.ext_memory_heavy_title),
        help = stringResource(R.string.ext_memory_heavy_hint),
    ) {
        IntField(
            z.bgAppThreshold,
            { v -> vm.editZram { it.copy(bgAppThreshold = v) } },
            stringResource(R.string.ext_memory_bg_threshold),
            enabled = on,
        )
        IntField(
            z.bgAppThresholdExit,
            { v -> vm.editZram { it.copy(bgAppThresholdExit = v) } },
            stringResource(R.string.ext_memory_bg_threshold_exit),
            enabled = on,
        )
        IntField(
            z.algoSwitchScreenOffSec,
            { v -> vm.editZram { it.copy(algoSwitchScreenOffSec = v) } },
            stringResource(R.string.ext_memory_algo_screen_off),
            enabled = on,
        )
        IntField(
            z.algoSwitchCooldownSec,
            { v -> vm.editZram { it.copy(algoSwitchCooldownSec = v) } },
            stringResource(R.string.ext_memory_algo_cooldown),
            enabled = on,
        )
    }
}

private fun LazyListScope.settingsStatus(state: MemorySettingsState, vm: MemorySettingsViewModel) {
    if (state.info == null) {
        item(key = "load", contentType = "card") {
            GroupCard {
                if (state.loading) {
                    LoadingBox()
                } else {
                    EmptyHint(stringResource(R.string.ext_memory_load_failed))
                    TextButton(stringResource(R.string.action_retry), vm::load)
                }
            }
        }
    }
    if (state.adjusted) {
        item(key = "adjusted", contentType = "card") {
            NoticeCard(
                stringResource(R.string.ext_memory_adjusted),
                icon = AStopIcons.warning.outline,
                tint = AStopTheme.colors.warning,
                actionText = stringResource(R.string.action_got_it),
                onAction = vm::dismissAdjusted,
            )
        }
    }
}

/** 底部操作区：保存（有改动且数值合法才可用）、放弃、恢复默认。 */
@Composable
private fun SaveBar(
    state: MemorySettingsState,
    vm: MemorySettingsViewModel,
    onReset: () -> Unit,
    onSave: () -> Unit = vm::save,
) {
    GroupCard {
        CardBody {
            if (!state.valid) {
                BodyText(
                    stringResource(R.string.ext_memory_invalid),
                    color = AStopTheme.colors.danger,
                )
            }
            CardActions {
                TextButton(stringResource(R.string.action_reset), onReset)
                if (state.dirty) {
                    SecondaryButton(stringResource(R.string.ext_memory_discard), vm::discard)
                }
                PrimaryButton(
                    stringResource(R.string.action_save),
                    onSave,
                    enabled = state.canSave,
                )
            }
        }
    }
}

/** 分钟单位的时长滑块；0..86400 秒内任何值都可显示，提交时取整分钟。 */
@Composable
private fun MinutesSliderRow(
    title: String,
    seconds: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
) {
    DraftSliderRow(
        title = title,
        value = (seconds / 60f).coerceIn(range.first.toFloat(), range.last.toFloat()),
        range = range.first.toFloat()..range.last.toFloat(),
        label = { stringResource(R.string.duration_minutes, it.roundToInt().coerceAtLeast(1)) },
    ) { v ->
        onChange(v.roundToInt().coerceAtLeast(1) * 60)
    }
}

/** 拖动时标签随草稿值变化，松手才提交。 */
@Composable
private fun DraftSliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    label: @Composable (Float) -> String,
    enabled: Boolean = true,
    onCommit: (Float) -> Unit,
) {
    var shown by remember(value) { mutableFloatStateOf(value) }
    SliderRow(
        title = title,
        value = value,
        range = range,
        valueLabel = label(shown),
        onCommit = onCommit,
        enabled = enabled,
        onDraft = { shown = it },
    )
}
