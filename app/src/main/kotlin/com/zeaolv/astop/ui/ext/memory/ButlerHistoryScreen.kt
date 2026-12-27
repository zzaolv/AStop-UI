package com.zeaolv.astop.ui.ext.memory

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.ButlerRecord
import com.zeaolv.astop.sdk.ButlerResult
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.rememberAppLabel
import com.zeaolv.astop.ui.common.rememberBytes
import com.zeaolv.astop.ui.common.rememberDateTime

@Composable
fun ButlerHistoryRoute(vm: ButlerHistoryViewModel, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    ButlerHistoryScreen(state, vm::loadMore, vm::messageShown, onBack)
}

/** 每张卡片的记录数；记录会不断追加，放进一张卡会超出 GPU 纹理上限。 */
private const val RECORDS_PER_CARD = 10

@Composable
fun ButlerHistoryScreen(
    state: ButlerHistoryState,
    onLoadMore: () -> Unit,
    onMessageDismiss: () -> Unit,
    onBack: () -> Unit,
) {
    PageScaffold(
        title = stringResource(R.string.ext_memory_history),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
    ) { padding ->
        val chunks = remember(state.items) { state.items.chunked(RECORDS_PER_CARD) }
        PageList(padding) {
            if (state.items.isEmpty() && !state.loading) {
                item(key = "empty", contentType = "empty") {
                    GroupCard { EmptyHint(stringResource(R.string.ext_memory_history_empty)) }
                }
            }
            itemsIndexed(
                chunks,
                key = { i, _ -> "records-$i" },
                contentType = { _, _ -> "records" },
            ) { _, chunk ->
                GroupCard {
                    chunk.forEach { r -> key(r.id) { ButlerRecordRow(r, showApp = true) } }
                }
            }
            if (state.loading) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
            } else if (!state.end) {
                item(key = "more", contentType = "more") {
                    TextButton(
                        stringResource(R.string.action_load_more),
                        onLoadMore,
                        Modifier.padding(horizontal = Spacing.Sm),
                    )
                }
            }
        }
    }
}

/** [showApp] 为假时不显示应用（已在该应用页面内）。 */
@Composable
internal fun ButlerRecordRow(r: ButlerRecord, showApp: Boolean) {
    val action = stringResource(memoryActionRes(r.action))
    val title = if (showApp) "${rememberAppLabel(r.key.packageName)} · $action" else action
    ListRow(
        title = title,
        subtitle = "${rememberDateTime(r.time)} · ${triggerLabel(r.trigger)}",
        leading =
            if (showApp) {
                { AppIcon(r.key, 36.dp) }
            } else {
                null
            },
        trailing = {
            Text(
                text =
                    if (r.result == ButlerResult.APPLIED && r.freedBytes > 0) {
                        rememberBytes(r.freedBytes)
                    } else {
                        resultLabel(r.result)
                    },
                style = AStopTheme.typography.body,
                color = AStopTheme.colors.onSurfaceVariant,
            )
        },
    )
}
