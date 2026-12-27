package com.zeaolv.astop.ui.ext.wakechain

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopIconButton
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.ChipGroup
import com.zeaolv.astop.designsystem.components.FilterChip
import com.zeaolv.astop.designsystem.components.GlassDropdownMenu
import com.zeaolv.astop.designsystem.components.GlassDropdownMenuItem
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.SearchField
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.SwitchRow
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.morph.liquidMorphAnchor
import com.zeaolv.astop.designsystem.morph.rememberLiquidMorphAnchor
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.WakeMode
import com.zeaolv.astop.sdk.WakeStatus
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import java.text.NumberFormat

@Composable
internal fun WakeChainHomeRoute(
    vm: WakeChainHomeViewModel,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    // 进入（与转场并行）及从子页面返回时按新鲜窗口重读
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.reload() }
    WakeChainHomeScreen(
        state = state,
        onBack = onBack,
        onOpen = onOpen,
        onQueryChange = vm::setQuery,
        onFilterChange = vm::setFilter,
        onSetEnabled = vm::setEnabled,
        onRefresh = vm::refresh,
        onMessageDismiss = vm::messageShown,
    )
}

@Composable
internal fun WakeChainHomeScreen(
    state: WakeChainHomeState,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onQueryChange: (String) -> Unit,
    onFilterChange: (WakeAppFilter) -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onMessageDismiss: () -> Unit,
) {
    PageScaffold(
        title = stringResource(R.string.ext_wakechain_home_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
        actions = {
            AStopIconButton(
                icon = AStopIcons.refresh.outline,
                contentDescription = stringResource(R.string.action_refresh),
                onClick = onRefresh,
            )
            EntryMenu(onOpen)
        },
    ) { padding ->
        PageList(padding) {
            if (state.loading && state.status == null) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
            }
            if (state.unavailable) {
                item(key = "unavailable", contentType = "card") { WakeUnavailableNotice(onRefresh) }
            }
            val status = state.status
            if (status != null) {
                item(key = "master", contentType = "card") {
                    MasterCard(
                        status = status,
                        todayBlocked = state.today?.blocked ?: 0L,
                        busy = state.busy,
                        onSetEnabled = onSetEnabled,
                        onOpenToday = { onOpen(WakeChainRoutes.TODAY) },
                    )
                }
                if (status.hooksIncomplete) {
                    item(key = "hooks", contentType = "card") {
                        NoticeCard(
                            text = stringResource(R.string.ext_wakechain_hooks_partial),
                            icon = AStopIcons.warning.outline,
                            tint = AStopTheme.colors.warning,
                        )
                    }
                }
                if (status.writeFailures > 0) {
                    item(key = "write-failures", contentType = "card") {
                        NoticeCard(
                            text =
                                stringResource(
                                    R.string.ext_wakechain_write_failures,
                                    wakeCount(status.writeFailures),
                                ),
                            icon = AStopIcons.warning.outline,
                            tint = AStopTheme.colors.danger,
                        )
                    }
                }
                val bypassed = state.today?.bypassed ?: 0L
                if (bypassed > 0) {
                    item(key = "bypass", contentType = "card") {
                        NoticeCard(
                            text =
                                stringResource(
                                    R.string.ext_wakechain_bypass_notice,
                                    wakeCount(bypassed),
                                ),
                            icon = AStopIcons.warning.outline,
                            tint = AStopTheme.colors.warning,
                            actionText = stringResource(R.string.ext_wakechain_open_events),
                            onAction = { onOpen(WakeChainRoutes.EVENTS) },
                        )
                    }
                }
                item(key = "filters", contentType = "filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                        SearchField(
                            query = state.query,
                            onQueryChange = onQueryChange,
                            placeholder = stringResource(R.string.ext_wakechain_search_apps),
                            onClear = { onQueryChange("") },
                            clearContentDescription = stringResource(R.string.action_clear),
                        )
                        ChipGroup {
                            WakeAppFilter.entries.forEach { f ->
                                FilterChip(
                                    text = stringResource(filterRes(f)),
                                    selected = state.filter == f,
                                    onClick = { onFilterChange(f) },
                                )
                            }
                        }
                    }
                }
                if (!state.loading && state.apps.isEmpty()) {
                    item(key = "empty", contentType = "card") {
                        EmptyHint(stringResource(R.string.ext_wakechain_apps_empty))
                    }
                }
                items(
                    state.apps,
                    key = { "${it.key.userId}:${it.key.packageName}" },
                    contentType = { "app" },
                ) { app ->
                    GroupCard { AppRow(app) { onOpen(WakeChainRoutes.app(app.key)) } }
                }
            }
        }
    }
}

@StringRes
private fun filterRes(f: WakeAppFilter): Int =
    when (f) {
        WakeAppFilter.ALL -> R.string.ext_wakechain_filter_all
        WakeAppFilter.ALLOW -> R.string.ext_wakechain_mode_allow
        WakeAppFilter.RESTRICT -> R.string.ext_wakechain_mode_restrict
        WakeAppFilter.STRICT -> R.string.ext_wakechain_mode_strict
        WakeAppFilter.CUSTOM -> R.string.ext_wakechain_filter_custom
    }

private val ENTRY_MENU_ITEMS =
    listOf(
        WakeChainRoutes.MODES to R.string.ext_wakechain_modes_title,
        WakeChainRoutes.RULES to R.string.ext_wakechain_rules_title,
        WakeChainRoutes.EVENTS to R.string.ext_wakechain_events_title,
        WakeChainRoutes.SETTINGS to R.string.ext_wakechain_settings_title,
    )

/** 右上角菜单：子页面入口。 */
@Composable
private fun RowScope.EntryMenu(onOpen: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val anchor = rememberLiquidMorphAnchor()
    Box {
        AStopIconButton(
            icon = AStopIcons.more.outline,
            contentDescription = stringResource(R.string.ext_wakechain_menu_more),
            onClick = { open = true },
            modifier = Modifier.liquidMorphAnchor(anchor, isCircular = true),
        )
        GlassDropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            anchor = anchor,
        ) {
            ENTRY_MENU_ITEMS.forEach { (route, title) ->
                GlassDropdownMenuItem(
                    text = stringResource(title),
                    onClick = {
                        open = false
                        onOpen(route)
                    },
                )
            }
        }
    }
}

/** 总开关卡：开关、运行状态、规则数与今日拦截数，右侧"历史"进今日记录。 */
@Composable
private fun MasterCard(
    status: WakeStatus,
    todayBlocked: Long,
    busy: Boolean,
    onSetEnabled: (Boolean) -> Unit,
    onOpenToday: () -> Unit,
) {
    GroupCard {
        SwitchRow(
            title = stringResource(R.string.ext_wakechain_master_title),
            subtitle = stringResource(runStateRes(status)),
            checked = status.enabled,
            onCheckedChange = onSetEnabled,
            enabled = !busy,
            leadingIcon = AStopIcons.shield.outline,
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.Lg, vertical = Spacing.Xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Stat(
                wakeCount(status.customRules.toLong()),
                stringResource(R.string.ext_wakechain_stat_rules),
            )
            Spacer(Modifier.width(Spacing.Xl))
            Stat(wakeCount(todayBlocked), stringResource(R.string.ext_wakechain_stat_today_blocked))
            Spacer(Modifier.weight(1f))
            SecondaryButton(
                text = stringResource(R.string.ext_wakechain_history),
                onClick = onOpenToday,
                icon = AStopIcons.history.outline,
                compact = true,
            )
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column {
        Text(
            text = value,
            style = AStopTheme.typography.title,
            color = AStopTheme.colors.onSurface,
        )
        Text(
            text = label,
            style = AStopTheme.typography.bodySmall,
            color = AStopTheme.colors.onSurfaceVariant,
        )
    }
}

/** 运行状态：一句结果。 */
@StringRes
private fun runStateRes(status: WakeStatus): Int =
    when (status.runState()) {
        WakeRunState.RUNNING ->
            if (status.syncPending) R.string.ext_wakechain_state_syncing
            else R.string.ext_wakechain_run_running
        WakeRunState.DISABLED -> R.string.ext_wakechain_run_disabled
        WakeRunState.SAFE_MODE -> R.string.ext_wakechain_run_safe_mode
        WakeRunState.PROBE_OFFLINE -> R.string.ext_wakechain_run_offline
        WakeRunState.SYNCING -> R.string.ext_wakechain_state_syncing
    }

/** 应用行：右侧为自定义规则数与模式徽标；点按进单应用页。 */
@Composable
private fun AppRow(app: WakeHomeApp, onClick: () -> Unit) {
    ListRow(
        title = app.label,
        subtitle = app.key.packageName,
        leading = { AppIcon(app.key, 40.dp) },
        trailing = {
            if (app.key.userId != 0) {
                StatusBadge(
                    text = stringResource(R.string.apps_user_badge, app.key.userId),
                    color = AStopTheme.colors.onSurfaceVariant,
                    size = BadgeSize.Small,
                )
                Spacer(Modifier.width(Spacing.Xs))
            }
            if (app.ruleCount > 0) {
                StatusBadge(
                    text = stringResource(R.string.ext_wakechain_rule_count_badge, app.ruleCount),
                    color = AStopTheme.colors.info,
                    size = BadgeSize.Small,
                )
                Spacer(Modifier.width(Spacing.Xs))
            }
            ModeBadge(app.mode)
        },
        showChevron = true,
        onClick = onClick,
    )
}

/** 允许绿 / 限制黄 / 严格红。 */
@Composable
internal fun ModeBadge(mode: WakeMode) {
    val colors = AStopTheme.colors
    StatusBadge(
        text = stringResource(wakeModeRes(mode)),
        color =
            when (mode) {
                WakeMode.ALLOW -> colors.success
                WakeMode.RESTRICT -> colors.warning
                WakeMode.STRICT -> colors.danger
            },
    )
}

internal fun wakeCount(n: Long): String = NumberFormat.getIntegerInstance().format(n)
