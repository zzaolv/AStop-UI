package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopDialog
import com.zeaolv.astop.designsystem.components.AStopIconButton
import com.zeaolv.astop.designsystem.components.DangerButton
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.WakeComponent
import com.zeaolv.astop.sdk.WakeEffect
import com.zeaolv.astop.sdk.WakeEvent
import com.zeaolv.astop.sdk.WakeFromEventScope
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.ChoiceRow
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.TextField
import com.zeaolv.astop.ui.common.rememberAppLabel
import com.zeaolv.astop.ui.common.rememberDateTime

@Composable
internal fun WakeChainEventsRoute(
    vm: WakeEventsViewModel,
    onBack: () -> Unit,
    onDiagnose: (String) -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    WakeChainEventsScreen(
        state = state,
        onBack = onBack,
        onQueryChange = vm::setQuery,
        onClearTarget = vm::clearTarget,
        onFilterChange = vm::setFilter,
        onComponentChange = vm::setComponent,
        onLoadMore = vm::loadMore,
        onRefresh = vm::refresh,
        onClear = vm::clear,
        onCreateRule = vm::createRule,
        onDiagnose = onDiagnose,
        onUndo = vm::undo,
        onMessageDismiss = vm::messageShown,
    )
}

@Composable
internal fun WakeChainEventsScreen(
    state: WakeEventsState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClearTarget: () -> Unit = {},
    onFilterChange: (WakeEventFilter) -> Unit,
    onComponentChange: (WakeComponent?) -> Unit,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onClear: () -> Unit,
    onCreateRule: (WakeEvent, WakeEffect, WakeFromEventScope) -> Unit,
    onDiagnose: (String) -> Unit,
    onUndo: () -> Unit,
    onMessageDismiss: () -> Unit,
) {
    val listState = rememberLazyListState()
    var selected by remember { mutableStateOf<WakeEvent?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    PageScaffold(
        title = stringResource(R.string.ext_wakechain_events_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
        actions = {
            AStopIconButton(
                icon = AStopIcons.refresh.outline,
                contentDescription = stringResource(R.string.action_refresh),
                onClick = onRefresh,
            )
            AStopIconButton(
                icon = AStopIcons.delete.outline,
                contentDescription = stringResource(R.string.ext_wakechain_events_clear),
                onClick = { confirmClear = true },
            )
        },
    ) { padding ->
        PageList(padding, state = listState) {
            if (state.undo != null) {
                item(key = "undo", contentType = "card") { WakeUndoNotice(onUndo) }
            }
            state.target?.let { target ->
                item(key = "target-filter", contentType = "card") {
                    GroupCard {
                        ListRow(
                            title = rememberAppLabel(target.packageName),
                            subtitle = target.packageName,
                            leading = { AppIcon(target, 36.dp) },
                            trailing = {
                                WakeUserBadge(target.userId)
                                if (target.userId > 0) Spacer(Modifier.width(Spacing.Xs))
                                AStopIconButton(
                                    icon = AStopIcons.close.outline,
                                    contentDescription = stringResource(R.string.action_clear),
                                    onClick = onClearTarget,
                                )
                            },
                        )
                    }
                }
            }
            item(key = "filters", contentType = "card") {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                    SegmentedControl(
                        options =
                            listOf(
                                stringResource(R.string.ext_wakechain_filter_all),
                                stringResource(R.string.ext_wakechain_filter_blocked),
                                stringResource(R.string.ext_wakechain_filter_bypassed),
                            ),
                        selectedIndex = state.filter.ordinal,
                        onSelect = { onFilterChange(WakeEventFilter.entries[it]) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        label = stringResource(R.string.ext_wakechain_search_package),
                    )
                    GroupCard {
                        ChoiceRow(
                            title = stringResource(R.string.ext_wakechain_field_component),
                            value = state.component,
                            options =
                                listOf<Pair<WakeComponent?, String>>(
                                    null to stringResource(wakeComponentRes(null))
                                ) +
                                    WakeComponent.entries.map {
                                        it to stringResource(wakeComponentRes(it))
                                    },
                            onSelect = onComponentChange,
                        )
                    }
                }
            }
            if (state.unavailable) {
                item(key = "unavailable", contentType = "card") { WakeUnavailableNotice(onRefresh) }
            }
            if (state.loading && state.items.isEmpty()) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
            } else if (state.items.isEmpty() && !state.unavailable) {
                item(key = "empty", contentType = "card") {
                    EmptyHint(stringResource(R.string.ext_wakechain_events_empty))
                }
            }
            items(state.items, key = { it.id }, contentType = { "card" }) { event ->
                GroupCard(onClick = { selected = event }) { EventRow(event) }
            }
            if (state.loadingMore) {
                item(key = "more", contentType = "loading") { LoadingBox() }
            }
        }
        LoadMoreEffect(listState, state.items.size, state.endReached, onLoadMore)
    }
    selected?.let { event ->
        EventActionDialog(
            event = event,
            onCreate = { effect, scope ->
                onCreateRule(event, effect, scope)
                selected = null
            },
            onDiagnose = {
                selected = null
                onDiagnose(event.id)
            },
            onDismiss = { selected = null },
        )
    }
    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.ext_wakechain_events_clear_title),
            text = stringResource(R.string.ext_wakechain_events_clear_text),
            confirmText = stringResource(R.string.action_clear),
            danger = true,
            onConfirm = {
                confirmClear = false
                onClear()
            },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun EventRow(event: WakeEvent) {
    val system = stringResource(R.string.ext_wakechain_system_caller)
    val caller = wakePackageText(event.caller, event.callerUser, system)
    val target = wakePackageText(event.target, event.targetUser, system)
    val result = stringResource(wakeResultRes(event.reasonCode, event.blocked))
    val component = stringResource(wakeComponentRes(event.component))
    val time = rememberDateTime(event.time)
    ListRow(
        title = stringResource(R.string.ext_wakechain_rule_title, caller, target),
        subtitle = stringResource(R.string.ext_wakechain_event_sub, result, component, time),
        leading =
            if (event.target.isNotBlank()) {
                {
                    AppIcon(
                        event.target,
                        36.dp,
                        userId = event.targetUser.takeIf { it >= 0 },
                    )
                }
            } else null,
        trailing = { WakeEventBadge(event) },
    )
}

/** 点记录后：按当前记录结果提供反向的单向建规则操作（已拦截仅可放行，已放行仅可拦截），或查看判定过程。 */
@Composable
private fun EventActionDialog(
    event: WakeEvent,
    onCreate: (WakeEffect, WakeFromEventScope) -> Unit,
    onDiagnose: () -> Unit,
    onDismiss: () -> Unit,
) {
    val system = stringResource(R.string.ext_wakechain_system_caller)
    val caller = wakePackageText(event.caller, event.callerUser, system)
    val target = wakePackageText(event.target, event.targetUser, system)
    val actionable = event.target.isNotBlank()
    val effect = if (event.blocked) WakeEffect.ALLOW else WakeEffect.DENY
    var scope by remember(event.id) { mutableStateOf(WakeFromEventScope.PRECISE) }
    AStopDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.ext_wakechain_from_event_title),
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                BodyText(stringResource(R.string.ext_wakechain_rule_title, caller, target))
                if (actionable) {
                    ChoiceRow(
                        title = stringResource(R.string.ext_wakechain_scope_title),
                        value = scope,
                        options =
                            WakeFromEventScope.entries.map {
                                it to stringResource(wakeScopeRes(it))
                            },
                        onSelect = { scope = it },
                        subtitle = stringResource(wakeScopeHintRes(scope)),
                    )
                }
                SecondaryButton(
                    text = stringResource(R.string.ext_wakechain_view_diagnosis),
                    onClick = onDiagnose,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    compact = true,
                )
            }
        },
        confirmButton = {
            if (!actionable) {
                PrimaryButton(
                    text = stringResource(R.string.action_dismiss),
                    onClick = onDismiss,
                )
            } else if (effect == WakeEffect.ALLOW) {
                PrimaryButton(
                    text = stringResource(R.string.ext_wakechain_allow_chain),
                    onClick = { onCreate(WakeEffect.ALLOW, scope) },
                )
            } else {
                DangerButton(
                    text = stringResource(R.string.ext_wakechain_block_chain),
                    onClick = { onCreate(WakeEffect.DENY, scope) },
                )
            }
        },
        dismissButton =
            if (actionable) {
                { TextButton(stringResource(R.string.action_cancel), onDismiss) }
            } else null,
    )
}

private fun wakeScopeRes(s: WakeFromEventScope): Int =
    when (s) {
        WakeFromEventScope.PRECISE -> R.string.ext_wakechain_scope_precise
        WakeFromEventScope.CALLER_TARGET -> R.string.ext_wakechain_scope_caller_target
        WakeFromEventScope.TARGET -> R.string.ext_wakechain_scope_target
    }

private fun wakeScopeHintRes(s: WakeFromEventScope): Int =
    when (s) {
        WakeFromEventScope.PRECISE -> R.string.ext_wakechain_scope_precise_hint
        WakeFromEventScope.CALLER_TARGET -> R.string.ext_wakechain_scope_caller_target_hint
        WakeFromEventScope.TARGET -> R.string.ext_wakechain_scope_target_hint
    }
