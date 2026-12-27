package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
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
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.WakeMode
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.ChoiceDialog
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.TextField
import com.zeaolv.astop.ui.common.rememberAppLabel

@Composable
internal fun WakeChainModesRoute(vm: WakeModesViewModel, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    WakeChainModesScreen(
        state = state,
        onBack = onBack,
        onViewChange = vm::setView,
        onQueryChange = vm::setQuery,
        onSetMode = vm::setMode,
        onRefresh = vm::refresh,
        onMessageDismiss = vm::messageShown,
    )
}

@Composable
internal fun WakeChainModesScreen(
    state: WakeModesState,
    onBack: () -> Unit,
    onViewChange: (WakeModesView) -> Unit,
    onQueryChange: (String) -> Unit,
    onSetMode: (AppKey, WakeMode) -> Unit,
    onRefresh: () -> Unit,
    onMessageDismiss: () -> Unit,
) {
    var picking by remember { mutableStateOf<WakeAppRow?>(null) }
    PageScaffold(
        title = stringResource(R.string.ext_wakechain_modes_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
    ) { padding ->
        PageList(padding) {
            item(key = "intro", contentType = "card") {
                GroupCard {
                    CardBody {
                        WakeMode.entries.forEach { m ->
                            BodyText(
                                stringResource(
                                    R.string.ext_wakechain_mode_legend,
                                    stringResource(wakeModeRes(m)),
                                    stringResource(wakeModeHintRes(m)),
                                )
                            )
                        }
                    }
                }
            }
            item(key = "filters", contentType = "card") {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                    SegmentedControl(
                        options =
                            listOf(
                                stringResource(R.string.ext_wakechain_modes_view_set),
                                stringResource(R.string.ext_wakechain_modes_view_third_party),
                                stringResource(R.string.ext_wakechain_modes_view_all),
                            ),
                        selectedIndex = state.view.ordinal,
                        onSelect = { onViewChange(WakeModesView.entries[it]) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        label = stringResource(R.string.ext_wakechain_search_apps),
                    )
                }
            }
            if (state.unavailable) {
                item(key = "unavailable", contentType = "card") { WakeUnavailableNotice(onRefresh) }
            }
            if (state.loading) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
            } else if (state.rows.isEmpty() && !state.unavailable) {
                item(key = "empty", contentType = "card") {
                    EmptyHint(
                        stringResource(
                            if (state.view == WakeModesView.CONFIGURED)
                                R.string.ext_wakechain_modes_empty_set
                            else R.string.ext_wakechain_modes_empty
                        )
                    )
                }
            }
            items(
                state.rows.size,
                key = { "${state.rows[it].key.userId}:${state.rows[it].key.packageName}" },
                contentType = { "card" },
            ) {
                val row = state.rows[it]
                GroupCard { AppModeRow(row) { picking = row } }
            }
        }
    }
    val target = picking
    if (target != null) {
        ChoiceDialog(
            title = formatUserSuffix(rememberAppLabel(target.key.packageName), target.key.userId),
            options = WakeMode.entries.map { it to stringResource(wakeModeRes(it)) },
            selected = target.mode,
            onSelect = { onSetMode(target.key, it) },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun AppModeRow(row: WakeAppRow, onClick: () -> Unit) {
    val pkg = row.key.packageName
    ListRow(
        title = rememberAppLabel(pkg),
        subtitle = pkg,
        leading = { AppIcon(row.key, 40.dp) },
        trailing = {
            if (row.key.userId > 0) {
                WakeUserBadge(row.key.userId)
                Spacer(Modifier.width(Spacing.Xs))
            }
            if (row.mode == WakeMode.ALLOW) {
                BodyText(stringResource(wakeModeRes(row.mode)))
            } else {
                StatusBadge(
                    text = stringResource(wakeModeRes(row.mode)),
                    color =
                        if (row.mode == WakeMode.STRICT) AStopTheme.colors.danger
                        else AStopTheme.colors.warning,
                    icon = AStopIcons.shield.outline,
                )
            }
        },
        showChevron = true,
        onClick = onClick,
    )
}
