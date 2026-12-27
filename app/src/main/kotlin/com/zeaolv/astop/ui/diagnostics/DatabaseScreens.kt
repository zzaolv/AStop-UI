package com.zeaolv.astop.ui.diagnostics

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopBottomSheet
import com.zeaolv.astop.designsystem.components.AStopDialog
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.CollapsibleSection
import com.zeaolv.astop.designsystem.components.GlassIconButton
import com.zeaolv.astop.designsystem.components.InsetPanel
import com.zeaolv.astop.designsystem.components.MetricText
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Motion
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.sdk.DatabaseFile
import com.zeaolv.astop.sdk.DatabaseMaintainResult
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.CheckRow as CheckboxRow
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.rememberBytes
import java.util.Locale
import kotlinx.coroutines.delay

private const val STEP_INTERVAL_MS = 1_400L

/** 每个懒加载项里放的数据表行数。 */
private const val TABLE_CHUNK = 10
private const val FADE_IN_MS = 400
private const val FADE_OUT_MS = 200

/** 数据表的展示行：行数预先格式化好。 */
private data class TableLine(val name: String, val rowsText: String)

/** 库角色说明；未知库返回 null，界面显示原名。 */
@StringRes
internal fun dbNameRes(db: String): Int? =
    when (db) {
        "core" -> R.string.diagv4_dbname_core
        "usage" -> R.string.diagv4_dbname_usage
        else -> null
    }

/** 可清理项名称；未知 id 返回 null，界面显示 id。 */
@StringRes
internal fun purgeNameRes(id: String): Int? =
    when (id) {
        "logs" -> R.string.diagv4_purge_logs
        "timeline" -> R.string.diagv4_purge_timeline
        "daily_stats" -> R.string.diagv4_purge_daily_stats
        "reports" -> R.string.diagv4_purge_reports
        else -> null
    }

@Composable
private fun dbLabel(db: String): String = dbNameRes(db)?.let { stringResource(it) } ?: db

private val EXTRA_DB_COLORS =
    listOf(TileColors.Purple, TileColors.Orange, TileColors.Pink, TileColors.Green)

/** 各库在分布条与图例里的颜色：core 青、usage 蓝，其余按序取色。 */
private fun dbColor(name: String, index: Int): Color =
    when (name) {
        "core" -> TileColors.Teal
        "usage" -> TileColors.Blue
        else -> EXTRA_DB_COLORS[index % EXTRA_DB_COLORS.size]
    }

/** 数据库状态与整理：整理走底部抽屉，进行中显示动画，完成弹结果。 */
@Composable
fun DatabaseScreen(vm: DatabaseViewModel, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var expandedDbs by rememberSaveable { mutableStateOf(listOf<String>()) }
    val tableChunks =
        remember(state.stats) {
            state.stats?.files.orEmpty().associate { f ->
                f.name to
                    f.tables
                        .sortedByDescending { it.rows }
                        .map { TableLine(it.name, formatCount(it.rows)) }
                        .chunked(TABLE_CHUNK)
            }
        }
    val motion = AStopTheme.motion
    PageScaffold(
        stringResource(R.string.diagv4_db_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
        actions = {
            GlassIconButton(
                AStopIcons.refresh.outline,
                stringResource(R.string.action_refresh),
                { vm.refresh() },
                enabled = !state.loading && !state.maintaining,
            )
        },
    ) { padding ->
        PageList(padding) {
            val stats = state.stats
            when {
                stats == null && state.loading ->
                    item(key = "loading", contentType = "loading") { LoadingBox() }
                stats == null ->
                    item(key = "unreachable", contentType = "notice") {
                        NoticeCard(
                            stringResource(R.string.diagv4_unreachable),
                            tint = AStopTheme.colors.danger,
                        )
                    }
                stats.files.isEmpty() ->
                    item(key = "empty", contentType = "card") {
                        EmptyHint(stringResource(R.string.diagv4_db_empty))
                    }
                else -> {
                    item(key = "overview", contentType = "card") {
                        OverviewCard(stats.files, !state.maintaining, vm::openSheet)
                    }
                    databaseCards(stats.files, tableChunks, expandedDbs, motion) { name ->
                        expandedDbs =
                            if (name in expandedDbs) expandedDbs - name else expandedDbs + name
                    }
                }
            }
        }
    }
    if (state.sheetOpen) CleanSheet(state, vm)
    if (state.confirming)
        ConfirmDialog(
            title = stringResource(R.string.diagv4_confirm_title),
            text =
                stringResource(
                    R.string.diagv4_confirm_text,
                    state.purgeIds.size,
                    state.purgeRows,
                ),
            confirmText = stringResource(R.string.diagv4_confirm_action),
            onConfirm = vm::confirmStart,
            onDismiss = vm::dismissConfirm,
            danger = true,
        )
    if (state.maintaining) MaintainingDialog(state.maintainPurgeRows > 0)
    state.result?.let { ResultDialog(it, vm::dismissResult) }
}

private fun LazyListScope.databaseCards(
    files: List<DatabaseFile>,
    tableChunks: Map<String, List<List<TableLine>>>,
    expandedDbs: List<String>,
    motion: Motion,
    onToggle: (String) -> Unit,
) {
    files.forEachIndexed { i, f ->
        val expanded = f.name in expandedDbs
        item(key = "db-${f.name}", contentType = "card") {
            Box(itemMotion(motion)) {
                DatabaseCard(f, dbColor(f.name, i), expanded) { onToggle(f.name) }
            }
        }
        if (expanded) {
            tableChunks[f.name].orEmpty().forEachIndexed { n, lines ->
                item(key = "db-${f.name}-tables-$n", contentType = "tables") {
                    TableChunkCard(lines, itemMotion(motion))
                }
            }
        }
    }
}

/** 列表项淡入淡出与位移动画；系统"移除动画"时不加。 */
private fun LazyItemScope.itemMotion(motion: Motion): Modifier =
    if (motion.reduced) {
        Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = null)
    } else {
        Modifier.animateItem(
            fadeInSpec = tween(FADE_IN_MS, easing = LinearOutSlowInEasing),
            fadeOutSpec = tween(FADE_OUT_MS),
            placementSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
        )
    }

@Composable
private fun TableChunkCard(lines: List<TableLine>, modifier: Modifier = Modifier) {
    val colors = AStopTheme.colors
    GroupCard(modifier) {
        CardBody {
            lines.forEach { t ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                ) {
                    Text(
                        t.name,
                        style = AStopTheme.typography.bodySmall,
                        color = colors.onSurface,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.diagv4_db_table_rows, t.rowsText),
                        style = AStopTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewCard(files: List<DatabaseFile>, canClean: Boolean, onClean: () -> Unit) {
    val colors = AStopTheme.colors
    val total = files.sumOf { it.totalBytes }
    val reclaimable = files.sumOf { it.reclaimableBytes }
    GroupCard(title = stringResource(R.string.diagv4_db_overview)) {
        CardBody {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.diagv4_db_total),
                        style = AStopTheme.typography.label,
                        color = colors.onSurfaceVariant,
                    )
                    MetricText(rememberBytes(total))
                }
                PrimaryButton(
                    stringResource(R.string.diagv4_db_organize),
                    onClean,
                    enabled = canClean,
                    icon = AStopIcons.database.outline,
                    compact = true,
                )
            }
            if (reclaimable > 0)
                StatusBadge(
                    stringResource(R.string.diagv4_db_reclaimable, rememberBytes(reclaimable)),
                    colors.success,
                    size = BadgeSize.Small,
                )
            if (total > 0) {
                Text(
                    stringResource(R.string.diagv4_db_distribution),
                    style = AStopTheme.typography.label,
                    color = colors.onSurfaceVariant,
                )
                Row(
                    Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    files.forEachIndexed { i, f ->
                        val share = (f.totalBytes.toFloat() / total).coerceAtLeast(MIN_BAR_SHARE)
                        Box(Modifier.weight(share).height(8.dp).background(dbColor(f.name, i)))
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                    verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
                ) {
                    files.forEachIndexed { i, f ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                Modifier.size(8.dp).clip(CircleShape).background(dbColor(f.name, i))
                            )
                            Text(
                                "${f.name} (${percentText(f.totalBytes, total)})",
                                style = AStopTheme.typography.label,
                                color = colors.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 分布条每段的最小占比，避免极小的库看不见。 */
private const val MIN_BAR_SHARE = 0.01f

internal fun percentText(part: Long, total: Long): String =
    if (total <= 0) "0.0%" else String.format(Locale.US, "%.1f%%", part * 100.0 / total)

@Composable
private fun DatabaseCard(
    file: DatabaseFile,
    accent: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val colors = AStopTheme.colors
    GroupCard {
        CardBody {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                Text(
                    file.path.substringAfterLast('/').ifEmpty { file.name },
                    style = AStopTheme.typography.titleSmall,
                    color = colors.onSurface,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f, fill = false),
                )
                StatusBadge(dbLabel(file.name), accent, size = BadgeSize.Small)
            }
            Text(
                file.path,
                style = AStopTheme.typography.label,
                color = colors.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                StatusBadge(
                    stringResource(R.string.diagv4_db_total_size, rememberBytes(file.totalBytes)),
                    colors.primary,
                    size = BadgeSize.Small,
                )
                if (file.reclaimableBytes > 0)
                    StatusBadge(
                        stringResource(
                            R.string.diagv4_db_reclaimable,
                            rememberBytes(file.reclaimableBytes),
                        ),
                        colors.success,
                        size = BadgeSize.Small,
                    )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                SizeChip(R.string.diagv4_db_file_main, file.mainBytes, Modifier.weight(1f))
                SizeChip(R.string.diagv4_db_file_wal, file.walBytes, Modifier.weight(1f))
                SizeChip(R.string.diagv4_db_file_shm, file.shmBytes, Modifier.weight(1f))
            }
            Text(
                stringResource(
                    R.string.diagv4_db_page_info,
                    "${file.pageSize / 1024} KB",
                    formatCount(file.pageCount),
                    formatCount(file.freelistCount),
                ),
                style = AStopTheme.typography.label,
                color = colors.onSurfaceVariant,
            )
            if (file.tables.isNotEmpty())
                CollapsibleSection(
                    title = stringResource(R.string.diagv4_db_tables, file.tables.size),
                    expanded = expanded,
                    onToggle = onToggle,
                ) {}
        }
    }
}

@Composable
private fun SizeChip(@StringRes label: Int, bytes: Long, modifier: Modifier = Modifier) {
    InsetPanel(modifier, contentPadding = PaddingValues(Spacing.Sm)) {
        Text(
            stringResource(label),
            style = AStopTheme.typography.label,
            color = AStopTheme.colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            rememberBytes(bytes),
            style = AStopTheme.typography.bodySmall,
            color = AStopTheme.colors.onSurface,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CleanSheet(state: DatabaseUiState, vm: DatabaseViewModel) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val modes = CleanMode.entries
    val purgeRows = state.purgeRows
    val base = rememberBytes(state.baseReclaimBytes)
    AStopBottomSheet(onDismissRequest = vm::closeSheet, sheetState = sheetState) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.Lg)
                    .padding(bottom = Spacing.Xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            Text(
                stringResource(R.string.diagv4_sheet_title),
                style = AStopTheme.typography.title,
                color = AStopTheme.colors.onSurface,
            )
            SegmentedControl(
                options =
                    modes.map {
                        stringResource(
                            when (it) {
                                CleanMode.LOSSLESS -> R.string.diagv4_mode_lossless
                                CleanMode.DEEP -> R.string.diagv4_mode_deep
                                CleanMode.CUSTOM -> R.string.diagv4_mode_custom
                            }
                        )
                    },
                selectedIndex = state.mode.ordinal,
                onSelect = { vm.setMode(modes[it]) },
            )
            NoticeCard(
                when {
                    state.mode == CleanMode.LOSSLESS ->
                        stringResource(R.string.diagv4_est_lossless, base)
                    state.purgeIds.isEmpty() -> stringResource(R.string.diagv4_purge_none_selected)
                    else -> stringResource(R.string.diagv4_est_purge, base, purgeRows)
                },
                icon = AStopIcons.database.outline,
                tint = AStopTheme.colors.primary,
            )
            BodyText(
                stringResource(
                    when (state.mode) {
                        CleanMode.LOSSLESS -> R.string.diagv4_mode_lossless_desc
                        CleanMode.DEEP -> R.string.diagv4_mode_deep_desc
                        CleanMode.CUSTOM -> R.string.diagv4_mode_custom_desc
                    }
                )
            )
            if (state.mode == CleanMode.CUSTOM) PurgeChecklist(state, vm)
            if (state.mode != CleanMode.LOSSLESS)
                NoticeCard(
                    stringResource(R.string.diagv4_protected_tip),
                    icon = AStopIcons.lock.outline,
                    tint = AStopTheme.colors.onSurfaceVariant,
                )
            CardActions {
                PrimaryButton(
                    stringResource(R.string.diagv4_start),
                    vm::requestStart,
                    enabled = !state.maintaining,
                    icon = AStopIcons.database.outline,
                )
            }
        }
    }
}

@Composable
private fun PurgeChecklist(state: DatabaseUiState, vm: DatabaseViewModel) {
    val targets = state.stats?.purgeTargets.orEmpty()
    targets
        .groupBy { it.db }
        .forEach { (db, items) ->
            GroupCard(title = dbLabel(db)) {
                items.forEach { t ->
                    CheckboxRow(
                        title = purgeNameRes(t.id)?.let { stringResource(it) } ?: t.id,
                        subtitle =
                            stringResource(R.string.diagv4_db_table_rows, formatCount(t.rows)),
                        checked = t.id in state.selected,
                        onCheckedChange = { vm.toggleTarget(t.id) },
                    )
                }
            }
        }
}

/** 整理中动画：不可关闭，图标匀速旋转，步骤文字每 1.4 秒轮换；系统"移除动画"时图标静止、无进度条，只轮换文字。 */
@Composable
private fun MaintainingDialog(withPurge: Boolean) {
    val reduced = AStopTheme.motion.reduced
    val steps =
        listOfNotNull(
            R.string.diagv4_step_prepare,
            if (withPurge) R.string.diagv4_step_purge else null,
            R.string.diagv4_step_check,
            R.string.diagv4_step_vacuum,
            R.string.diagv4_step_stats,
        )
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(steps.size) {
        while (true) {
            delay(STEP_INTERVAL_MS)
            index = (index + 1) % steps.size
        }
    }
    val angle by
        rememberInfiniteTransition(label = "maintain-spin")
            .animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec =
                    infiniteRepeatable(tween(2_200, easing = LinearEasing), RepeatMode.Restart),
                label = "maintain-angle",
            )
    AStopDialog(
        onDismissRequest = {},
        title = stringResource(R.string.diagv4_working_title),
        confirmButton = {},
        text = {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.Md),
            ) {
                Icon(
                    AStopIcons.refresh.outline,
                    contentDescription = null,
                    tint = AStopTheme.colors.primary,
                    modifier =
                        Modifier.size(44.dp).graphicsLayer {
                            rotationZ = if (reduced) 0f else angle
                        },
                )
                Text(
                    stringResource(steps[index.coerceIn(0, steps.lastIndex)]),
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.primary,
                )
                if (!reduced)
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().clip(CircleShape),
                        color = AStopTheme.colors.primary,
                    )
            }
        },
    )
}

@Composable
private fun ResultDialog(result: DatabaseMaintainResult, onDismiss: () -> Unit) {
    val colors = AStopTheme.colors
    val saved = (result.totalBeforeBytes - result.totalAfterBytes).coerceAtLeast(0)
    AStopDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.diagv4_result_title),
        confirmButton = { PrimaryButton(stringResource(R.string.diagv4_result_ok), onDismiss) },
        text = {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                Text(
                    stringResource(R.string.diagv4_result_saved),
                    style = AStopTheme.typography.label,
                    color = colors.onSurfaceVariant,
                )
                MetricText(countUpBytes(saved), color = colors.success)
                if (result.purgedRows > 0)
                    BodyText(stringResource(R.string.diagv4_result_purged, result.purgedRows))
                if (result.totalBeforeBytes > 0)
                    Text(
                        stringResource(
                            R.string.diagv4_result_change,
                            "${stringResource(R.string.diagv4_result_before)} " +
                                rememberBytes(result.totalBeforeBytes),
                            "${stringResource(R.string.diagv4_result_after)} " +
                                rememberBytes(result.totalAfterBytes),
                        ),
                        style = AStopTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                result.sizes.forEach { s ->
                    InsetPanel {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                dbLabel(s.db),
                                style = AStopTheme.typography.bodySmall,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                stringResource(
                                    R.string.diagv4_result_change,
                                    rememberBytes(s.beforeBytes),
                                    rememberBytes(s.afterBytes),
                                ),
                                style = AStopTheme.typography.label,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
    )
}

/** 字节数从 0 弹簧滚动到 [target]；系统"移除动画"时直接显示目标值。 */
@Composable
private fun countUpBytes(target: Long): String {
    val reduced = AStopTheme.motion.reduced
    val anim = remember(target) { Animatable(if (reduced) target.toFloat() else 0f) }
    LaunchedEffect(target, reduced) {
        if (reduced) anim.snapTo(target.toFloat())
        else
            anim.animateTo(
                target.toFloat(),
                spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow),
            )
    }
    return rememberBytes(anim.value.toLong().coerceIn(0, target))
}
