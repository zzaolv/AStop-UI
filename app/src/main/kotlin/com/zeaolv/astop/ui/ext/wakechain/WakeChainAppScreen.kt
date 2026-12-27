package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.SectionHeader
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.WakeMode
import com.zeaolv.astop.sdk.WakeRule
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.rememberAppLabel

@Composable
internal fun WakeChainAppRoute(
    vm: WakeChainAppViewModel,
    key: AppKey,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    WakeChainAppScreen(
        key = key,
        state = state,
        onBack = onBack,
        onSetMode = vm::setMode,
        onSave = vm::save,
        onDelete = vm::delete,
        onUndo = vm::undo,
        onOpenRecords = { onOpen(WakeChainRoutes.todayApp(key)) },
        onRetry = vm::load,
        onMessageDismiss = vm::messageShown,
    )
}

@Composable
internal fun WakeChainAppScreen(
    key: AppKey,
    state: WakeAppPageState,
    onBack: () -> Unit,
    onSetMode: (WakeMode) -> Unit,
    onSave: (WakeRuleDraft) -> Unit,
    onDelete: (WakeRule) -> Unit,
    onUndo: () -> Unit,
    onOpenRecords: () -> Unit,
    onRetry: () -> Unit,
    onMessageDismiss: () -> Unit,
) {
    val pkg = key.packageName
    val label = rememberAppLabel(pkg)
    // 编辑中的草稿；null 不显示对话框，新建时目标预填本应用
    var editing by remember { mutableStateOf<WakeRuleDraft?>(null) }
    var deleting by remember { mutableStateOf<WakeRule?>(null) }
    PageScaffold(
        title = formatUserSuffix(label, key.userId),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
    ) { padding ->
        PageList(padding) {
            if (state.undo != null) {
                item(key = "undo", contentType = "card") { WakeUndoNotice(onUndo) }
            }
            item(key = "header", contentType = "card") {
                GroupCard {
                    ListRow(
                        title = label,
                        subtitle = pkg,
                        leading = { AppIcon(key, 44.dp) },
                        trailing = { WakeUserBadge(key.userId) },
                    )
                }
            }
            if (state.unavailable) {
                item(key = "unavailable", contentType = "card") { WakeUnavailableNotice(onRetry) }
            }
            if (state.loading && state.rules.isEmpty() && !state.unavailable) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
            }
            item(key = "mode", contentType = "card") {
                GroupCard(title = stringResource(R.string.ext_wakechain_section_mode)) {
                    CardBody {
                        SegmentedControl(
                            options = WakeMode.entries.map { stringResource(wakeModeRes(it)) },
                            selectedIndex = state.mode.ordinal,
                            onSelect = { onSetMode(WakeMode.entries[it]) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.unavailable,
                        )
                        WakeMode.entries.forEach { m ->
                            BodyText(
                                text =
                                    stringResource(
                                        R.string.ext_wakechain_mode_legend,
                                        stringResource(wakeModeRes(m)),
                                        stringResource(wakeModeHintRes(m)),
                                    ),
                                color =
                                    if (m == state.mode) AStopTheme.colors.onSurface
                                    else AStopTheme.colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item(key = "rules-header", contentType = "header") {
                SectionHeader(
                    title = stringResource(R.string.ext_wakechain_app_rules_title),
                    action = {
                        TextButton(
                            text = stringResource(R.string.ext_wakechain_rule_add),
                            onClick = {
                                editing =
                                    WakeRuleDraft(target = pkg, targetUser = key.userId.toString())
                            },
                            icon = AStopIcons.add.outline,
                            compact = true,
                        )
                    },
                )
            }
            if (!state.loading && state.rules.isEmpty() && !state.unavailable) {
                item(key = "rules-empty", contentType = "card") {
                    EmptyHint(stringResource(R.string.ext_wakechain_app_rules_empty))
                }
            }
            items(state.rules, key = { "rule:${it.id}" }, contentType = { "rule" }) { rule ->
                GroupCard(onClick = { editing = WakeRuleDraft(base = rule) }) {
                    RuleRow(rule, onDelete = { deleting = rule })
                }
            }
            item(key = "records", contentType = "card") {
                GroupCard {
                    ListRow(
                        title = stringResource(R.string.ext_wakechain_today_records),
                        leadingIcon = AStopIcons.log.outline,
                        showChevron = true,
                        onClick = onOpenRecords,
                    )
                }
            }
        }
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
