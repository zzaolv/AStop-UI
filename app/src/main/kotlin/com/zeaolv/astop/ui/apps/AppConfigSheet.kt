package com.zeaolv.astop.ui.apps

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopBottomSheet
import com.zeaolv.astop.designsystem.components.AStopSwitch
import com.zeaolv.astop.designsystem.components.DangerButton
import com.zeaolv.astop.designsystem.components.InsetPanel
import com.zeaolv.astop.designsystem.components.LoadingState
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.SwitchRow
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.PressIndication
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.sdk.AppConfig
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.FreezeMode
import com.zeaolv.astop.sdk.NetworkWake
import com.zeaolv.astop.sdk.OomSetting
import com.zeaolv.astop.sdk.PolicySource
import com.zeaolv.astop.sdk.ProcessInfo
import com.zeaolv.astop.sdk.ProcessPolicy
import com.zeaolv.astop.sdk.ProcessPolicyKind
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.ChoiceRow
import com.zeaolv.astop.ui.common.ClampedCard
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.SliderRow
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.common.rememberAppLabel

private enum class ConfigSection {
    WAKE,
    FREEZE,
    OOM,
    PROCESS,
}

private const val CRITICAL_DIM_ALPHA = 0.5f

private val SectionBlurRadius = 7.dp

/**
 * 应用配置弹层：完全展开，只显示与当前模式相关的选项，修改即时生效（乐观更新）。
 *
 * - "关键应用"开关：锁定的应用禁用，其余可开可关；
 * - 豁免模式只有 OOM 与子进程策略（豁免应用没有冻结时序）；冻结模式有唤醒 / 冻结行为 / OOM / 子进程，同一时间只展开一个分区；
 * - 关键应用的模式与分区置灰、不可展开。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppConfigSheet(
    key: AppKey,
    onDismiss: () -> Unit,
    onOpenRuntime: (AppKey) -> Unit,
    vm: AppDetailViewModel =
        appViewModel("config-${key.userId}-${key.packageName}") {
            AppDetailViewModel(it.client, it.bus, key, it.appInfo, it.cache)
        },
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmReset by remember { mutableStateOf(false) }

    AStopBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.Lg)
                    .padding(bottom = Spacing.Xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            ConfigHeader(state, vm, onReset = { confirmReset = true })
            val detail = state.detail
            if (detail == null) {
                if (state.loading) LoadingState() else ConfigNotices(state, vm)
            } else {
                ConfigNotices(state, vm)
                ConfigModeControl(state, vm)
                ConfigBody(state, vm)
                ConfigFooter(
                    resetEnabled = !state.readOnly && !detail.config.criticalLocked,
                    onMore = {
                        onOpenRuntime(key)
                        onDismiss()
                    },
                    onReset = { confirmReset = true },
                )
            }
        }
    }
    if (confirmReset) {
        ConfirmDialog(
            title = stringResource(R.string.reset_config_title),
            text = stringResource(R.string.cfg5_reset_text),
            confirmText = stringResource(R.string.action_reset),
            danger = true,
            onConfirm = {
                confirmReset = false
                vm.resetConfig()
            },
            onDismiss = { confirmReset = false },
        )
    }
}

/** 头部；开关下方一行说明：锁定 → "系统核心应用，不能修改"；手动设置过 → "已手动设置"+ 恢复默认；守护进程不认识该应用 → 默认配置说明。 */
@Composable
private fun ConfigHeader(state: AppDetailUiState, vm: AppDetailViewModel, onReset: () -> Unit) {
    val pkg = state.key.packageName
    val label = rememberAppLabel(pkg)
    val config = state.detail?.config
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppIcon(pkg, 48.dp)
        Spacer(Modifier.size(Spacing.Md))
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = AStopTheme.typography.title,
                color = AStopTheme.colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pkg,
                style = AStopTheme.typography.bodySmall,
                color = AStopTheme.colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (config != null) {
            Spacer(Modifier.size(Spacing.Md))
            val switchEnabled = !config.criticalLocked && !state.readOnly
            Column(
                modifier =
                    Modifier.toggleable(
                        value = config.critical,
                        enabled = switchEnabled,
                        role = Role.Switch,
                        onValueChange = vm::setCritical,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
            ) {
                Text(
                    text = stringResource(R.string.cfg5_critical_switch),
                    style = AStopTheme.typography.label,
                    color = AStopTheme.colors.onSurfaceVariant,
                )
                AStopSwitch(
                    checked = config.critical,
                    onCheckedChange = null,
                    enabled = switchEnabled,
                )
            }
        }
    }
    if (config != null) {
        when {
            config.criticalLocked -> HeaderHint(stringResource(R.string.cfg5_critical_locked_hint))
            config.criticalOverride != null ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.cfg5_critical_overridden),
                        style = AStopTheme.typography.bodySmall,
                        color = AStopTheme.colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.action_reset),
                        onClick = onReset,
                        enabled = !state.readOnly,
                        compact = true,
                    )
                }
        }
        if (state.synthetic) HeaderHint(stringResource(R.string.cfg5_synthetic_hint))
    }
}

@Composable
private fun HeaderHint(text: String) {
    Text(
        text = text,
        style = AStopTheme.typography.bodySmall,
        color = AStopTheme.colors.onSurfaceVariant,
    )
}

@Composable
private fun ConfigNotices(state: AppDetailUiState, vm: AppDetailViewModel) {
    if (state.readOnly) {
        NoticeCard(
            stringResource(R.string.detail_read_only_daemon),
            icon = AStopIcons.warning.outline,
            tint = AStopTheme.colors.warning,
        )
    }
    // 锁定的应用没有可关的开关，头部已有说明，不再提示"关闭开关"
    if (state.critical && state.detail?.config?.criticalLocked != true) {
        NoticeCard(stringResource(R.string.cfg5_critical_notice), icon = AStopIcons.lock.outline)
    }
    state.message?.let {
        NoticeCard(
            text = it.text(),
            icon = AStopIcons.warning.outline,
            tint = AStopTheme.colors.warning,
            actionText = stringResource(R.string.action_got_it),
            onAction = vm::messageShown,
        )
    }
    if (state.clamped.isNotEmpty()) ClampedCard(state.clamped, vm::dismissClamped)
}

@Composable
internal fun ConfigModeControl(state: AppDetailUiState, vm: AppDetailViewModel) {
    val config = state.detail?.config ?: return
    SegmentedControl(
        options =
            listOf(stringResource(R.string.mode_freeze), stringResource(R.string.mode_exempt)),
        selectedIndex = if (config.mode == FreezeMode.FREEZE) 0 else 1,
        onSelect = { vm.setMode(if (it == 0) FreezeMode.FREEZE else FreezeMode.EXEMPT) },
        enabled = state.editable,
        modifier = Modifier.fillMaxWidth().alpha(if (state.critical) CRITICAL_DIM_ALPHA else 1f),
    )
}

/** 冻结模式四个分区，豁免模式只有 OOM 与子进程；同一时间只展开一个；关键应用全部置灰。 */
@Composable
private fun ConfigBody(state: AppDetailUiState, vm: AppDetailViewModel) {
    val config = state.detail?.config ?: return
    // 守护进程给出的子进程（运行中、配置过、出现过）：运行中的在前，其余按名称
    val known =
        state.detail
            ?.processes
            .orEmpty()
            .filterNot { it.main }
            .distinctBy { it.name }
            .sortedWith(compareBy<ProcessInfo>({ it.pid == null }, { it.name }))
    // 清单声明但从未出现过的子进程：折叠在"更多进程"下
    val declared =
        state.declaredProcesses
            .filter { name -> known.none { it.name == name } }
            .sorted()
            .map {
                ProcessInfo(
                    name = it,
                    pid = null,
                    main = false,
                    push = false,
                    frozen = false,
                    policy = ProcessPolicy(),
                )
            }
    val editable = state.editable
    val critical = state.critical
    SwitchRow(
        stringResource(R.string.opt_kill_on_task_removed),
        config.killOnTaskRemoved,
        vm::setKillOnTaskRemoved,
        help = stringResource(R.string.opt_kill_on_task_removed_hint),
        // 强保护开启时划卡不会结束应用，此开关不生效
        enabled = editable && !config.strongProtect,
        leadingIcon = AStopIcons.shield.outline,
        iconTint = TileColors.Red,
    )
    SwitchRow(
        stringResource(R.string.opt_strong_protect),
        config.strongProtect,
        vm::setStrongProtect,
        help = stringResource(R.string.opt_strong_protect_hint),
        enabled = editable,
        leadingIcon = AStopIcons.shieldCheck.outline,
        iconTint = TileColors.Blue,
    )
    val sections =
        if (config.mode == FreezeMode.FREEZE) ConfigSection.entries
        else listOf(ConfigSection.OOM, ConfigSection.PROCESS)

    var picked by remember { mutableStateOf<ConfigSection?>(null) }
    var touched by remember { mutableStateOf(false) }
    // 没操作过或上次展开的分区在当前模式下不存在时，展开第一个相关分区；关键应用不展开
    val expanded =
        when {
            critical -> null
            !touched || (picked != null && picked !in sections) -> sections.first()
            else -> picked
        }

    sections.forEach { section ->
        key(section) {
            InsetPanel(
                modifier = Modifier.alpha(if (critical) CRITICAL_DIM_ALPHA else 1f),
                contentPadding = PaddingValues(horizontal = Spacing.Xs, vertical = Spacing.Xs),
            ) {
                ConfigCollapsible(
                    title = stringResource(section.titleRes()),
                    expanded = expanded == section,
                    enabled = !critical,
                    onToggle = {
                        touched = true
                        picked = if (expanded == section) null else section
                    },
                ) {
                    when (section) {
                        ConfigSection.WAKE -> WakeRows(config, state.hasFcm, editable, vm)
                        ConfigSection.FREEZE -> FreezeRows(config, editable, vm)
                        ConfigSection.OOM -> OomRows(config.oom, editable, vm)
                        ConfigSection.PROCESS ->
                            ProcessRows(known, declared, state.key.packageName, editable, vm)
                    }
                }
            }
        }
    }
}

private fun ConfigSection.titleRes(): Int =
    when (this) {
        ConfigSection.WAKE -> R.string.app_cfg_section_wake
        ConfigSection.FREEZE -> R.string.app_cfg_section_freeze
        ConfigSection.OOM -> R.string.detail_oom
        ConfigSection.PROCESS -> R.string.detail_processes
    }

/**
 * 可折叠分区：展开用弹簧 + 淡入，内容由模糊变清晰（Android 12+）；系统"移除动画"时不动画、不模糊。
 *
 * @param enabled 为 false 时标题行置灰、不可点（关键应用）。
 */
@Composable
private fun ConfigCollapsible(
    title: String,
    expanded: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AStopTheme.colors
    val reduced = AStopTheme.motion.reduced
    val rotation by
        animateFloatAsState(
            targetValue = if (expanded) 180f else 0f,
            animationSpec = if (reduced) snap() else spring(stiffness = Spring.StiffnessMediumLow),
            label = "sectionArrow",
        )
    Column {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = Sizes.MinTouch)
                    .clip(Radii.small)
                    .pressable(
                        onClick = onToggle,
                        enabled = enabled,
                        indication = PressIndication.Highlight,
                        shape = Radii.small,
                    )
                    .semantics(mergeDescendants = true) {
                        if (enabled) {
                            if (expanded) {
                                collapse {
                                    onToggle()
                                    true
                                }
                            } else {
                                expand {
                                    onToggle()
                                    true
                                }
                            }
                        }
                    }
                    .padding(horizontal = Spacing.Sm, vertical = Spacing.Xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            Text(
                text = title,
                style = AStopTheme.typography.titleSmall,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = AStopIcons.chevronDown.outline,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconLarge).graphicsLayer { rotationZ = rotation },
            )
        }
        val enter =
            if (reduced) EnterTransition.None
            else expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn()
        val exit =
            if (reduced) ExitTransition.None
            else shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut()
        AnimatedVisibility(visible = expanded, enter = enter, exit = exit) {
            val progress by
                transition.animateFloat(
                    transitionSpec = { spring(stiffness = Spring.StiffnessMediumLow) },
                    label = "sectionBlur",
                ) { state ->
                    if (state == EnterExitState.Visible) 1f else 0f
                }
            val maxBlurPx = with(LocalDensity.current) { SectionBlurRadius.toPx() }
            Column(
                modifier =
                    Modifier.fillMaxWidth().graphicsLayer {
                        // 绘制阶段读取进度；进度到位后不再设置效果
                        val blurPx = maxBlurPx * (1f - progress).coerceIn(0f, 1f)
                        renderEffect =
                            if (
                                !reduced &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                    blurPx > 0.6f
                            ) {
                                BlurEffect(blurPx, blurPx, TileMode.Clamp)
                            } else {
                                null
                            }
                    },
                content = content,
            )
        }
    }
}

/** 推送与通知唤醒仅对带 FCM 组件的应用显示。 */
@Composable
private fun WakeRows(
    config: AppConfig,
    hasFcm: Boolean,
    editable: Boolean,
    vm: AppDetailViewModel,
) {
    ChoiceRow(
        title = stringResource(R.string.opt_network_wake),
        value = config.networkWake,
        options =
            listOf(
                NetworkWake.OFF to stringResource(R.string.network_wake_off),
                NetworkWake.KEEP_PUSH to stringResource(R.string.network_wake_keep_push),
                NetworkWake.FREEZE_ALL to stringResource(R.string.network_wake_freeze_all),
            ),
        onSelect = vm::setNetworkWake,
        enabled = editable,
        leadingIcon = AStopIcons.network.outline,
        iconTint = TileColors.Indigo,
    )
    if (hasFcm) {
        SwitchRow(
            stringResource(R.string.opt_push_wake),
            config.pushWake,
            vm::setPushWake,
            help = stringResource(R.string.opt_push_wake_hint),
            enabled = editable,
            leadingIcon = AStopIcons.bell.outline,
            iconTint = TileColors.Orange,
        )
    }
    SwitchRow(
        stringResource(R.string.opt_interaction_wake),
        config.interactionWake,
        vm::setInteractionWake,
        help = stringResource(R.string.opt_interaction_wake_hint),
        enabled = editable,
        leadingIcon = AStopIcons.bolt.outline,
        iconTint = TileColors.Yellow,
    )
}

/** 开启网络唤醒时隐藏"冻结时断网"：守护进程只在没有保留进程存活时才断网，而全部进程冻结后断网会让网络唤醒收不到数据。 */
@Composable
private fun FreezeRows(
    config: AppConfig,
    editable: Boolean,
    vm: AppDetailViewModel,
) {
    SwitchRow(
        stringResource(R.string.opt_activity_exempt),
        config.activityExempt,
        vm::setActivityExempt,
        help = stringResource(R.string.opt_activity_exempt_hint),
        enabled = editable,
        leadingIcon = AStopIcons.shield.outline,
        iconTint = TileColors.Green,
    )
    SwitchRow(
        stringResource(R.string.opt_lenient_foreground),
        config.lenientForeground,
        vm::setLenientForeground,
        help = stringResource(R.string.opt_lenient_foreground_hint),
        enabled = editable,
        leadingIcon = AStopIcons.eye.outline,
        iconTint = TileColors.Teal,
    )
    if (config.networkWake == NetworkWake.OFF) {
        SwitchRow(
            stringResource(R.string.opt_cut_network),
            config.cutNetworkWhenFrozen,
            vm::setCutNetworkWhenFrozen,
            enabled = editable,
            leadingIcon = AStopIcons.wifi.outline,
            iconTint = TileColors.Sky,
        )
    }
}

/** 分数滑块只在自定义时出现。 */
@Composable
private fun OomRows(oom: OomSetting, editable: Boolean, vm: AppDetailViewModel) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.Lg, vertical = Spacing.Sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        SegmentedControl(
            options =
                listOf(
                    stringResource(R.string.oom_follow_global),
                    stringResource(R.string.oom_custom),
                ),
            selectedIndex = if (oom is OomSetting.Custom) 1 else 0,
            onSelect = {
                vm.setOom(
                    if (it == 0) OomSetting.FollowGlobal
                    else OomSetting.Custom((oom as? OomSetting.Custom)?.score ?: DEFAULT_OOM_SCORE)
                )
            },
            enabled = editable,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (oom is OomSetting.Custom) {
        var draft by remember(oom.score) { mutableIntStateOf(oom.score) }
        SliderRow(
            title = stringResource(R.string.oom_score),
            value = oom.score.toFloat(),
            range = -1000f..1000f,
            valueLabel = draft.toString(),
            onDraft = { draft = it.toInt() },
            onCommit = {
                draft = oom.score
                vm.setOom(OomSetting.Custom(it.toInt()))
            },
            enabled = editable,
            help = stringResource(R.string.oom_hint),
        )
    }
}

private const val DEFAULT_OOM_SCORE = 800

/** 出现过的进程始终列出；只在清单里声明、从未出现过的折叠在"更多进程（N）"下。 */
@Composable
private fun ProcessRows(
    known: List<ProcessInfo>,
    declared: List<ProcessInfo>,
    packageName: String,
    editable: Boolean,
    vm: AppDetailViewModel,
) {
    if (known.isEmpty() && declared.isEmpty()) {
        EmptyHint(stringResource(R.string.detail_no_processes))
        return
    }
    var showDeclared by remember { mutableStateOf(false) }
    known.forEach { key(it.name) { ProcessPolicyRow(it, packageName, editable, vm) } }
    if (declared.isNotEmpty()) {
        TextButton(
            text =
                if (showDeclared) stringResource(R.string.app_cfg_process_less)
                else stringResource(R.string.app_cfg_process_more, declared.size),
            onClick = { showDeclared = !showDeclared },
            modifier = Modifier.padding(horizontal = Spacing.Sm),
        )
        if (showDeclared) {
            declared.forEach { key(it.name) { ProcessPolicyRow(it, packageName, editable, vm) } }
        }
    }
}

@Composable
private fun ProcessPolicyRow(
    p: ProcessInfo,
    packageName: String,
    editable: Boolean,
    vm: AppDetailViewModel,
) {
    val linked =
        p.policy.source == PolicySource.NETWORK_WAKE_LINK &&
            p.policy.kind != ProcessPolicyKind.DEFAULT
    val pid = p.pid
    val subtitle =
        listOfNotNull(
                if (pid != null) stringResource(R.string.process_running, pid)
                else stringResource(R.string.process_stopped),
                if (p.frozen) stringResource(R.string.status_frozen) else null,
                if (linked) stringResource(R.string.app_cfg_policy_link) else null,
            )
            .joinToString(" · ")
    // 与运行页进程卡片一致：同包前缀的进程只显示后缀
    val title =
        if (p.name.startsWith(packageName)) {
            p.name.removePrefix(packageName).trimStart(':').ifEmpty { p.name }
        } else {
            p.name
        }
    ChoiceRow(
        title = title,
        subtitle = subtitle,
        value = p.policy.kind,
        options =
            listOf(
                ProcessPolicyKind.DEFAULT to stringResource(R.string.policy_default),
                ProcessPolicyKind.KEEP to stringResource(R.string.policy_keep),
                ProcessPolicyKind.KILL to stringResource(R.string.policy_kill),
            ),
        onSelect = { vm.setProcessPolicy(p.name, it) },
        enabled = editable,
        leadingIcon = AStopIcons.process.outline,
        iconTint = TileColors.Purple,
    )
}

/** 恢复默认的二次确认由调用方处理。 */
@Composable
private fun ConfigFooter(resetEnabled: Boolean, onMore: () -> Unit, onReset: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Md)) {
        SecondaryButton(
            text = stringResource(R.string.app_cfg_more_details),
            onClick = onMore,
            modifier = Modifier.weight(1f),
        )
        DangerButton(
            text = stringResource(R.string.action_reset),
            onClick = onReset,
            modifier = Modifier.weight(1f),
            enabled = resetEnabled,
        )
    }
}
