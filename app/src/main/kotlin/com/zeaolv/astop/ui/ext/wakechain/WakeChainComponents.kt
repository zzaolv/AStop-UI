package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.sdk.WakeEvent
import com.zeaolv.astop.sdk.WakeRealized
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.rememberAppLabel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

private const val LOAD_MORE_THRESHOLD = 5

/** 接近列表末尾时触发加载更多。 */
@Composable
internal fun LoadMoreEffect(
    listState: LazyListState,
    itemCount: Int,
    endReached: Boolean,
    onLoadMore: () -> Unit,
    nextCursor: String? = null,
) {
    val nearEnd by
        remember(listState) {
            derivedStateOf {
                val info = listState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                info.totalItemsCount > 0 && last >= info.totalItemsCount - LOAD_MORE_THRESHOLD
            }
        }
    LaunchedEffect(listState, itemCount, endReached, nextCursor) {
        snapshotFlow { nearEnd }.distinctUntilChanged().filter { it }.collect { onLoadMore() }
    }
}

/** 空串表示"任意应用"，否则是应用名称（取不到时为包名）。 */
@Composable
internal fun wakePackageText(packageName: String, emptyText: String): String =
    if (packageName.isBlank()) emptyText else rememberAppLabel(packageName)

/** 空串表示"任意应用" / "系统"，非主用户（[userId] > 0）附带用户标识区分分身。 */
@Composable
internal fun wakePackageText(packageName: String, userId: Int?, emptyText: String): String {
    val base = if (packageName.isBlank()) emptyText else rememberAppLabel(packageName)
    return formatUserSuffix(base, userId)
}

/** 非主用户（[userId] > 0）在名称后追加本地化的用户标识（与 [WakeUserBadge] 同文案）。 */
@Composable
internal fun formatUserSuffix(label: String, userId: Int?): String =
    if (userId != null && userId > 0) {
        "$label (${stringResource(R.string.apps_user_badge, userId)})"
    } else {
        label
    }

/** 搜索词是否精确指向分身用户 [userId]（> 0）：`999` 或 `u999`，不做子串匹配。 */
internal fun matchesUserId(needle: String, userId: Int): Boolean {
    if (userId <= 0) return false
    val text = needle.trim().removePrefix("u").removePrefix("U")
    return text == userId.toString()
}

/** 非主用户（分身 / 工作空间）徽标；主用户 0 或未知用户不显示。 */
@Composable
internal fun WakeUserBadge(userId: Int) {
    if (userId > 0) {
        StatusBadge(
            text = stringResource(R.string.apps_user_badge, userId),
            color = AStopTheme.colors.onSurfaceVariant,
            size = BadgeSize.Small,
        )
    }
}

/** 扩展读不到时的提示（未运行、守护进程不可达等），带重试。 */
@Composable
internal fun WakeUnavailableNotice(onRetry: () -> Unit) {
    NoticeCard(
        text = stringResource(R.string.ext_wakechain_unavailable),
        icon = AStopIcons.warning.outline,
        tint = AStopTheme.colors.warning,
        actionText = stringResource(R.string.action_retry),
        onAction = onRetry,
    )
}

@Composable
internal fun WakeUndoNotice(onUndo: () -> Unit) {
    NoticeCard(
        text = stringResource(R.string.ext_wakechain_undo_hint),
        icon = AStopIcons.history.outline,
        actionText = stringResource(R.string.ext_wakechain_undo),
        onAction = onUndo,
    )
}

/** 未生效（拦截但系统没有执行）/ 已拦截 / 已放行。 */
@Composable
internal fun WakeEventBadge(event: WakeEvent) {
    val colors = AStopTheme.colors
    when {
        event.blocked && event.realized == WakeRealized.BYPASSED ->
            StatusBadge(stringResource(R.string.ext_wakechain_badge_bypassed), colors.warning)
        event.blocked ->
            StatusBadge(stringResource(R.string.ext_wakechain_effect_deny_done), colors.danger)
        else ->
            StatusBadge(stringResource(R.string.ext_wakechain_effect_allow_done), colors.success)
    }
}
