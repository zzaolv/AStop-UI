@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.zeaolv.astop.ui.extensions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopLinearProgress
import com.zeaolv.astop.designsystem.components.AStopSwitch
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.EmptyState
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.IconTile
import com.zeaolv.astop.designsystem.components.LoadingState
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.SectionLabel
import com.zeaolv.astop.designsystem.components.SkeletonBlock
import com.zeaolv.astop.designsystem.components.SkeletonGroup
import com.zeaolv.astop.designsystem.components.SkeletonLine
import com.zeaolv.astop.designsystem.components.SkeletonListRow
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.CatalogEntry
import com.zeaolv.astop.sdk.ExtensionInfo
import com.zeaolv.astop.sdk.ExtensionState
import com.zeaolv.astop.sdk.InstallProgress
import com.zeaolv.astop.ui.apps.extensionNameRes
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.formatBytes

@Composable
fun ExtensionCenterRoute(viewModel: ExtensionsViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ExtensionCenterScreen(state, viewModel, onBack)
}

/** 扩展中心：已安装扩展的管理 + 可下载扩展。 */
@Composable
fun ExtensionCenterScreen(state: ExtensionsUiState, vm: ExtensionsViewModel, onBack: () -> Unit) {
    val updates = remember(state.installed, state.catalog) { state.updates }
    val downloadable = remember(state.catalog) { state.catalog.filter { !it.installed } }
    // 首次取目录且没有旧数据时用占位
    val firstLoad = state.catalogLoading && state.catalog.isEmpty()
    PageScaffold(
        title = stringResource(R.string.ext_center_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
        actions = {
            GlassIconButton(
                AStopIcons.refresh.outline,
                stringResource(R.string.action_refresh),
                vm::refreshCatalog,
                enabled = !state.catalogLoading,
            )
        },
    ) { padding ->
        PageList(padding) {
            if (state.catalogStale)
                item(key = "stale") { BodyText(stringResource(R.string.ext_catalog_stale)) }
            item(key = "h-installed", contentType = "header") {
                SectionLabel(stringResource(R.string.ext_installed))
            }
            if (state.installed.isEmpty() && firstLoad) {
                item(key = "installed-loading", contentType = "loading") {
                    InstalledSkeleton(stringResource(R.string.apps_ui_loading))
                }
            } else if (state.installed.isEmpty()) {
                item(key = "none", contentType = "empty") {
                    EmptyState(
                        title = stringResource(R.string.ext_installed_empty),
                        icon = AStopIcons.extensions.outline,
                    )
                }
            }
            items(
                state.installed.size,
                key = { "i-" + state.installed[it].id },
                contentType = { "installed" },
            ) { i ->
                val ext = state.installed[i]
                InstalledCard(
                    ext,
                    ext.id in state.busyIds,
                    updates[ext.id],
                    state.progress[ext.id],
                    vm,
                )
            }
            if (firstLoad || downloadable.isNotEmpty())
                item(key = "h-catalog", contentType = "header") {
                    SectionLabel(stringResource(R.string.ext_available))
                }
            if (firstLoad)
                item(key = "cat-loading", contentType = "loading") {
                    // 上方已有占位时不重复朗读
                    CatalogSkeleton(
                        if (state.installed.isEmpty()) null
                        else stringResource(R.string.apps_ui_loading)
                    )
                }
            items(
                downloadable.size,
                key = { "c-" + downloadable[it].id },
                contentType = { "catalog" },
            ) { i ->
                CatalogCard(downloadable[i], state.progress[downloadable[i].id], vm)
            }
        }
    }
}

private const val SKELETON_CARDS = 2

/** 与已安装扩展卡同尺寸：图标行 + 操作行。 */
@Composable
private fun InstalledSkeleton(description: String?) {
    SkeletonGroup(description) {
        repeat(SKELETON_CARDS) {
            AStopCard(Modifier.fillMaxWidth()) {
                SkeletonListRow(iconSize = 36.dp, iconShape = Radii.small)
                Row(
                    Modifier.fillMaxWidth().padding(top = Spacing.Sm).height(Sizes.MinTouch),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SkeletonBlock(Modifier.size(56.dp, 20.dp), Radii.full)
                    Spacer(Modifier.weight(1f))
                    SkeletonBlock(Modifier.size(52.dp, 32.dp), Radii.full)
                }
            }
        }
    }
}

/** 与目录条目卡同尺寸：图标行 + 两行简介。 */
@Composable
private fun CatalogSkeleton(description: String?) {
    val body = AStopTheme.typography.body
    SkeletonGroup(description) {
        repeat(SKELETON_CARDS) {
            AStopCard(Modifier.fillMaxWidth()) {
                SkeletonListRow(
                    iconSize = 36.dp,
                    iconShape = Radii.small,
                    trailing = {
                        SkeletonBlock(Modifier.size(64.dp, Sizes.ButtonCompact), Radii.full)
                    },
                )
                Column(Modifier.padding(top = Spacing.Sm)) {
                    SkeletonLine(body)
                    SkeletonLine(body, widthFraction = 0.6f)
                }
            }
        }
    }
}

/** 已安装扩展卡：图标底块 + 名称版本 + 状态徽章；操作行有更新 / 重试 / 卸载与启用开关。 */
@Composable
private fun InstalledCard(
    ext: ExtensionInfo,
    busy: Boolean,
    newVersion: String?,
    progress: InstallProgress?,
    vm: ExtensionsViewModel,
) {
    val (icon, tint) = extensionTile(ext.id)
    val name = stringResource(extensionNameRes(ext.id))
    val starting = ext.enabled && ext.state == ExtensionState.INSTALLED
    val stateLabel =
        stringResource(if (starting) R.string.ext_state_starting else extensionStateRes(ext.state))
    val stateColor = if (starting) AStopTheme.colors.warning else extensionStateColor(ext.state)
    AStopCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, tint, solid = true)
            Column(Modifier.weight(1f).padding(horizontal = Spacing.Md)) {
                Text(
                    name,
                    style = AStopTheme.typography.titleSmall,
                    color = AStopTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.ext_version, ext.version),
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusBadge(
                stateLabel,
                stateColor,
                size = BadgeSize.Small,
            )
        }
        if (!ext.entitled)
            BodyText(stringResource(R.string.ext_not_entitled), Modifier.padding(top = Spacing.Sm))
        if (ext.state == ExtensionState.WAITING_UPDATE)
            BodyText(
                stringResource(R.string.ext_waiting_update_hint),
                Modifier.padding(top = Spacing.Sm),
            )
        if (ext.state == ExtensionState.QUARANTINED)
            BodyText(
                stringResource(R.string.ext_quarantined_hint),
                Modifier.padding(top = Spacing.Sm),
            )
        if (newVersion != null)
            BodyText(
                stringResource(R.string.ext_update_to, newVersion),
                Modifier.padding(top = Spacing.Sm),
            )
        Row(
            Modifier.fillMaxWidth().padding(top = Spacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                verticalArrangement = Arrangement.Center,
            ) {
                if (newVersion != null)
                    PrimaryButton(
                        stringResource(R.string.ext_update),
                        { vm.install(ext.id) },
                        enabled = !busy && progress == null,
                        compact = true,
                    )
                if (ext.state == ExtensionState.QUARANTINED)
                    PrimaryButton(
                        stringResource(R.string.action_retry),
                        { vm.retry(ext.id) },
                        enabled = !busy,
                        compact = true,
                    )
                if (ext.state != ExtensionState.UNINSTALLING)
                    SecondaryButton(
                        stringResource(R.string.action_uninstall),
                        { vm.uninstall(ext.id) },
                        enabled = !busy && progress == null,
                        compact = true,
                    )
            }
            when (ext.state) {
                ExtensionState.RUNNING,
                ExtensionState.RESTARTING,
                ExtensionState.INSTALLED ->
                    AStopSwitch(
                        checked = ext.enabled || ext.state != ExtensionState.INSTALLED,
                        onCheckedChange = { on ->
                            if (on) vm.enable(ext.id) else vm.disable(ext.id)
                        },
                        modifier = Modifier.semantics { contentDescription = name },
                        enabled = !busy,
                    )
                else -> Unit
            }
        }
        if (progress != null) InstallProgressRow(progress)
    }
}

/** 扩展中心条目卡：图标底块 + 名称 + 简介（2 行）+ 安装按钮 / 进度。 */
@Composable
private fun CatalogCard(entry: CatalogEntry, progress: InstallProgress?, vm: ExtensionsViewModel) {
    val context = LocalContext.current
    val (icon, tint) = extensionTile(entry.id)
    AStopCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, tint, solid = true)
            Column(Modifier.weight(1f).padding(horizontal = Spacing.Md)) {
                Text(
                    entry.name,
                    style = AStopTheme.typography.titleSmall,
                    color = AStopTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(
                        R.string.ext_version_size,
                        entry.version,
                        formatBytes(context, entry.sizeBytes),
                    ),
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                )
            }
            if (progress == null)
                PrimaryButton(
                    stringResource(R.string.action_install),
                    { vm.install(entry.id) },
                    compact = true,
                )
        }
        Text(
            entry.summary,
            style = AStopTheme.typography.body,
            color = AStopTheme.colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = Spacing.Sm),
        )
        if (progress != null) InstallProgressRow(progress)
    }
}

/** 安装 / 更新进度：状态文字 + 进度条（无进度值时用加载态）。 */
@Composable
private fun InstallProgressRow(progress: InstallProgress) {
    Spacer(Modifier.size(Spacing.Sm))
    Text(
        stringResource(extensionStateRes(progress.state)),
        style = AStopTheme.typography.bodySmall,
        color = AStopTheme.colors.onSurfaceVariant,
    )
    Spacer(Modifier.size(Spacing.Xs))
    val f = progress.fraction
    if (f != null) AStopLinearProgress({ f }, Modifier.fillMaxWidth()) else LoadingState()
}
