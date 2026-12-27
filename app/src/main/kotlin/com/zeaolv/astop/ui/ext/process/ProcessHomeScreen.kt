package com.zeaolv.astop.ui.ext.process

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopIconButton
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.EmptyState
import com.zeaolv.astop.designsystem.components.GlassDropdownMenu
import com.zeaolv.astop.designsystem.components.GlassDropdownMenuItem
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.glass.GlassSurface
import com.zeaolv.astop.designsystem.glass.ScrollDegradationTracker
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.morph.liquidMorphAnchor
import com.zeaolv.astop.designsystem.morph.rememberLiquidMorphAnchor
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.ProcessApp
import com.zeaolv.astop.sdk.ProcessList
import com.zeaolv.astop.sdk.ProcessSample
import com.zeaolv.astop.sdk.ProcessSort
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.rememberAppLabel
import kotlinx.coroutines.launch

// 列宽常量：表头与各行严格对齐
private val PID_COL_WIDTH = 64.dp
private val RES_COL_WIDTH = 68.dp
private val CPU_COL_WIDTH = 58.dp
private val METRICS_GAP = 14.dp
private const val CPU_HOT_THRESHOLD = 5f
private val CONTAINER_SHAPE = Radii.hero
private val NATIVE_ICON_SHAPE = Radii.small

private val SORT_OPTIONS =
    listOf(
        ProcessSort.CPU to R.string.ext_process_sort_cpu,
        ProcessSort.PSS to R.string.ext_process_sort_memory,
        ProcessSort.NAME to R.string.ext_process_sort_name,
        ProcessSort.PID to R.string.ext_process_sort_pid,
    )

private val FILTER_OPTIONS =
    listOf(
        ProcessFilter.ALL to R.string.ext_process_filter_all,
        ProcessFilter.APPS to R.string.ext_process_filter_apps,
        ProcessFilter.NATIVE to R.string.ext_process_filter_native,
    )

@Immutable
private data class ProcessRowStyles(
    val monoBodySmall: TextStyle,
    val cpuValue: TextStyle,
    val appTitle: TextStyle,
    val monoLabel11: TextStyle,
    val subProcName: TextStyle,
    val nativeName: TextStyle,
)

/** 主页入口：STARTED 时优先走 `ext_process.shm` 零拷贝流（与转场并行首读、免 3 秒轮询），不可用时回退生命周期门控的 RPC。 */
@Composable
fun ProcessHomeRoute(vm: ProcessHomeViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val action by vm.action.collectAsStateWithLifecycle()

    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, vm) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.observeWhileVisible()
        }
    }

    val latestOnOpen by rememberUpdatedState(onOpen)
    val onOpenApp = remember { { key: AppKey -> latestOnOpen(ProcessRoutes.app(key)) } }
    val onOpenProcess = remember { { pid: Int -> latestOnOpen(ProcessRoutes.detail(pid)) } }
    val onRefresh = remember(vm) { { vm.refresh(false) } }
    val onMessageDismiss =
        remember(vm) {
            {
                vm.actionMessageShown()
                vm.messageShown()
            }
        }
    val displayState =
        remember(state, action.message) {
            val msg = action.message ?: state.message
            if (msg == state.message) state else state.copy(message = msg)
        }

    ProcessHomeScreen(
        state = displayState,
        onBack = onBack,
        onQueryChange = vm::setQuery,
        onFilterChange = vm::setFilter,
        onSortChange = vm::setSort,
        onToggleApp = vm::toggleExpanded,
        onRefresh = onRefresh,
        onOpenApp = onOpenApp,
        onOpenProcess = onOpenProcess,
        onMessageDismiss = onMessageDismiss,
    )
}

/**
 * 进程管理主页：固定 `PID | RES | CPU%` 表头；安卓应用按三行卡片展示（点击进程打开详情页，多进程点击展开子进程）； 原生进程平铺，CPU > 5% 用警示色；底部为搜索 +
 * 排序 + 分类筛选的胶囊控制坞。
 */
@Composable
fun ProcessHomeScreen(
    state: ProcessHomeState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onFilterChange: (ProcessFilter) -> Unit,
    onSortChange: (ProcessSort) -> Unit,
    onToggleApp: (AppKey) -> Unit,
    onRefresh: () -> Unit,
    onOpenApp: (AppKey) -> Unit,
    onOpenProcess: (Int) -> Unit,
    onMessageDismiss: () -> Unit,
) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    val isDark = colors.isDark
    val primaryColor = colors.primary
    val apps = state.list?.apps.orEmpty()
    val natives = state.list?.natives.orEmpty()
    val rowStyles =
        remember(typography) {
            ProcessRowStyles(
                monoBodySmall =
                    typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                cpuValue =
                    typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                appTitle = typography.body.copy(fontWeight = FontWeight.SemiBold),
                monoLabel11 =
                    typography.label.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                subProcName =
                    typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                    ),
                nativeName =
                    typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                    ),
            )
        }

    val listState = rememberLazyListState()
    ScrollDegradationTracker(listState)
    val scope = rememberCoroutineScope()
    KeepListAtTop(listState, state.list, Triple(state.query.trim(), state.filter, state.sort))

    // 背板：底色混入 8%～10% 主题主色
    val matteSurface =
        remember(isDark, primaryColor) {
            val base = if (isDark) 0xFF141416.toInt() else 0xFFF2F3F5.toInt()
            val ratio = if (isDark) 0.08f else 0.10f
            Color(ColorUtils.blendARGB(base, primaryColor.toArgb(), ratio))
                .copy(alpha = if (isDark) 0.88f else 0.86f)
        }
    val containerShape = CONTAINER_SHAPE

    PageScaffold(
        title = stringResource(R.string.ext_process_home_title),
        onBack = onBack,
        largeTitle = false,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
        actions = {
            AStopIconButton(
                icon = AStopIcons.refresh.outline,
                contentDescription = stringResource(R.string.action_refresh),
                onClick = onRefresh,
            )
        },
    ) { padding ->
        val direction = LocalLayoutDirection.current
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(top = padding.calculateTopPadding())
                    .padding(
                        start = Spacing.PageHorizontal + padding.calculateStartPadding(direction),
                        end = Spacing.PageHorizontal + padding.calculateEndPadding(direction),
                    )
                    .windowInsetsPadding(
                        WindowInsets.navigationBars
                            .union(WindowInsets.ime)
                            .only(WindowInsetsSides.Bottom)
                    )
        ) {
            val notice = state.notice
            if (notice != null) {
                NoticeCard(
                    text = notice.text(),
                    icon = AStopIcons.warning.outline,
                    tint = colors.warning,
                )
                Spacer(Modifier.height(Spacing.Sm))
            } else if (state.list != null && !state.list.amsAvailable) {
                NoticeCard(
                    text = stringResource(R.string.ext_process_ams_unavailable),
                    icon = AStopIcons.warning.outline,
                    tint = colors.warning,
                )
                Spacer(Modifier.height(Spacing.Sm))
            }

            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .weight(1f)
                        .clip(containerShape)
                        .background(matteSurface, containerShape)
                        .border(
                            0.5.dp,
                            if (isDark) Color.White.copy(alpha = 0.12f)
                            else colors.outlineVariant.copy(alpha = 0.35f),
                            containerShape,
                        )
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    ProcessListHeader()
                    HorizontalDivider(
                        color = colors.outlineVariant.copy(alpha = 0.16f),
                        thickness = 0.5.dp,
                    )
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (state.loading && state.list == null) {
                            Box(Modifier.align(Alignment.Center)) { LoadingBox() }
                        } else if (apps.isEmpty() && natives.isEmpty()) {
                            Box(Modifier.align(Alignment.Center)) {
                                EmptyState(
                                    title = stringResource(R.string.ext_process_empty),
                                    icon = AStopIcons.process.outline,
                                )
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(top = 4.dp, bottom = Spacing.Sm),
                            ) {
                                if (apps.isNotEmpty()) {
                                    items(
                                        items = apps,
                                        key = { "app:${it.key.userId}:${it.key.packageName}" },
                                        contentType = { "app" },
                                    ) { app ->
                                        val isExpanded = app.key in state.expanded
                                        val openSample: (ProcessSample) -> Unit = { proc ->
                                            onOpenProcess(proc.pid)
                                        }
                                        AppGroupRow(
                                            app = app,
                                            isExpanded = isExpanded,
                                            styles = rowStyles,
                                            onCardClick = {
                                                if (app.procs.size == 1) {
                                                    openSample(app.procs.first().proc)
                                                } else if (app.procs.isEmpty()) {
                                                    onOpenApp(app.key)
                                                } else {
                                                    onToggleApp(app.key)
                                                }
                                            },
                                            onProcessClick = openSample,
                                        )
                                    }
                                }
                                if (natives.isNotEmpty()) {
                                    if (apps.isNotEmpty()) {
                                        item(key = "native-divider", contentType = "divider") {
                                            Row(
                                                modifier =
                                                    Modifier.fillMaxWidth()
                                                        .padding(
                                                            horizontal = Spacing.Md,
                                                            vertical = 6.dp,
                                                        ),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement =
                                                    Arrangement.spacedBy(Spacing.Sm),
                                            ) {
                                                Text(
                                                    text =
                                                        stringResource(
                                                            R.string.ext_process_native_section
                                                        ),
                                                    style = AStopTheme.typography.label,
                                                    color = colors.onSurfaceVariant,
                                                )
                                                HorizontalDivider(
                                                    modifier = Modifier.weight(1f),
                                                    color =
                                                        colors.outlineVariant.copy(alpha = 0.25f),
                                                    thickness = 0.5.dp,
                                                )
                                            }
                                        }
                                    }
                                    items(
                                        items = natives,
                                        key = { "native:${it.pid}" },
                                        contentType = { "native" },
                                    ) { proc ->
                                        NativeProcessRow(
                                            proc = proc,
                                            styles = rowStyles,
                                            onClick = { onOpenProcess(proc.pid) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            ProcessSearchFilterDock(
                searchQuery = state.query,
                onSearchChange = onQueryChange,
                onSearchFocus = { scope.launch { listState.scrollToItem(0, 0) } },
                sort = state.sort,
                onSortChange = onSortChange,
                filter = state.filter,
                onFilterChange = onFilterChange,
            )

            Spacer(Modifier.height(Spacing.Xs))
        }
    }
}

private class AppliedList(var list: ProcessList?, var conditions: Any)

/** 搜索、分类或排序变化后回到顶部；停在顶部时，刷新后也留在顶部（列表默认跟着原来的首项移动）。 */
@Composable
private fun KeepListAtTop(listState: LazyListState, list: ProcessList?, conditions: Any) {
    val applied = remember { AppliedList(list, conditions) }
    SideEffect {
        val atTop =
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        val toTop =
            conditions != applied.conditions ||
                (list !== applied.list && atTop && !listState.isScrollInProgress)
        applied.list = list
        applied.conditions = conditions
        if (toTop) listState.requestScrollToItem(0)
    }
}

@Composable
private fun ProcessListHeader() {
    val color = AStopTheme.colors.onSurfaceVariant
    val style = AStopTheme.typography.label
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(start = Spacing.Md, end = Spacing.Md, top = 12.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(52.dp)) // 40dp 图标 + 12dp 间距
        Text(
            text = stringResource(R.string.ext_process_col_pid),
            style = style,
            color = color,
            modifier = Modifier.width(PID_COL_WIDTH),
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = stringResource(R.string.ext_process_col_res),
            style = style,
            color = color,
            textAlign = TextAlign.End,
            modifier = Modifier.width(RES_COL_WIDTH),
        )
        Spacer(Modifier.width(METRICS_GAP))
        Text(
            text = stringResource(R.string.ext_process_col_cpu),
            style = style,
            color = color,
            textAlign = TextAlign.End,
            modifier = Modifier.width(CPU_COL_WIDTH),
        )
    }
}

@Composable
private fun PidCell(text: String, style: TextStyle) {
    Text(
        text = text,
        style = style,
        color = AStopTheme.colors.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.width(PID_COL_WIDTH),
    )
}

@Composable
private fun ResCell(text: String, style: TextStyle) {
    Text(
        text = text,
        style = style,
        color = AStopTheme.colors.onSurfaceVariant,
        textAlign = TextAlign.End,
        maxLines = 1,
        modifier = Modifier.width(RES_COL_WIDTH),
    )
}

@Composable
private fun CpuCell(percent: Float, style: TextStyle) {
    val isHot = percent > CPU_HOT_THRESHOLD
    val colors = AStopTheme.colors
    val locale = LocalLocale.current.platformLocale
    val text = remember(locale, percent) { String.format(locale, "%.2f%%", percent) }
    Text(
        text = text,
        style = style,
        color = if (isHot) colors.warning else colors.onSurface,
        textAlign = TextAlign.End,
        maxLines = 1,
        modifier = Modifier.width(CPU_COL_WIDTH),
    )
}

@Composable
private fun ExpandChevron(isExpanded: Boolean) {
    val arrowRotation by
        animateFloatAsState(targetValue = if (isExpanded) 180f else 0f, label = "procExpand")
    Icon(
        imageVector = AStopIcons.chevronDown.outline,
        contentDescription =
            stringResource(
                if (isExpanded) R.string.ext_process_collapse else R.string.ext_process_expand
            ),
        tint = AStopTheme.colors.onSurfaceVariant,
        modifier = Modifier.size(18.dp).rotate(arrowRotation),
    )
}

@Composable
private fun AppGroupRow(
    app: ProcessApp,
    isExpanded: Boolean,
    styles: ProcessRowStyles,
    onCardClick: () -> Unit,
    onProcessClick: (ProcessSample) -> Unit,
) {
    val colors = AStopTheme.colors
    val pkg = app.key.packageName
    val appLabel = rememberAppLabel(pkg)
    val isSingle = app.procs.size <= 1
    val isSys = app.system || isSystemUid(app.uid)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .clickable(onClick = onCardClick)
                    .padding(horizontal = Spacing.Md, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(packageName = pkg, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = appLabel,
                        style = styles.appTitle,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(6.dp))
                    StatusBadge(
                        text = stringResource(R.string.ext_process_user_badge, app.key.userId),
                        color = colors.onSurfaceVariant,
                        size = BadgeSize.Small,
                    )
                    if (isSys) {
                        Spacer(Modifier.width(4.dp))
                        StatusBadge(
                            text = stringResource(R.string.ext_process_system_badge),
                            color = colors.info,
                            size = BadgeSize.Small,
                        )
                    }
                    if (app.total.frozenCount > 0) {
                        Spacer(Modifier.width(4.dp))
                        StatusBadge(
                            text = stringResource(R.string.ext_process_frozen_badge),
                            color = colors.warning,
                            size = BadgeSize.Small,
                        )
                    }
                    if (!isSingle) {
                        Spacer(Modifier.width(2.dp))
                        ExpandChevron(isExpanded)
                    }
                }
                Text(
                    text = pkg,
                    style = styles.monoLabel11,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val procsLabel =
                        stringResource(R.string.ext_process_group_procs, app.total.procCount)
                    val frozenInline =
                        if (app.total.frozenCount > 0) {
                            stringResource(
                                R.string.ext_process_frozen_inline,
                                app.total.frozenCount,
                            )
                        } else ""
                    val warningColor = colors.warning
                    val summary =
                        remember(procsLabel, frozenInline, warningColor) {
                            buildAnnotatedString {
                                append(procsLabel)
                                if (frozenInline.isNotEmpty()) {
                                    append(" ")
                                    withStyle(
                                        SpanStyle(
                                            color = warningColor,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    ) {
                                        append(frozenInline)
                                    }
                                }
                            }
                        }
                    Text(
                        text = summary,
                        style = styles.monoLabel11,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    val resKb = app.residentKb()
                    val resText = remember(resKb) { formatCompactKb(resKb) }
                    ResCell(resText, styles.monoBodySmall)
                    Spacer(Modifier.width(METRICS_GAP))
                    CpuCell(app.total.cpuPercent, styles.cpuValue)
                }
            }
        }

        if (!isSingle) {
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) {
                Column(
                    modifier =
                        Modifier.fillMaxWidth().background(colors.onSurface.copy(alpha = 0.04f))
                ) {
                    app.procs.forEach { node ->
                        ProcessSubRow(
                            pkg = pkg,
                            proc = node.proc,
                            styles = styles,
                            onClick = { onProcessClick(node.proc) },
                        )
                    }
                }
            }
        }
    }
}

/** 展开后的子进程行，列与表头严格对齐。 */
@Composable
private fun ProcessSubRow(
    pkg: String,
    proc: ProcessSample,
    styles: ProcessRowStyles,
    onClick: () -> Unit,
) {
    val colors = AStopTheme.colors
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = Spacing.Md, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(20.dp))
        AppIcon(packageName = pkg, size = 24.dp)
        Spacer(Modifier.width(8.dp)) // 20 + 24 + 8 = 52dp，与表头精确对齐
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = proc.displayName,
                    style = styles.subProcName,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (proc.frozen) {
                    Spacer(Modifier.width(6.dp))
                    StatusBadge(
                        text = stringResource(R.string.ext_process_frozen_badge),
                        color = colors.warning,
                        size = BadgeSize.Small,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val resKb = proc.residentKb()
                val resText = remember(resKb) { formatCompactKb(resKb) }
                PidCell(proc.pid.toString(), styles.monoBodySmall)
                Spacer(Modifier.weight(1f))
                ResCell(resText, styles.monoBodySmall)
                Spacer(Modifier.width(METRICS_GAP))
                CpuCell(proc.cpuPercent, styles.cpuValue)
            }
        }
    }
}

/** 原生 / 系统进程的平铺行。 */
@Composable
private fun NativeProcessRow(proc: ProcessSample, styles: ProcessRowStyles, onClick: () -> Unit) {
    val colors = AStopTheme.colors
    val shortName = remember(proc.cmdline, proc.name) { proc.shortName() }
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = Spacing.Md, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier.size(40.dp)
                    .clip(NATIVE_ICON_SHAPE)
                    .background(colors.onSurface.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = AStopIcons.terminal.outline,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = shortName,
                    style = styles.nativeName,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (proc.frozen) {
                    Spacer(Modifier.width(6.dp))
                    StatusBadge(
                        text = stringResource(R.string.ext_process_frozen_badge),
                        color = colors.warning,
                        size = BadgeSize.Small,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val resKb = proc.residentKb()
                val resText = remember(resKb) { formatCompactKb(resKb) }
                PidCell(proc.pid.toString(), styles.monoBodySmall)
                Spacer(Modifier.weight(1f))
                ResCell(resText, styles.monoBodySmall)
                Spacer(Modifier.width(METRICS_GAP))
                CpuCell(proc.cpuPercent, styles.cpuValue)
            }
        }
    }
}

/** 底部 48dp 胶囊控制坞：搜索 + 排序 + 分类筛选。 */
@Composable
private fun ProcessSearchFilterDock(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onSearchFocus: () -> Unit,
    sort: ProcessSort,
    onSortChange: (ProcessSort) -> Unit,
    filter: ProcessFilter,
    onFilterChange: (ProcessFilter) -> Unit,
) {
    val colors = AStopTheme.colors
    val focusManager = LocalFocusManager.current
    // 输入框自己持有文字，不从页面状态写回：写回慢一拍会吞掉刚输入的字，也会打断输入法组字
    var tfv by remember {
        mutableStateOf(TextFieldValue(searchQuery, TextRange(searchQuery.length)))
    }

    val sortLabel =
        stringResource(
            when (sort) {
                ProcessSort.CPU -> R.string.ext_process_sort_cpu
                ProcessSort.PSS -> R.string.ext_process_sort_memory
                ProcessSort.NAME -> R.string.ext_process_sort_name
                ProcessSort.PID -> R.string.ext_process_sort_pid
            }
        )
    val filterLabel =
        stringResource(
            when (filter) {
                ProcessFilter.APPS -> R.string.ext_process_filter_apps
                ProcessFilter.NATIVE -> R.string.ext_process_filter_native
                ProcessFilter.ALL -> R.string.ext_process_filter_all
            }
        )

    GlassSurface(modifier = Modifier.fillMaxWidth().height(48.dp), shape = CircleShape) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = tfv,
                onValueChange = { next ->
                    val changed = next.text != tfv.text
                    tfv = next
                    if (changed) onSearchChange(next.text)
                },
                textStyle = AStopTheme.typography.bodySmall.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier =
                    Modifier.weight(1f).fillMaxHeight().onFocusChanged {
                        if (it.isFocused) onSearchFocus()
                    },
                decorationBox = { innerTextField ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                        if (tfv.text.isEmpty()) {
                            Text(
                                text = stringResource(R.string.ext_process_search_hint),
                                style = AStopTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (tfv.text.isNotEmpty()) {
                Box(
                    modifier =
                        Modifier.size(40.dp).clip(CircleShape).clickable {
                            tfv = TextFieldValue("")
                            onSearchChange("")
                            focusManager.clearFocus()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AStopIcons.close.outline,
                        contentDescription = stringResource(R.string.action_clear),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            DockMenu(
                label = sortLabel,
                color = colors.onSurfaceVariant,
                options = SORT_OPTIONS,
                selected = sort,
                onSelect = onSortChange,
            )
            DockMenu(
                label = filterLabel,
                color =
                    if (filter != ProcessFilter.ALL) colors.primary else colors.onSurfaceVariant,
                options = FILTER_OPTIONS,
                selected = filter,
                onSelect = onFilterChange,
            )
        }
    }
}

/** 控制坞里的下拉选择：整个坞高都可点。 */
@Composable
private fun <T> DockMenu(
    label: String,
    color: Color,
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val anchor = rememberLiquidMorphAnchor()
    Box(
        modifier =
            Modifier.fillMaxHeight()
                .clip(Radii.small)
                .clickable(role = Role.DropdownList) { open = true }
                .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier.liquidMorphAnchor(anchor, cornerRadius = 8.dp)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            Text(
                text = label,
                style = AStopTheme.typography.label,
                color = color,
                maxLines = 1,
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = AStopIcons.chevronDown.outline,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp).rotate(if (open) 0f else 180f),
            )
        }
        GlassDropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            anchor = anchor,
        ) {
            options.forEach { (option, res) ->
                GlassDropdownMenuItem(
                    text = stringResource(res),
                    isSelected = selected == option,
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}
