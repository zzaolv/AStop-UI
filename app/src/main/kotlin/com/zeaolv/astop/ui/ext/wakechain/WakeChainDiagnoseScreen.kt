package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.sdk.WakeDiagnosis
import com.zeaolv.astop.sdk.WakeRule
import com.zeaolv.astop.sdk.WakeStep
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.InfoRow
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.formatDuration
import java.time.Duration

@Composable
internal fun WakeChainDiagnoseRoute(vm: WakeDiagnoseViewModel, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    WakeChainDiagnoseScreen(state, onBack, vm::load, vm::messageShown)
}

@Composable
internal fun WakeChainDiagnoseScreen(
    state: WakeDiagnoseState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onMessageDismiss: () -> Unit,
) {
    PageScaffold(
        title = stringResource(R.string.ext_wakechain_diagnose_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
    ) { padding ->
        PageList(padding) {
            if (state.loading && state.diagnosis == null) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
            }
            if (state.notFound) {
                item(key = "not_found", contentType = "card") {
                    EmptyHint(stringResource(R.string.ext_wakechain_diagnose_gone))
                }
            }
            if (state.unavailable) {
                item(key = "unavailable", contentType = "card") { WakeUnavailableNotice(onRetry) }
            }
            val d = state.diagnosis
            if (d != null) {
                item(key = "result", contentType = "card") { ResultCard(d) }
                if (d.differsFromRecord) {
                    item(key = "differs", contentType = "card") {
                        NoticeCard(
                            text = stringResource(R.string.ext_wakechain_diagnose_differs),
                            icon = AStopIcons.info.outline,
                        )
                    }
                }
                item(key = "steps", contentType = "card") {
                    GroupCard(title = stringResource(R.string.ext_wakechain_diagnose_steps)) {
                        val shown = d.steps.filter { wakeStepRes(it.step) != null }
                        shown.forEach { StepRow(it, d.blocked) }
                    }
                }
                d.rule?.let { rule -> item(key = "rule", contentType = "card") { RuleCard(rule) } }
                d.targetState?.let { s ->
                    item(key = "state", contentType = "card") {
                        GroupCard {
                            InfoRow(
                                stringResource(R.string.ext_wakechain_diagnose_target_state),
                                stringResource(wakeTargetStateRes(s)),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 总结果：一句话，图标与文字同时出现（不只靠颜色）。 */
@Composable
private fun ResultCard(d: WakeDiagnosis) {
    val colors = AStopTheme.colors
    NoticeCard(
        text =
            stringResource(
                if (d.blocked) R.string.ext_wakechain_diagnose_blocked
                else R.string.ext_wakechain_diagnose_allowed,
                stringResource(wakeResultRes(d.reasonCode, d.blocked)),
            ),
        icon = if (d.blocked) AStopIcons.ban.outline else AStopIcons.checkCircle.outline,
        tint = if (d.blocked) colors.danger else colors.success,
    )
}

/** 没有命中为"通过"，命中并作出判定的一步给出结果。 */
@Composable
private fun StepRow(step: WakeStep, blocked: Boolean) {
    val titleRes = wakeStepRes(step.step) ?: return
    val status =
        when {
            step.decisive ->
                stringResource(
                    if (blocked) R.string.ext_wakechain_step_decided_block
                    else R.string.ext_wakechain_step_decided_allow
                )
            step.matched -> stringResource(R.string.ext_wakechain_step_matched)
            else -> stringResource(R.string.ext_wakechain_step_passed)
        }
    val extra = stepDetail(step)
    ListRow(
        title = stringResource(titleRes),
        subtitle =
            if (extra == null) status
            else stringResource(R.string.ext_wakechain_step_sub, status, extra),
        leadingIcon =
            when {
                !step.decisive -> AStopIcons.check.outline
                blocked -> AStopIcons.ban.outline
                else -> AStopIcons.checkCircle.outline
            },
    )
}

/** 步骤附带信息里对用户有意义的部分：目标状态、时间窗口。 */
@Composable
private fun stepDetail(step: WakeStep): String? {
    val parts = ArrayList<String>()
    step.args["target_state"]?.toIntOrNull()?.let { code ->
        // 探针的目标状态编码：0 未运行、1 后台运行、2 前台、3 已冻结
        val res =
            when (code) {
                0 -> R.string.ext_wakechain_state_not_running
                1 -> R.string.ext_wakechain_state_background
                2 -> R.string.ext_wakechain_state_foreground
                3 -> R.string.ext_wakechain_state_frozen
                else -> null
            }
        if (res != null && step.step == "rule_match") parts += stringResource(res)
    }
    step.args["window_ms"]?.toLongOrNull()?.let { ms ->
        parts += formatDuration(LocalContext.current, Duration.ofMillis(ms))
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
private fun RuleCard(rule: WakeRule) {
    val any = stringResource(R.string.ext_wakechain_any_app)
    GroupCard(title = stringResource(R.string.ext_wakechain_diagnose_rule)) {
        ListRow(
            title =
                stringResource(
                    R.string.ext_wakechain_rule_title,
                    wakePackageText(rule.caller, rule.callerUser, any),
                    wakePackageText(rule.target, rule.targetUser, any),
                ),
            subtitle =
                stringResource(
                    R.string.ext_wakechain_rule_sub,
                    stringResource(wakeComponentRes(rule.component)),
                    stringResource(
                        if (rule.block) R.string.ext_wakechain_effect_deny
                        else R.string.ext_wakechain_effect_allow
                    ),
                ),
        )
    }
}
