package com.zeaolv.astop.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.DangerButton
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.SwitchRow
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.sdk.ActualFreezeBackend
import com.zeaolv.astop.sdk.EngineInfo
import com.zeaolv.astop.sdk.EngineState
import com.zeaolv.astop.sdk.FreezeMethod
import com.zeaolv.astop.sdk.KernelSource
import com.zeaolv.astop.sdk.OomCurve
import com.zeaolv.astop.sdk.OomPolicy
import com.zeaolv.astop.sdk.OomRule
import com.zeaolv.astop.sdk.UmmsMode
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.ChoiceRow
import com.zeaolv.astop.ui.common.ClampedCard
import com.zeaolv.astop.ui.common.DoubleField
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.IntField
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold

@Composable
fun FreezeSettingsRoute(
    viewModel: FreezeSettingsViewModel,
    onBack: () -> Unit,
    onOpenOomRules: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    FreezeSettingsScreen(state, viewModel, onBack, onOpenOomRules)
}

@Composable
fun FreezeSettingsScreen(
    state: FreezeSettingsState,
    vm: FreezeSettingsViewModel,
    onBack: () -> Unit,
    onOpenOomRules: () -> Unit,
) {
    val s = state.settings
    PageScaffold(
        stringResource(R.string.settings_freeze),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
    ) { padding ->
        PageList(padding) {
            if (state.engine == EngineState.STOPPED_UNLICENSED) {
                item(key = "card-1", contentType = "card") {
                    NoticeCard(
                        stringResource(R.string.freeze_engine_unlicensed),
                        tint = AStopTheme.colors.warning,
                    )
                }
            }
            if (state.clamped.isNotEmpty())
                item(key = "card-2", contentType = "card") {
                    ClampedCard(state.clamped, vm::dismissClamped)
                }
            item(key = "card-method", contentType = "card") {
                FreezeMethodCard(s.freezeMethod, state.engineInfo, vm::setFreezeMethod)
            }
            item(key = "card-umms", contentType = "card") {
                UmmsCard(s.ummsMode, state.engineInfo, vm::setUmmsMode)
            }
            item(key = "card-3", contentType = "card") {
                Column {
                    GroupCard(title = stringResource(R.string.freeze_group_engine)) {
                        ChoiceRow(
                            stringResource(R.string.kernel_source),
                            s.kernelSource,
                            listOf(
                                KernelSource.AUTO to stringResource(R.string.kernel_source_auto),
                                KernelSource.EBPF to stringResource(R.string.kernel_source_ebpf),
                                KernelSource.REKERNEL to
                                    stringResource(R.string.kernel_source_rekernel),
                                KernelSource.SYSTEM_HOOK to
                                    stringResource(R.string.kernel_source_hook),
                                KernelSource.OFF to stringResource(R.string.kernel_source_off),
                            ),
                            vm::setKernelSource,
                        )
                        SwitchRow(
                            stringResource(R.string.doze_takeover),
                            s.dozeTakeover,
                            vm::setDozeTakeover,
                            help = stringResource(R.string.doze_takeover_hint),
                        )
                        SwitchRow(
                            stringResource(R.string.system_tuning),
                            s.systemTuning,
                            vm::setSystemTuning,
                            help = stringResource(R.string.system_tuning_hint),
                        )
                        SwitchRow(
                            stringResource(R.string.gms_heartbeat),
                            s.gmsHeartbeatFix,
                            vm::setGmsHeartbeatFix,
                            help = stringResource(R.string.gms_heartbeat_hint),
                        )
                        SwitchRow(
                            stringResource(R.string.auto_daemon_update),
                            s.autoDaemonUpdate,
                            vm::setAutoDaemonUpdate,
                            help = stringResource(R.string.auto_daemon_update_hint),
                        )
                    }
                }
            }
            item(key = "card-4", contentType = "card") {
                GroupCard(title = stringResource(R.string.oom_global)) {
                    ChoiceRow(
                        stringResource(R.string.oom_policy),
                        s.oomPolicy,
                        listOf(
                            OomPolicy.AGGRESSIVE to stringResource(R.string.oom_policy_aggressive),
                            OomPolicy.MODERATE to stringResource(R.string.oom_policy_moderate),
                            OomPolicy.CUSTOM to stringResource(R.string.oom_policy_custom),
                        ),
                        vm::setOomPolicy,
                    )
                    ListRow(
                        stringResource(R.string.oom_rules_edit),
                        help = stringResource(R.string.oom_rules_edit_hint),
                        leadingIcon = AStopIcons.sliders.outline,
                        iconTint = TileColors.Teal,
                        showChevron = true,
                        onClick = onOpenOomRules,
                    )
                }
            }
        }
    }
}

/** 管理器 / UID / 原生；原生按守护进程上报的后端显示名称，不可用时置灰并给出原因。 */
@Composable
private fun FreezeMethodCard(
    method: FreezeMethod,
    info: EngineInfo,
    onSelect: (FreezeMethod) -> Unit,
) {
    val methods = listOf(FreezeMethod.FREEZE_GROUP, FreezeMethod.AOSP_NODE, FreezeMethod.NATIVE)
    val nativeLabel =
        stringResource(
            when {
                !info.nativeAvailable -> R.string.freeze_method_native
                info.nativeBackend == ActualFreezeBackend.MILLET ->
                    R.string.freeze_method_native_millet
                info.nativeBackend == ActualFreezeBackend.HANS -> R.string.freeze_method_native_hans
                else -> R.string.freeze_method_native
            }
        )
    val notes = buildList {
        add(stringResource(R.string.freeze_method_desc))
        if (!info.nativeAvailable)
            add(
                stringResource(
                    if (info.unavailableReason == REASON_UNREPORTED)
                        R.string.freeze_native_not_ready
                    else R.string.freeze_native_unsupported
                )
            )
    }
    GroupCard(
        title = stringResource(R.string.freeze_method_title),
        help = notes.joinToString("\n"),
    ) {
        CardBody {
            SegmentedControl(
                options =
                    listOf(
                        stringResource(R.string.freeze_method_manager),
                        stringResource(R.string.freeze_method_uid),
                        nativeLabel,
                    ),
                selectedIndex = methods.indexOf(method).coerceAtLeast(0),
                onSelect = { onSelect(methods[it]) },
                modifier = Modifier.fillMaxWidth(),
                disabledIndices = if (info.nativeAvailable) emptySet() else setOf(2),
            )
            if (info.transition == EngineInfo.TRANSITION_RESTART_REQUIRED) {
                Spacer(Modifier.height(Spacing.Sm))
                Text(
                    text = stringResource(R.string.freeze_restart_required),
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.warning,
                )
            }
        }
    }
}

/** 探针尚未上报原生能力时守护进程给出的短因。 */
private const val REASON_UNREPORTED = "unreported"

/** UMMS 可控时给出三档单选；Millet 机型（有 UMMS）但不可控时只显示诊断说明；其他机型不显示。 */
@Composable
private fun UmmsCard(mode: UmmsMode, info: EngineInfo, onSelect: (UmmsMode) -> Unit) {
    if (info.ummsLevel < 1) {
        if (info.nativeBackend == ActualFreezeBackend.MILLET) {
            NoticeCard(stringResource(R.string.umms_unavailable))
        }
        return
    }
    GroupCard(title = stringResource(R.string.umms_title)) {
        ChoiceRow(
            stringResource(R.string.umms_mode),
            mode,
            listOf(
                UmmsMode.SYSTEM to stringResource(R.string.umms_mode_system),
                UmmsMode.BALANCED to stringResource(R.string.umms_mode_balanced),
                UmmsMode.RETAIN to stringResource(R.string.umms_mode_retain),
            ),
            onSelect,
            help = stringResource(R.string.umms_mode_hint),
        )
    }
}

@Composable
fun OomRulesRoute(viewModel: OomRulesViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    OomRulesScreen(state, viewModel, onBack)
}

/** 线性 / S 形，最多 32 条，区间不重叠。 */
@Composable
fun OomRulesScreen(state: OomRulesState, vm: OomRulesViewModel, onBack: () -> Unit) {
    PageScaffold(
        stringResource(R.string.oom_rules_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
    ) { padding ->
        PageList(padding) {
            item(key = "card-5", contentType = "card") {
                NoticeCard(stringResource(R.string.oom_rules_note))
            }
            if (state.clamped.isNotEmpty())
                item(key = "card-6", contentType = "card") {
                    ClampedCard(state.clamped, vm::dismissClamped)
                }
            state.error?.let { err ->
                item(key = "error", contentType = "card") {
                    NoticeCard(
                        stringResource(oomErrorRes(err)),
                        icon = AStopIcons.error.outline,
                        tint = AStopTheme.colors.danger,
                    )
                }
            }
            items(state.rules.size, key = { "rule-$it" }, contentType = { "rule" }) { i ->
                RuleCard(i, state.rules[i], vm)
            }
            item(key = "actions", contentType = "card") {
                GroupCard {
                    CardBody {
                        CardActions {
                            SecondaryButton(
                                stringResource(R.string.oom_rule_add),
                                vm::addRule,
                                enabled = state.rules.size < OomRuleValidation.MAX_RULES,
                            )
                            PrimaryButton(
                                stringResource(R.string.action_save),
                                vm::save,
                                enabled = state.dirty && state.error == null,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun oomErrorRes(e: OomRuleError): Int =
    when (e) {
        OomRuleError.TOO_MANY -> R.string.oom_err_too_many
        OomRuleError.SOURCE_RANGE -> R.string.oom_err_source_range
        OomRuleError.TARGET_RANGE -> R.string.oom_err_target_range
        OomRuleError.OVERLAP -> R.string.oom_err_overlap
        OomRuleError.CURVE -> R.string.oom_err_curve
    }

@Composable
private fun RuleCard(index: Int, rule: OomRule, vm: OomRulesViewModel) {
    GroupCard(title = stringResource(R.string.oom_rule_n, index + 1)) {
        SwitchRow(
            stringResource(R.string.oom_rule_enabled),
            rule.enabled,
            { vm.updateRule(index, rule.copy(enabled = it)) },
        )
        IntField(
            rule.srcMin,
            { vm.updateRule(index, rule.copy(srcMin = it)) },
            stringResource(R.string.oom_src_min),
            signed = true,
        )
        IntField(
            rule.srcMax,
            { vm.updateRule(index, rule.copy(srcMax = it)) },
            stringResource(R.string.oom_src_max),
            signed = true,
        )
        CardBody {
            SegmentedControl(
                options =
                    listOf(
                        stringResource(R.string.oom_curve_linear),
                        stringResource(R.string.oom_curve_sigmoid),
                    ),
                selectedIndex = if (rule.curve is OomCurve.Sigmoid) 1 else 0,
                onSelect = { sel ->
                    val (lo, hi) = targets(rule.curve)
                    val curve =
                        if (sel == 0) OomCurve.Linear(lo, hi)
                        else OomCurve.Sigmoid(lo, hi, (rule.srcMin + rule.srcMax) / 2.0, 0.05)
                    vm.updateRule(index, rule.copy(curve = curve))
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        when (val c = rule.curve) {
            is OomCurve.Linear -> {
                IntField(
                    c.targetMin,
                    { vm.updateRule(index, rule.copy(curve = c.copy(targetMin = it))) },
                    stringResource(R.string.oom_target_min),
                    signed = true,
                )
                IntField(
                    c.targetMax,
                    { vm.updateRule(index, rule.copy(curve = c.copy(targetMax = it))) },
                    stringResource(R.string.oom_target_max),
                    signed = true,
                )
            }
            is OomCurve.Sigmoid -> {
                IntField(
                    c.targetMin,
                    { vm.updateRule(index, rule.copy(curve = c.copy(targetMin = it))) },
                    stringResource(R.string.oom_target_min),
                    signed = true,
                )
                IntField(
                    c.targetMax,
                    { vm.updateRule(index, rule.copy(curve = c.copy(targetMax = it))) },
                    stringResource(R.string.oom_target_max),
                    signed = true,
                )
                DoubleField(
                    c.midpoint,
                    { vm.updateRule(index, rule.copy(curve = c.copy(midpoint = it))) },
                    stringResource(R.string.oom_midpoint),
                )
                DoubleField(
                    c.steepness,
                    { vm.updateRule(index, rule.copy(curve = c.copy(steepness = it))) },
                    stringResource(R.string.oom_steepness),
                )
            }
        }
        CardBody {
            CardActions {
                DangerButton(
                    stringResource(R.string.action_delete),
                    { vm.removeRule(index) },
                    compact = true,
                )
            }
        }
    }
}

private fun targets(c: OomCurve): Pair<Int, Int> =
    when (c) {
        is OomCurve.Linear -> c.targetMin to c.targetMax
        is OomCurve.Sigmoid -> c.targetMin to c.targetMax
    }
