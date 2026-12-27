package com.zeaolv.astop.ui.apps

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AppStatusKind
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.StatusDot
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Motion
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.AmsProcessState
import com.zeaolv.astop.sdk.PolicySource
import com.zeaolv.astop.sdk.ProcessInfo
import com.zeaolv.astop.sdk.ProcessPolicyKind
import com.zeaolv.astop.sdk.ProcessSample
import com.zeaolv.astop.sdk.ProcessServices
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.ext.process.AdjScale
import com.zeaolv.astop.ui.ext.process.ProcessRoutes
import com.zeaolv.astop.ui.ext.process.ServiceRow
import com.zeaolv.astop.ui.ext.process.adjValues
import com.zeaolv.astop.ui.ext.process.formatCpu
import com.zeaolv.astop.ui.ext.process.memoryKb
import com.zeaolv.astop.ui.ext.process.rememberKb

/** CPU 占用超过此值时数字标红。 */
private const val CPU_HOT_PERCENT = 50f

/** 「进程与服务」里的一个进程：名称、PID、内存、CPU、回收优先级、运行 / 冻结、应用侧状态；展开后读取服务列表。 */
@Composable
internal fun ProcessServiceCard(
    p: ProcessInfo,
    packageName: String,
    sample: ProcessSample?,
    ams: AmsProcessState?,
    services: ProcessServices?,
    servicesLoading: Boolean,
    servicesFailed: Boolean,
    extRunning: Boolean,
    onExpand: (Int) -> Unit,
    onOpen: (String) -> Unit,
    motion: Motion,
    modifier: Modifier = Modifier,
) {
    val colors = AStopTheme.colors
    val pid = p.pid
    val expandable = extRunning && pid != null
    var expanded by rememberSaveable(p.name, pid) { mutableStateOf(false) }
    val rotation by
        animateFloatAsState(
            targetValue = if (expanded) 180f else 0f,
            animationSpec = motion.springDefault(),
            label = "processArrow",
        )
    val title =
        when {
            p.main || p.name == packageName -> stringResource(R.string.rt5_main_process)
            p.name.startsWith(packageName) -> p.name.removePrefix(packageName).trimStart(':')
            else -> p.name
        }
    val frozen = sample?.frozen ?: p.frozen
    val dot =
        when {
            pid == null -> colors.outline
            frozen -> colors.info
            else -> colors.success
        }
    val expandLabel = stringResource(if (expanded) R.string.rt5_collapse else R.string.rt5_expand)

    AStopCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = Spacing.Lg, vertical = Spacing.Md),
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .then(
                        if (expandable) {
                            Modifier.pressable(
                                    onClick = {
                                        expanded = !expanded
                                        if (expanded && pid != null) onExpand(pid)
                                    }
                                )
                                .semantics {
                                    role = Role.Button
                                    stateDescription = expandLabel
                                }
                        } else {
                            Modifier
                        }
                    ),
            verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(dot)
                Spacer(Modifier.size(Spacing.Sm))
                Text(
                    text = title,
                    style = AStopTheme.typography.titleSmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (p.push) {
                    StatusBadge(
                        text = stringResource(R.string.rt5_role_push),
                        color = colors.primary,
                        size = BadgeSize.Small,
                    )
                    Spacer(Modifier.size(Spacing.Xs))
                }
                when {
                    pid == null ->
                        StatusBadge(
                            stringResource(R.string.process_stopped),
                            AppStatusKind.NotRunning,
                            size = BadgeSize.Small,
                        )
                    frozen ->
                        StatusBadge(
                            text = stringResource(R.string.status_frozen),
                            color = colors.info,
                            icon = AStopIcons.frozen.outline,
                            size = BadgeSize.Small,
                        )
                    else ->
                        StatusBadge(
                            stringResource(R.string.runtime_process_running),
                            AppStatusKind.Foreground,
                            size = BadgeSize.Small,
                        )
                }
                if (expandable) {
                    Spacer(Modifier.size(Spacing.Xs))
                    Icon(
                        imageVector = AStopIcons.chevronDown.outline,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier =
                            Modifier.size(Sizes.IconMedium).graphicsLayer { rotationZ = rotation },
                    )
                }
            }
            Text(
                text = p.name,
                style = AStopTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ProcessMetricsLine(pid, sample)
            AmsLine(ams, extRunning)
            if (pid != null) {
                adjValues(ams?.curAdj, sample?.oomScoreAdj)?.let { AdjScale(it) }
            }
        }

        AnimatedVisibility(
            visible = expanded && expandable,
            enter =
                if (motion.reduced) EnterTransition.None
                else expandVertically(motion.springDefault()) + fadeIn(motion.normal()),
            exit =
                if (motion.reduced) ExitTransition.None
                else shrinkVertically(motion.springDefault()) + fadeOut(motion.fast()),
        ) {
            Column(
                modifier = Modifier.padding(top = Spacing.Md),
                verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                Text(
                    stringResource(R.string.ext_process_services_title),
                    style = AStopTheme.typography.label,
                    color = colors.onSurfaceVariant,
                )
                when {
                    servicesLoading && services == null -> LoadingBox()
                    servicesFailed || (services != null && !services.amsAvailable) ->
                        Hint(stringResource(R.string.ext_process_services_unavailable))
                    services != null -> {
                        if (services.services.isEmpty()) {
                            Hint(stringResource(R.string.ext_process_services_empty))
                        } else {
                            services.services.forEach { ServiceRow(it) }
                        }
                        if (services.truncated) {
                            Hint(stringResource(R.string.ext_process_services_truncated))
                        }
                    }
                }
                Hint(policyText(p))
                if (pid != null && sample != null) {
                    ListRow(
                        title = stringResource(R.string.runtime_process_detail),
                        showChevron = true,
                        onClick = { onOpen(ProcessRoutes.detail(pid)) },
                    )
                }
            }
        }
    }
}

/** PID · PSS / RSS · CPU（超过 50% 标红）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProcessMetricsLine(pid: Int?, sample: ProcessSample?) {
    val colors = AStopTheme.colors
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Metric("PID", pid?.toString() ?: "–")
        if (sample != null) {
            Metric(
                stringResource(R.string.runtime_process_mem),
                rememberKb(sample.memoryKb()) + " / " + rememberKb(sample.rssKb),
            )
            Metric(
                stringResource(R.string.ext_process_field_cpu),
                formatCpu(sample.cpuPercent),
                valueColor = if (sample.cpuPercent > CPU_HOT_PERCENT) colors.danger else null,
            )
        }
    }
}

@Composable
private fun Metric(label: String, value: String, valueColor: Color? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "$label ",
            style = AStopTheme.typography.bodySmall,
            color = AStopTheme.colors.onSurfaceVariant,
        )
        Text(
            text = value,
            style = AStopTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = valueColor ?: AStopTheme.colors.onSurface,
        )
    }
}

/** 应用侧状态：前台服务、前台界面、缓存。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AmsLine(ams: AmsProcessState?, extRunning: Boolean) {
    if (!extRunning || ams == null) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (ams.hasForegroundService) {
            StatusBadge(
                stringResource(R.string.ext_process_ams_foreground_service),
                AppStatusKind.BackgroundRunning,
                size = BadgeSize.Small,
            )
        }
        if (ams.hasForegroundActivities) {
            StatusBadge(
                stringResource(R.string.ext_process_ams_foreground_activity),
                AppStatusKind.Foreground,
                size = BadgeSize.Small,
            )
        }
        if (ams.cached) {
            StatusBadge(
                stringResource(R.string.ext_process_ams_cached),
                AppStatusKind.NotRunning,
                size = BadgeSize.Small,
            )
        }
    }
}

@Composable
private fun policyText(p: ProcessInfo): String {
    val linked =
        p.policy.source == PolicySource.NETWORK_WAKE_LINK &&
            p.policy.kind != ProcessPolicyKind.DEFAULT
    val kind =
        stringResource(
            when (p.policy.kind) {
                ProcessPolicyKind.DEFAULT -> R.string.policy_default
                ProcessPolicyKind.KEEP -> R.string.policy_keep
                ProcessPolicyKind.KILL -> R.string.policy_kill
            }
        )
    val value = if (linked) kind + " · " + stringResource(R.string.app_cfg_policy_link) else kind
    return stringResource(R.string.runtime_process_policy_line, value)
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        style = AStopTheme.typography.bodySmall,
        color = AStopTheme.colors.onSurfaceVariant,
    )
}
