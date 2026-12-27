package com.zeaolv.astop.ui.diagnostics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.ChipGroup
import com.zeaolv.astop.designsystem.components.FilterChip
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.IconTile
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.SearchField
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.SwitchRow
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.LogLevel
import com.zeaolv.astop.sdk.LogSubject
import com.zeaolv.astop.sdk.LogSubjectKind
import com.zeaolv.astop.ui.common.AppIcon
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.listItemMotion
import com.zeaolv.astop.ui.common.rememberAppLabel
import com.zeaolv.astop.ui.common.rememberDateTime
import com.zeaolv.astop.ui.common.stackEffect
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 当天显示 HH:mm:ss，跨天显示 MM-dd。 */
@Composable
private fun rememberSubjectTime(instant: Instant): String =
    remember(instant) {
        val zone = ZoneId.systemDefault()
        val day = instant.atZone(zone).toLocalDate()
        val pattern = if (day == LocalDate.now(zone)) "HH:mm:ss" else "MM-dd"
        DateTimeFormatter.ofPattern(pattern).withZone(zone).format(instant)
    }

/** 未知类别原样显示；`ext.<id>` 显示为"扩展 · id"。 */
@Composable
internal fun logCategoryName(category: String): String =
    when {
        category == "freezer" -> stringResource(R.string.log_cat_freezer)
        category == "license" -> stringResource(R.string.log_cat_license)
        category == "daemon" -> stringResource(R.string.log_cat_daemon)
        category == "kevent" -> stringResource(R.string.log_cat_kevent)
        category == "ext" -> stringResource(R.string.log_cat_ext)
        category.startsWith("ext.") ->
            stringResource(R.string.log_cat_ext_named, category.removePrefix("ext."))
        else -> category
    }

private fun logCategoryIcon(category: String): ImageVector =
    when {
        category == "freezer" -> AStopIcons.shield.outline
        category == "license" -> AStopIcons.key.outline
        category == "daemon" -> AStopIcons.server.outline
        category == "kevent" -> AStopIcons.cpu.outline
        category == "ext" || category.startsWith("ext.") -> AStopIcons.extensions.outline
        else -> AStopIcons.log.outline
    }

private fun logCategoryTint(category: String): Color =
    when {
        category == "freezer" -> TileColors.Blue
        category == "license" -> TileColors.Orange
        category == "daemon" -> TileColors.Teal
        category == "kevent" -> TileColors.Indigo
        category == "ext" || category.startsWith("ext.") -> TileColors.Purple
        else -> TileColors.Gray
    }

@Composable
private fun levelLabel(level: LogLevel): String =
    stringResource(
        when (level) {
            LogLevel.INFO -> R.string.log_level_info
            LogLevel.WARN -> R.string.log_level_warn
            LogLevel.ERROR -> R.string.log_level_error
        }
    )

@Composable
private fun levelTint(level: LogLevel): Color =
    when (level) {
        LogLevel.INFO -> AStopTheme.colors.info
        LogLevel.WARN -> AStopTheme.colors.warning
        LogLevel.ERROR -> AStopTheme.colors.danger
    }

/** 按应用 / 系统类别列出日志主体，不显示正文；清空日志需二次确认。 */
@Composable
fun LogSubjectsScreen(
    vm: LogSubjectsViewModel,
    onBack: () -> Unit,
    onOpenSubject: (LogSubject) -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    // 可见时刷新并订阅新日志，不可见时订阅随协程取消
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, vm) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.watch() }
    }
    val subjects = state.visible
    val listState = rememberLazyListState()
    val reduced = AStopTheme.motion.reduced
    PageScaffold(
        stringResource(R.string.diag_logs),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
        actions = {
            GlassIconButton(
                AStopIcons.delete.outline,
                stringResource(R.string.diag_logs_clear),
                { confirmClear = true },
            )
        },
    ) { padding ->
        PageList(padding, state = listState) {
            item(key = "tabs", contentType = "segmented") {
                SegmentedControl(
                    options =
                        listOf(
                            stringResource(R.string.log_tab_all),
                            stringResource(R.string.log_tab_app),
                            stringResource(R.string.log_tab_system),
                        ),
                    selectedIndex = state.tab.ordinal,
                    onSelect = { vm.setTab(LogSubjectTab.entries[it]) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (state.loading && state.subjects.isEmpty()) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
            }
            if (!state.loading && subjects.isEmpty()) {
                item(key = "empty", contentType = "card") {
                    EmptyHint(stringResource(R.string.diag_logs_empty))
                }
            }
            items(subjects.size, key = { subjects[it].stableKey() }, contentType = { "subject" }) {
                val subject = subjects[it]
                GroupCard(
                    listItemMotion(reduced)
                        .stackEffect(listState, subject.stableKey(), it, !reduced)
                ) {
                    SubjectRow(subject, onClick = { onOpenSubject(subject) })
                }
            }
        }
    }
    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.diag_logs_clear),
            text = stringResource(R.string.diag_logs_clear_text),
            confirmText = stringResource(R.string.action_delete),
            danger = true,
            onConfirm = {
                confirmClear = false
                vm.clear()
            },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun SubjectRow(subject: LogSubject, onClick: () -> Unit) {
    val key = subject.key
    val category = subject.category
    val title: String
    val subtitle: String?
    if (subject.kind == LogSubjectKind.APP && key != null) {
        title = rememberAppLabel(key.packageName)
        subtitle = key.packageName
    } else {
        title = logCategoryName(category.orEmpty())
        subtitle = null
    }
    ListRow(
        title = title,
        subtitle = subtitle,
        leading = {
            if (subject.kind == LogSubjectKind.APP && key != null) {
                AppIcon(key, 40.dp)
            } else {
                IconTile(
                    logCategoryIcon(category.orEmpty()),
                    logCategoryTint(category.orEmpty()),
                    size = 40.dp,
                )
            }
        },
        trailing = {
            if (key != null && key.userId != 0) {
                StatusBadge(
                    text = stringResource(R.string.apps_user_badge, key.userId),
                    color = AStopTheme.colors.primary,
                    size = BadgeSize.Small,
                )
                Spacer(Modifier.size(Spacing.Xs))
            }
            Column(horizontalAlignment = Alignment.End) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                ) {
                    if (subject.maxLevel != LogLevel.INFO) {
                        Box8(levelTint(subject.maxLevel))
                    }
                    StatusBadge(
                        text = if (subject.count > 99) "99+" else subject.count.toString(),
                        color = AStopTheme.colors.onSurfaceVariant,
                        size = BadgeSize.Small,
                    )
                }
                Text(
                    rememberSubjectTime(subject.lastTime),
                    style = AStopTheme.typography.label,
                    color = AStopTheme.colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.Xs),
                )
            }
        },
        showChevron = true,
        onClick = onClick,
    )
}

@Composable
private fun Box8(color: Color) {
    Box(Modifier.size(8.dp).background(color, CircleShape))
}

/** 日志二级页：支持级别与关键字筛选、游标分页、实时追加；[key] 为 null 时看系统类别 [category]。 */
@Composable
fun LogDetailScreen(vm: LogDetailViewModel, key: AppKey?, category: String?, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val title =
        if (key != null) rememberAppLabel(key.packageName) else logCategoryName(category.orEmpty())
    val listState = rememberLazyListState()
    val reduced = AStopTheme.motion.reduced
    PageScaffold(
        title,
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
    ) { padding ->
        PageList(padding, state = listState) {
            item(key = "filters", contentType = "card") {
                GroupCard {
                    SearchField(
                        query = state.query,
                        onQueryChange = vm::setQuery,
                        placeholder = stringResource(R.string.apps_search_hint),
                        modifier =
                            Modifier.fillMaxWidth()
                                .padding(horizontal = Spacing.Lg, vertical = Spacing.Xs),
                        onClear = { vm.setQuery("") },
                    )
                    ChipGroup(
                        Modifier.padding(vertical = Spacing.Xs),
                        contentPadding = PaddingValues(horizontal = Spacing.Lg),
                    ) {
                        LogLevel.entries.forEach { level ->
                            FilterChip(
                                text = levelLabel(level),
                                selected = state.minLevel == level,
                                onClick = { vm.setLevel(level) },
                            )
                        }
                    }
                    SwitchRow(
                        stringResource(R.string.diag_logs_tail),
                        state.tailing,
                        vm::setTailing,
                    )
                }
            }
            if (state.loading && state.items.isEmpty()) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
            }
            if (!state.loading && state.items.isEmpty()) {
                item(key = "empty", contentType = "card") {
                    EmptyHint(stringResource(R.string.diag_logs_empty))
                }
            }
            items(
                state.items.size,
                key = { "log-${state.items[it].id}" },
                contentType = { "log" },
            ) {
                val e = state.items[it]
                LogEntryCard(
                    text = e.text,
                    time = rememberDateTime(e.time),
                    level = e.level,
                    modifier =
                        listItemMotion(reduced).stackEffect(listState, "log-${e.id}", it, !reduced),
                )
            }
            if (!state.endReached && state.items.isNotEmpty()) {
                item(key = "more", contentType = "loading") {
                    LaunchedEffect(state.items.size) { vm.loadMore() }
                    LoadingBox()
                }
            }
        }
    }
}

@Composable
private fun LogEntryCard(text: String, time: String, level: LogLevel, modifier: Modifier) {
    AStopCard(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            StatusBadge(levelLabel(level), levelTint(level), size = BadgeSize.Small)
            Text(
                text = time,
                style = AStopTheme.typography.label,
                color = AStopTheme.colors.onSurfaceVariant,
            )
        }
        Text(
            text = text,
            style = AStopTheme.typography.body,
            color = AStopTheme.colors.onSurface,
            modifier = Modifier.padding(top = Spacing.Xs),
        )
    }
}
