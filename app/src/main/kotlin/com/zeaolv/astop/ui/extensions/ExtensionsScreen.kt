package com.zeaolv.astop.ui.extensions

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.EmptyState
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.IconTile
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.sdk.ExtensionInfo
import com.zeaolv.astop.sdk.ExtensionState
import com.zeaolv.astop.ui.apps.extensionNameRes
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold

@Composable
fun ExtensionsRoute(
    viewModel: ExtensionsViewModel,
    bottomInset: Dp,
    onOpenHome: (String) -> Unit,
    onOpenCenter: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ExtensionsScreen(state, viewModel, bottomInset, onOpenHome, onOpenCenter)
}

@StringRes
internal fun extensionStateRes(state: ExtensionState): Int =
    when (state) {
        ExtensionState.AVAILABLE -> R.string.ext_state_available
        ExtensionState.DOWNLOADING -> R.string.ext_state_downloading
        ExtensionState.VERIFYING -> R.string.ext_state_verifying
        ExtensionState.INSTALLED -> R.string.ext_state_installed
        ExtensionState.RUNNING -> R.string.ext_state_running
        ExtensionState.RESTARTING -> R.string.ext_state_restarting
        ExtensionState.QUARANTINED -> R.string.ext_state_quarantined
        ExtensionState.WAITING_UPDATE -> R.string.ext_state_waiting_update
        ExtensionState.UNINSTALLING -> R.string.ext_state_uninstalling
    }

@Composable
internal fun extensionStateColor(state: ExtensionState): Color {
    val c = AStopTheme.colors
    return when (state) {
        ExtensionState.RUNNING -> c.success
        ExtensionState.RESTARTING,
        ExtensionState.WAITING_UPDATE -> c.warning
        ExtensionState.QUARANTINED -> c.danger
        else -> c.info
    }
}

/** 扩展的图标底块配色（按扩展 id 区分，未知扩展用灰色）。 */
internal fun extensionTile(id: String): Pair<ImageVector, Color> =
    when (id.removePrefix("x.")) {
        "process" -> AStopIcons.process.outline to TileColors.Blue
        "wakechain" -> AStopIcons.link.outline to TileColors.Purple
        "power" -> AStopIcons.bolt.outline to TileColors.Orange
        "memory" -> AStopIcons.memory.outline to TileColors.Teal
        else -> AStopIcons.extensions.outline to TileColors.Gray
    }

/** 扩展 tab：只列出已安装、已启用且运行中的扩展入口；管理操作都在扩展中心。 */
@Composable
fun ExtensionsScreen(
    state: ExtensionsUiState,
    vm: ExtensionsViewModel,
    bottomInset: Dp,
    onOpenHome: (String) -> Unit,
    onOpenCenter: () -> Unit,
) {
    val running =
        remember(state.installed) {
            state.installed.filter {
                it.state == ExtensionState.RUNNING ||
                    it.state == ExtensionState.RESTARTING ||
                    (it.enabled && it.state == ExtensionState.INSTALLED)
            }
        }
    val hasUpdate = remember(state.installed, state.catalog) { state.hasUpdate }
    PageScaffold(
        title = stringResource(R.string.tab_extensions),
        hosted = true,
        bottomInset = bottomInset,
        message = state.message,
        onMessageDismiss = vm::messageShown,
        actions = {
            Box {
                GlassIconButton(
                    AStopIcons.store.outline,
                    stringResource(R.string.ext_center_title),
                    onOpenCenter,
                )
                if (hasUpdate)
                    Box(
                        Modifier.align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 6.dp)
                            .size(8.dp)
                            .background(AStopTheme.colors.danger, CircleShape)
                    )
            }
        },
    ) { padding ->
        PageList(padding) {
            if (running.isEmpty()) {
                item(key = "none", contentType = "empty") {
                    EmptyState(
                        title = stringResource(R.string.ext_none_running),
                        body = stringResource(R.string.ext_none_running_body),
                        icon = AStopIcons.extensions.outline,
                        action = {
                            PrimaryButton(stringResource(R.string.ext_go_center), onOpenCenter)
                        },
                    )
                }
            }
            items(running.size, key = { "e-" + running[it].id }, contentType = { "entry" }) { i ->
                ExtensionEntryCard(running[i], onOpenHome)
            }
        }
    }
}

/** 扩展入口卡：图标底块 + 名称 + 一行状态，点整卡进入扩展主页。 */
@Composable
private fun ExtensionEntryCard(ext: ExtensionInfo, onOpenHome: (String) -> Unit) {
    val (icon, tint) = extensionTile(ext.id)
    val isRunning = ext.state == ExtensionState.RUNNING
    val starting = ext.enabled && ext.state == ExtensionState.INSTALLED
    val statusRes = if (starting) R.string.ext_state_starting else extensionStateRes(ext.state)
    val statusColor = if (starting) AStopTheme.colors.warning else extensionStateColor(ext.state)
    AStopCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = if (isRunning) ({ onOpenHome(ext.id) }) else null,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, tint, solid = true)
            Column(Modifier.weight(1f).padding(horizontal = Spacing.Md)) {
                Text(
                    stringResource(extensionNameRes(ext.id)),
                    style = AStopTheme.typography.titleSmall,
                    color = AStopTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(statusRes),
                    style = AStopTheme.typography.bodySmall,
                    color = statusColor,
                    maxLines = 1,
                )
            }
            if (isRunning)
                Icon(
                    AStopIcons.chevronRight.outline,
                    null,
                    Modifier.size(20.dp),
                    tint = AStopTheme.colors.onSurfaceVariant,
                )
        }
    }
}

/** 扩展主页占位；官方扩展的页面在 `ui/ext/<id>/`。 */
@Composable
fun ExtensionHomeScreen(id: String, onBack: () -> Unit) {
    PageScaffold(title = stringResource(extensionNameRes(id)), onBack = onBack) { padding ->
        PageList(padding) {
            item(key = "placeholder", contentType = "card") {
                EmptyHint(stringResource(R.string.ext_home_placeholder))
            }
        }
    }
}
