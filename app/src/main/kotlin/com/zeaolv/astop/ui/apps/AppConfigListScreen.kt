package com.zeaolv.astop.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.EmptyState
import com.zeaolv.astop.designsystem.components.GlassDropdownMenu
import com.zeaolv.astop.designsystem.components.GlassDropdownMenuItem
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.SearchField
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.SkeletonBlock
import com.zeaolv.astop.designsystem.components.SkeletonGroup
import com.zeaolv.astop.designsystem.components.SkeletonListRow
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.morph.liquidMorphAnchor
import com.zeaolv.astop.designsystem.morph.rememberLiquidMorphAnchor
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.FreezeMode
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.listItemMotion
import kotlinx.coroutines.launch

/** `core/apps` 入口：点按应用打开配置抽屉，抽屉里可进运行详情。 */
@Composable
fun AppConfigListRoute(
    viewModel: AppConfigListViewModel,
    onBack: () -> Unit,
    onOpenRuntime: (AppKey) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // 回到前台时刷新（配置可能在别处被改过）
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, viewModel) {
        // 数据与「核心」页共用，进入前留下的提示不再显示
        viewModel.messageShown()
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.refresh(force = false)
        }
    }
    AppConfigListScreen(
        state = state,
        onBack = onBack,
        onSheetClosed = { viewModel.refresh(force = true) },
        onOpenRuntime = onOpenRuntime,
        onMessageDismiss = viewModel::messageShown,
    )
}

private const val CRITICAL_CARD_ALPHA = 0.7f

private const val SKELETON_ROWS = 8

/** 行高 = 36 图标与两行文字中较高的 40 + 上下各 8 = 56，加 4 间距。 */
private val ROW_ICON = 36.dp
private val ROW_GAP = Spacing.Xs
private val ROW_PADDING = PaddingValues(horizontal = Spacing.Md, vertical = Spacing.Sm)

private val CONFIG_FILTERS =
    listOf(
        ConfigFilter.ALL to R.string.filter_all,
        ConfigFilter.FREEZE to R.string.mode_freeze,
        ConfigFilter.EXEMPT to R.string.mode_exempt,
        ConfigFilter.CRITICAL to R.string.hold_critical,
    )

/** 应用配置页：每个应用一张卡，按名称排序，不含运行状态。 */
@Composable
fun AppConfigListScreen(
    state: AppConfigListUiState,
    onBack: () -> Unit,
    onSheetClosed: () -> Unit,
    onOpenRuntime: (AppKey) -> Unit,
    onMessageDismiss: () -> Unit,
) {
    var sheetKey by remember { mutableStateOf<AppKey?>(null) }
    // 列表数据与「核心」页共用，搜索与筛选条件只属于本页：去运行详情再返回时保留，退出后重置
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ConfigFilter.ALL) }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    // 先按"系统应用开关 + 搜索"得到基础集合（分段计数基于它），再按分段筛出可见列表
    val base =
        remember(state.apps, query, showSystem) {
            val needle = query.trim()
            state.apps.filter { app ->
                (showSystem || !app.summary.system) &&
                    (needle.isEmpty() ||
                        app.label.contains(needle, ignoreCase = true) ||
                        app.summary.key.packageName.contains(needle, ignoreCase = true))
            }
        }
    val counts = remember(base) { configCounts(base) }
    val visible = remember(base, filter) { base.filter { it.summary.matches(filter) } }
    val reduced = AStopTheme.motion.reduced
    val listState = rememberLazyListState()
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    PageScaffold(
        title = stringResource(R.string.core_apps_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
        actions = {
            GlassIconButton(
                icon = AStopIcons.search.outline,
                contentDescription = stringResource(R.string.apps_ui_search),
                onClick = {
                    scope.launch {
                        if (reduced) listState.scrollToItem(0) else listState.animateScrollToItem(0)
                        // 等搜索框重新进入组合后再聚焦
                        withFrameNanos {}
                        searchFocus.requestFocus()
                        keyboard?.show()
                    }
                },
            )
            OptionsMenu(showSystem, { showSystem = it })
        },
    ) { padding ->
        PageList(padding, state = listState, cardGap = ROW_GAP) {
            item(key = "filters", contentType = "filters") {
                Column(
                    modifier = Modifier.padding(bottom = Spacing.Xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
                ) {
                    SearchField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = stringResource(R.string.apps_search_hint),
                        onClear = { query = "" },
                        clearContentDescription = stringResource(R.string.action_clear),
                        modifier = Modifier.focusRequester(searchFocus),
                    )
                    SegmentedControl(
                        options =
                            CONFIG_FILTERS.mapIndexed { idx, (_, labelRes) ->
                                stringResource(
                                    R.string.apps_filter_count,
                                    stringResource(labelRes),
                                    counts[idx],
                                )
                            },
                        selectedIndex = CONFIG_FILTERS.indexOfFirst { it.first == filter },
                        onSelect = { filter = CONFIG_FILTERS[it].first },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (state.daemonUnreachable) {
                item(key = "unreachable", contentType = "notice") {
                    NoticeCard(
                        text = stringResource(R.string.apps_daemon_unreachable),
                        icon = AStopIcons.warning.outline,
                        tint = AStopTheme.colors.warning,
                    )
                }
            }
            if (state.loading && state.apps.isEmpty()) {
                item(key = "loading", contentType = "loading") { ConfigListSkeleton() }
            }
            if (!state.loading && visible.isEmpty() && !state.daemonUnreachable) {
                item(key = "empty", contentType = "empty") {
                    EmptyState(
                        title = stringResource(R.string.apps_empty),
                        icon = AStopIcons.apps.outline,
                    )
                }
            }
            items(
                visible,
                key = { "${it.summary.key.userId}:${it.summary.key.packageName}" },
                contentType = { "config-app" },
            ) { app ->
                ConfigAppCard(
                    app = app,
                    onOpen = { sheetKey = it },
                    modifier = listItemMotion(reduced),
                )
            }
        }
    }

    sheetKey?.let { key ->
        AppConfigSheet(
            key = key,
            onDismiss = {
                sheetKey = null
                onSheetClosed()
            },
            onOpenRuntime = onOpenRuntime,
        )
    }
}

/** 顶栏右侧菜单：是否显示系统应用。 */
@Composable
private fun OptionsMenu(showSystem: Boolean, onShowSystemChange: (Boolean) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val anchor = rememberLiquidMorphAnchor()
    Box {
        GlassIconButton(
            icon = AStopIcons.more.outline,
            contentDescription = stringResource(R.string.apps_ui_more),
            onClick = { expanded = true },
            modifier = Modifier.liquidMorphAnchor(anchor, isCircular = true),
        )
        GlassDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            anchor = anchor,
        ) {
            GlassDropdownMenuItem(
                text = stringResource(R.string.config_show_system),
                selected = showSystem,
                trailingIcon =
                    if (showSystem) {
                        {
                            Icon(
                                imageVector = AStopIcons.check.outline,
                                contentDescription = null,
                                modifier = Modifier.size(Sizes.IconSmall),
                            )
                        }
                    } else {
                        null
                    },
                onClick = {
                    expanded = false
                    onShowSystemChange(!showSystem)
                },
            )
        }
    }
}

/** 首次加载占位，与应用行同尺寸。 */
@Composable
private fun ConfigListSkeleton() {
    SkeletonGroup(stringResource(R.string.apps_ui_loading), spacing = ROW_GAP) {
        repeat(SKELETON_ROWS) {
            AStopCard(Modifier.fillMaxWidth(), contentPadding = ROW_PADDING) {
                SkeletonListRow(
                    iconSize = ROW_ICON,
                    trailing = { SkeletonBlock(Modifier.size(40.dp, 18.dp), Radii.full) },
                )
            }
        }
    }
}

/** 关键应用整卡 70% 透明；点按打开配置抽屉。 */
@Composable
private fun ConfigAppCard(app: ConfigApp, onOpen: (AppKey) -> Unit, modifier: Modifier = Modifier) {
    val summary = app.summary
    AStopCard(
        modifier = modifier.fillMaxWidth().alpha(if (summary.critical) CRITICAL_CARD_ALPHA else 1f),
        onClick = { onOpen(summary.key) },
        contentPadding = ROW_PADDING,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(summary.key.packageName, ROW_ICON, userId = summary.key.userId, fadeIn = false)
            Spacer(Modifier.size(Spacing.Md))
            Column(Modifier.weight(1f)) {
                AppTitleLine(app.label, critical = false, userId = summary.key.userId)
                Text(
                    text = summary.key.packageName,
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.size(Spacing.Sm))
            ModeBadge(summary.critical, summary.mode)
        }
    }
}

@Composable
private fun ModeBadge(critical: Boolean, mode: FreezeMode) {
    val colors = AStopTheme.colors
    when {
        critical ->
            StatusBadge(
                text = stringResource(R.string.hold_critical),
                color = colors.danger,
                icon = AStopIcons.ban.outline,
                size = BadgeSize.Small,
            )
        mode == FreezeMode.FREEZE ->
            StatusBadge(
                text = stringResource(R.string.mode_freeze),
                color = colors.info,
                size = BadgeSize.Small,
            )
        else ->
            StatusBadge(
                text = stringResource(R.string.mode_exempt),
                color = colors.success,
                size = BadgeSize.Small,
            )
    }
}
