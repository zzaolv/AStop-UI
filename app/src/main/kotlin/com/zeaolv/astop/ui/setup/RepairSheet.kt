package com.zeaolv.astop.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.designsystem.components.AStopBottomSheet
import com.zeaolv.astop.designsystem.theme.Spacing

/** 点状态横幅后弹出，内容与引导页的环境页一致；状态回到 `READY` / `DEGRADED`（没有页面可显示）时自动关闭。 */
@Composable
fun RepairSheet(vm: SetupViewModel, onDismiss: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val handler = rememberSetupActionHandler(vm)
    val page = state.page
    LaunchedEffect(page == null) { if (page == null) onDismiss() }

    AStopBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = Spacing.PageHorizontal, vertical = Spacing.Md),
            verticalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            if (page != null) {
                SetupPageContent(state, page, handler)
            }
            state.failure?.let { FailureCard(it, handler::copy) }
            Spacer(Modifier.height(Spacing.Md))
        }
    }
    SetupActionDialogs(handler, vm)
}
