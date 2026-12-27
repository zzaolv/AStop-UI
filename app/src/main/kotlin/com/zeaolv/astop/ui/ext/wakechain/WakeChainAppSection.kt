package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppContainer
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.WakeEvent
import com.zeaolv.astop.sdk.WakeMode
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.ChoiceRow
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.common.rememberDateTime
import kotlinx.coroutines.delay

/** 应用详情里的分区：模式与最近拦截；[onOpen] 参数为路由（见 [WakeChainRoutes]）。 */
@Composable
fun WakeChainAppSection(key: AppKey, c: AppContainer, onOpen: (String) -> Unit) {
    val vm =
        appViewModel(key = "wakechain-section-${key.userId}-${key.packageName}") {
            WakeAppSectionViewModel(it.client, it.bus, key, it.cache::invalidateWakeChain)
        }
    val state by vm.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(MESSAGE_MS)
            vm.messageShown()
        }
    }
    WakeChainAppSectionContent(
        key = key,
        state = state,
        onSetMode = vm::setMode,
        onRetry = vm::load,
        onOpen = onOpen,
    )
}

private const val MESSAGE_MS = 4_500L

/** 分区内容（无状态，截图测试用）。 */
@Composable
internal fun WakeChainAppSectionContent(
    key: AppKey,
    state: WakeAppSectionState,
    onSetMode: (WakeMode) -> Unit,
    onRetry: () -> Unit,
    onOpen: (String) -> Unit,
) {
    GroupCard(title = stringResource(R.string.ext_wakechain_home_title)) {
        if (state.unavailable) {
            CardBody { BodyText(stringResource(R.string.ext_wakechain_section_unavailable)) }
            ListRow(
                stringResource(R.string.action_retry),
                leadingIcon = AStopIcons.refresh.outline,
                onClick = onRetry,
            )
            return@GroupCard
        }
        ChoiceRow(
            title = stringResource(R.string.ext_wakechain_section_mode),
            value = state.mode,
            options = WakeMode.entries.map { it to stringResource(wakeModeRes(it)) },
            onSelect = onSetMode,
            subtitle = stringResource(wakeModeHintRes(state.mode)),
        )
        state.message?.let { msg ->
            CardBody { BodyText(msg.text(), color = AStopTheme.colors.danger) }
        }
        if (state.recent.isEmpty()) {
            if (!state.loading) {
                CardBody { BodyText(stringResource(R.string.ext_wakechain_section_no_recent)) }
            }
        } else {
            state.recent.forEach { event ->
                RecentRow(event) { onOpen(WakeChainRoutes.events(key)) }
            }
        }
        ListRow(
            stringResource(R.string.ext_wakechain_section_open_events),
            leadingIcon = AStopIcons.log.outline,
            showChevron = true,
            onClick = { onOpen(WakeChainRoutes.events(key)) },
        )
        ListRow(
            stringResource(R.string.ext_wakechain_section_open_home),
            leadingIcon = AStopIcons.shield.outline,
            showChevron = true,
            onClick = { onOpen(WakeChainRoutes.HOME) },
        )
    }
}

@Composable
private fun RecentRow(event: WakeEvent, onClick: () -> Unit) {
    val caller =
        wakePackageText(
            event.caller,
            event.callerUser,
            stringResource(R.string.ext_wakechain_system_caller),
        )
    ListRow(
        title = stringResource(R.string.ext_wakechain_section_recent_title, caller),
        subtitle = rememberDateTime(event.time),
        leadingIcon = AStopIcons.ban.outline,
        onClick = onClick,
    )
}
