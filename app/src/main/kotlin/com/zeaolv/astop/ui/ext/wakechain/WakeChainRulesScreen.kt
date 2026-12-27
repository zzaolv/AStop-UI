package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopDialog
import com.zeaolv.astop.designsystem.components.AStopIconButton
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.WakeComponent
import com.zeaolv.astop.sdk.WakeRule
import com.zeaolv.astop.ui.common.ChoiceRow
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.IntField
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.TextField

@Composable
internal fun WakeChainRulesRoute(vm: WakeRulesViewModel, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    WakeChainRulesScreen(
        state = state,
        onBack = onBack,
        onQueryChange = vm::setQuery,
        onLoadMore = vm::loadMore,
        onRefresh = vm::refresh,
        onSave = vm::save,
        onDelete = vm::delete,
        onUndo = vm::undo,
        onMessageDismiss = vm::messageShown,
    )
}

@Composable
internal fun WakeChainRulesScreen(
    state: WakeRulesState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onSave: (WakeRuleDraft) -> Unit,
    onDelete: (WakeRule) -> Unit,
    onUndo: () -> Unit,
    onMessageDismiss: () -> Unit,
) {
    val listState = rememberLazyListState()
    // 编辑中的草稿；null 不显示对话框
    var editing by remember { mutableStateOf<WakeRuleDraft?>(null) }
    var deleting by remember { mutableStateOf<WakeRule?>(null) }
    PageScaffold(
        title = stringResource(R.string.ext_wakechain_rules_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
        actions = {
            AStopIconButton(
                icon = AStopIcons.add.outline,
                contentDescription = stringResource(R.string.ext_wakechain_rule_add),
                onClick = { editing = WakeRuleDraft() },
            )
        },
    ) { padding ->
        PageList(padding, state = listState) {
            if (state.undo != null) {
                item(key = "undo", contentType = "card") { WakeUndoNotice(onUndo) }
            }
            item(key = "search", contentType = "card") {
                TextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    label = stringResource(R.string.ext_wakechain_search_package),
                )
            }
            if (state.unavailable) {
                item(key = "unavailable", contentType = "card") { WakeUnavailableNotice(onRefresh) }
            }
            if (state.loading && state.items.isEmpty()) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
            } else if (state.items.isEmpty() && !state.unavailable) {
                item(key = "empty", contentType = "card") {
                    EmptyHint(stringResource(R.string.ext_wakechain_rules_empty))
                }
            }
            items(state.items, key = { it.id }, contentType = { "card" }) { rule ->
                GroupCard(onClick = { editing = WakeRuleDraft(base = rule) }) {
                    RuleRow(rule, onDelete = { deleting = rule })
                }
            }
            if (state.loadingMore) {
                item(key = "more", contentType = "loading") { LoadingBox() }
            }
        }
        LoadMoreEffect(listState, state.items.size, state.endReached, onLoadMore)
    }
    editing?.let { draft ->
        RuleEditorDialog(
            initial = draft,
            onSave = {
                onSave(it)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
    deleting?.let { rule ->
        ConfirmDialog(
            title = stringResource(R.string.ext_wakechain_rule_delete_title),
            text = stringResource(R.string.ext_wakechain_rule_delete_text),
            confirmText = stringResource(R.string.action_delete),
            danger = true,
            onConfirm = {
                onDelete(rule)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
internal fun RuleRow(rule: WakeRule, onDelete: () -> Unit) {
    val any = stringResource(R.string.ext_wakechain_any_app)
    val caller = wakePackageText(rule.caller, rule.callerUser, any)
    val target = wakePackageText(rule.target, rule.targetUser, any)
    val component = stringResource(wakeComponentRes(rule.component))
    ListRow(
        title = stringResource(R.string.ext_wakechain_rule_title, caller, target),
        subtitle =
            if (rule.note.isBlank()) component
            else stringResource(R.string.ext_wakechain_rule_sub, component, rule.note),
        trailing = {
            StatusBadge(
                text =
                    stringResource(
                        if (rule.block) R.string.ext_wakechain_effect_deny
                        else R.string.ext_wakechain_effect_allow
                    ),
                color = if (rule.block) AStopTheme.colors.danger else AStopTheme.colors.success,
            )
            AStopIconButton(
                icon = AStopIcons.delete.outline,
                contentDescription = stringResource(R.string.action_delete),
                onClick = onDelete,
            )
        },
    )
}

@Composable
internal fun RuleEditorDialog(
    initial: WakeRuleDraft,
    onSave: (WakeRuleDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf(initial) }
    AStopDialog(
        onDismissRequest = onDismiss,
        title =
            stringResource(
                if (initial.base == null) R.string.ext_wakechain_rule_add
                else R.string.ext_wakechain_rule_edit
            ),
        text = {
            Column(
                Modifier.fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
            ) {
                SegmentedControl(
                    options =
                        listOf(
                            stringResource(R.string.ext_wakechain_effect_deny),
                            stringResource(R.string.ext_wakechain_effect_allow),
                        ),
                    selectedIndex = if (draft.block) 0 else 1,
                    onSelect = { draft = draft.copy(block = it == 0) },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = draft.caller,
                    onValueChange = { draft = draft.copy(caller = it) },
                    label = stringResource(R.string.ext_wakechain_field_caller),
                    supportingText = stringResource(R.string.ext_wakechain_field_any_hint),
                )
                TextField(
                    value = draft.callerUser,
                    onValueChange = { draft = draft.copy(callerUser = it) },
                    label = stringResource(R.string.ext_wakechain_field_caller_user),
                    keyboardType = KeyboardType.Number,
                    supportingText = stringResource(R.string.ext_wakechain_field_any_user_hint),
                )
                TextField(
                    value = draft.target,
                    onValueChange = { draft = draft.copy(target = it) },
                    label = stringResource(R.string.ext_wakechain_field_target),
                    supportingText = stringResource(R.string.ext_wakechain_field_any_hint),
                )
                TextField(
                    value = draft.targetUser,
                    onValueChange = { draft = draft.copy(targetUser = it) },
                    label = stringResource(R.string.ext_wakechain_field_target_user),
                    keyboardType = KeyboardType.Number,
                    supportingText = stringResource(R.string.ext_wakechain_field_any_user_hint),
                )
                ChoiceRow(
                    title = stringResource(R.string.ext_wakechain_field_component),
                    value = draft.component,
                    options =
                        listOf<Pair<WakeComponent?, String>>(
                            null to stringResource(wakeComponentRes(null))
                        ) +
                            WakeComponent.entries.map {
                                it to stringResource(wakeComponentRes(it))
                            },
                    onSelect = { draft = draft.copy(component = it) },
                )
                IntField(
                    value = draft.priority,
                    onValid = { draft = draft.copy(priority = it) },
                    label = stringResource(R.string.ext_wakechain_field_priority),
                )
                TextField(
                    value = draft.note,
                    onValueChange = { draft = draft.copy(note = it) },
                    label = stringResource(R.string.ext_wakechain_field_note),
                )
            }
        },
        confirmButton = {
            PrimaryButton(
                text = stringResource(R.string.action_save),
                onClick = { onSave(draft) },
                enabled = draft.valid && draft.priorityInRange && draft.usersValid,
            )
        },
        dismissButton = { TextButton(stringResource(R.string.action_cancel), onDismiss) },
    )
}
