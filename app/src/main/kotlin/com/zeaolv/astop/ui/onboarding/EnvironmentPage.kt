package com.zeaolv.astop.ui.onboarding

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.StatusDot
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.SetupState
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.setup.FailureCard
import com.zeaolv.astop.ui.setup.SetupActionHandler
import com.zeaolv.astop.ui.setup.SetupPageContent
import com.zeaolv.astop.ui.setup.SetupPages
import com.zeaolv.astop.ui.setup.SetupUiState
import com.zeaolv.astop.ui.setup.heroTint

@StringRes
private fun stepTitle(step: EnvStep): Int =
    when (step) {
        EnvStep.Root -> R.string.onboarding_env_root
        EnvStep.Module -> R.string.onboarding_env_module
        EnvStep.Daemon -> R.string.onboarding_env_daemon
        EnvStep.LsPosed -> R.string.onboarding_env_lsposed
        EnvStep.Scope -> R.string.onboarding_env_scope
        EnvStep.Probe -> R.string.onboarding_env_probe
    }

/** 第 5 页"环境就绪"：由 [SetupState] 推出的检查清单；阻塞行展开显示说明与操作按钮，失败原因卡在清单下方，就绪或只差重启时底部给提示。 */
@Composable
internal fun EnvironmentPage(state: SetupUiState, handler: SetupActionHandler) {
    val rows = OnboardingRules.rows(state.setup)
    val page = SetupPages.of(state.setup)
    val next = OnboardingRules.envNext(state.setup)
    PageColumn {
        PageHeading(
            stringResource(R.string.onboarding_env_title),
            stringResource(R.string.onboarding_env_intro),
        )
        AStopCard(
            Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = Spacing.Lg, vertical = Spacing.Sm),
        ) {
            rows.forEach { row ->
                val blocking = row.status == EnvStatus.Working || row.status == EnvStatus.Problem
                DiagnosticRow(
                    row = row,
                    subtitle = rowSubtitle(row, state.setup),
                    tint =
                        when (row.status) {
                            EnvStatus.Done -> AStopTheme.colors.success
                            EnvStatus.Working -> AStopTheme.colors.info
                            EnvStatus.Problem -> heroTint(state.setup)
                            EnvStatus.Pending -> AStopTheme.colors.onSurfaceVariant
                        },
                )
                AnimatedVisibility(visible = blocking && page != null) {
                    if (page != null) {
                        SetupPageContent(
                            state,
                            page,
                            handler,
                            Modifier.padding(start = 36.dp, bottom = Spacing.Sm),
                            compact = true,
                        )
                    }
                }
            }
        }
        state.failure?.let { FailureCard(it, handler::copy) }
        when (next) {
            EnvNext.Ready ->
                NoticeCard(
                    stringResource(
                        if (state.setup == SetupState.DEGRADED) R.string.onboarding_env_degraded
                        else R.string.onboarding_env_ready
                    ),
                    icon = AStopIcons.checkCircle.outline,
                    tint = AStopTheme.colors.success,
                )
            EnvNext.Later ->
                NoticeCard(
                    stringResource(R.string.onboarding_env_later_hint),
                    icon = AStopIcons.power.outline,
                )
            EnvNext.Blocked ->
                Text(
                    stringResource(R.string.onboarding_env_blocked_hint),
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                )
        }
    }
}

@Composable
private fun rowSubtitle(row: EnvRow, setup: SetupState): String =
    when (row.status) {
        EnvStatus.Done -> stringResource(R.string.onboarding_env_row_done)
        EnvStatus.Pending -> stringResource(R.string.onboarding_env_row_pending)
        EnvStatus.Working,
        EnvStatus.Problem ->
            if (setup == SetupState.CONNECTING) stringResource(R.string.onboarding_env_connecting)
            else SetupPages.of(setup)?.let { stringResource(it.title) }.orEmpty()
    }

/** 清单行：状态图标 + 标题 + 一句说明。 */
@Composable
private fun DiagnosticRow(row: EnvRow, subtitle: String, tint: Color) {
    val reduced = AStopTheme.motion.reduced
    val description =
        stringResource(
            when (row.status) {
                EnvStatus.Done -> R.string.onboarding_env_state_done
                EnvStatus.Working -> R.string.onboarding_env_state_working
                EnvStatus.Problem -> R.string.onboarding_env_state_problem
                EnvStatus.Pending -> R.string.onboarding_env_state_pending
            }
        )
    Row(
        Modifier.fillMaxWidth().padding(vertical = Spacing.Sm).semantics(
            mergeDescendants = true
        ) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when (row.status) {
                EnvStatus.Done ->
                    Icon(
                        AStopIcons.checkCircle.outline,
                        description,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                EnvStatus.Working ->
                    if (reduced) {
                        Icon(
                            AStopIcons.clock.outline,
                            description,
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = tint,
                            strokeWidth = 2.dp,
                        )
                    }
                EnvStatus.Problem ->
                    Icon(
                        AStopIcons.warning.outline,
                        description,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                EnvStatus.Pending -> StatusDot(tint.copy(alpha = 0.35f), size = 10.dp)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(stepTitle(row.step)),
                style = AStopTheme.typography.titleSmall,
                color =
                    if (row.status == EnvStatus.Pending) AStopTheme.colors.onSurfaceVariant
                    else AStopTheme.colors.onSurface,
            )
            Text(
                subtitle,
                style = AStopTheme.typography.bodySmall,
                color = AStopTheme.colors.onSurfaceVariant,
            )
        }
    }
}
