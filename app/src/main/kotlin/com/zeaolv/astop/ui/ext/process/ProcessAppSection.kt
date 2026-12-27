package com.zeaolv.astop.ui.ext.process

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppContainer
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.ProcessAggregate
import com.zeaolv.astop.sdk.ProcessAppSnapshot
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.InfoRow
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.coreCatching
import kotlinx.coroutines.delay

@Immutable
internal sealed interface ProcessSectionState {
    data object Loading : ProcessSectionState

    data object Idle : ProcessSectionState

    data object Unavailable : ProcessSectionState

    data class Ready(val total: ProcessAggregate) : ProcessSectionState
}

/** 应用不存在或没有进程为 [ProcessSectionState.Idle]，其余错误为 [ProcessSectionState.Unavailable]。 */
internal suspend fun loadProcessSection(client: CoreClient, key: AppKey): ProcessSectionState =
    coreCatching {
        client.extensions.process.app(key)
    }
    .fold(
        onSuccess = { snap: ProcessAppSnapshot ->
            if (snap.app.procs.isEmpty() && snap.app.total.procCount == 0) {
                ProcessSectionState.Idle
            } else {
                ProcessSectionState.Ready(snap.app.total)
            }
        },
        onFailure = { e ->
            if (e is com.zeaolv.astop.sdk.CoreException.NotFound) ProcessSectionState.Idle
            else ProcessSectionState.Unavailable
        },
    )

/** 应用详情里的分区：进程数、内存与 CPU 概况，点开进拓扑页；可见时每 5 秒刷新；[onOpen] 参数为路由（见 [ProcessRoutes]）。 */
@Composable
fun ProcessAppSection(key: AppKey, c: AppContainer, onOpen: (String) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val initial: ProcessSectionState =
        c.cache.getProcessApp(key)?.value?.let { snap ->
            if (snap.app.procs.isEmpty() && snap.app.total.procCount == 0) {
                ProcessSectionState.Idle
            } else {
                ProcessSectionState.Ready(snap.app.total)
            }
        } ?: ProcessSectionState.Loading
    val state by
        produceState(initial, key, c) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    value = loadProcessSection(c.client, key)
                    delay(SECTION_REFRESH_MS)
                }
            }
        }
    GroupCard(title = stringResource(R.string.ext_process_home_title)) {
        when (val s = state) {
            ProcessSectionState.Loading -> LoadingBox()
            ProcessSectionState.Idle ->
                CardBody { BodyText(stringResource(R.string.ext_process_section_idle)) }
            ProcessSectionState.Unavailable ->
                CardBody { BodyText(stringResource(R.string.ext_process_section_unavailable)) }
            is ProcessSectionState.Ready -> {
                InfoRow(
                    stringResource(R.string.ext_process_section_processes),
                    stringResource(R.string.ext_process_section_count, s.total.procCount),
                )
                InfoRow(
                    stringResource(R.string.ext_process_section_memory),
                    rememberKb(s.total.pssKb),
                )
                InfoRow(
                    stringResource(R.string.ext_process_section_cpu),
                    formatCpu(s.total.cpuPercent),
                )
                ListRow(
                    title = stringResource(R.string.ext_process_section_open),
                    showChevron = true,
                    onClick = { onOpen(ProcessRoutes.app(key)) },
                )
            }
        }
    }
}

private const val SECTION_REFRESH_MS = 5_000L
