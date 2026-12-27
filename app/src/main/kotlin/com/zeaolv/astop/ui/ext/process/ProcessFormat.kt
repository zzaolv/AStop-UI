package com.zeaolv.astop.ui.ext.process

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AppStatusKind
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppState
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.ProcessApp
import com.zeaolv.astop.sdk.ProcessNode
import com.zeaolv.astop.sdk.ProcessRunState
import com.zeaolv.astop.sdk.ProcessSample
import com.zeaolv.astop.ui.common.formatBytes
import java.util.Locale
import kotlinx.coroutines.delay

internal const val PROCESS_REFRESH_MS = 3_000L

/** 内存（KB）：优先 PSS，采不到用常驻内存。 */
internal fun ProcessSample.memoryKb(): Long = pssKb ?: rssKb

/** 主页"内存"列显示的值（KB）：常驻内存，读不到用 PSS。 */
internal fun ProcessSample.residentKb(): Long = rssKb.takeIf { it > 0L } ?: memoryKb()

internal fun ProcessApp.residentKb(): Long = total.rssKb.takeIf { it > 0L } ?: total.pssKb

/** 原生进程的显示名：去掉可执行文件的目录。 */
internal fun ProcessSample.shortName(): String = displayName.substringAfterLast('/')

@Composable
internal fun rememberKb(kb: Long): String {
    val context = LocalContext.current
    return remember(context, kb) { formatBytes(context, kb * 1024L) }
}

internal fun formatCpu(percent: Float): String =
    String.format(Locale.getDefault(), "%.1f%%", percent)

/** 读不到、1001（未知）或极小值返回 null，界面显示"暂不可用"。 */
internal fun validAdj(adj: Int?): Int? = adj?.takeIf { it != 1001 && it > -10_000 }

/** 去掉用户号后的应用段小于 10000 视为系统应用。 */
internal fun isSystemUid(uid: Int): Boolean = uid % 100_000 < 10_000

@StringRes
internal fun runStateRes(state: ProcessRunState): Int =
    when (state) {
        ProcessRunState.RUNNING -> R.string.ext_process_run_running
        ProcessRunState.SLEEPING -> R.string.ext_process_run_sleeping
        ProcessRunState.DISK_SLEEP -> R.string.ext_process_run_disk_sleep
        ProcessRunState.ZOMBIE -> R.string.ext_process_run_zombie
        ProcessRunState.STOPPED -> R.string.ext_process_run_stopped
        ProcessRunState.IDLE -> R.string.ext_process_run_idle
        ProcessRunState.OTHER -> R.string.ext_process_run_other
    }

@StringRes
internal fun appStateRes(state: AppState, cached: Boolean): Int =
    when (state) {
        AppState.FOREGROUND -> R.string.filter_foreground
        AppState.BACKGROUND ->
            if (cached) R.string.ext_process_state_cached else R.string.filter_background
        AppState.FROZEN -> R.string.filter_frozen
        AppState.NOT_RUNNING -> R.string.ext_process_state_not_running
    }

internal fun appStateKind(state: AppState): AppStatusKind =
    when (state) {
        AppState.FOREGROUND -> AppStatusKind.Foreground
        AppState.BACKGROUND -> AppStatusKind.BackgroundRunning
        AppState.FROZEN -> AppStatusKind.Frozen
        AppState.NOT_RUNNING -> AppStatusKind.NotRunning
    }

@Composable
internal fun ProcessStateBadge(state: AppState, cached: Boolean, modifier: Modifier = Modifier) {
    StatusBadge(
        text = stringResource(appStateRes(state, cached)),
        kind = appStateKind(state),
        modifier = modifier,
        icon = if (state == AppState.FROZEN) AStopIcons.frozen.outline else null,
    )
}

/** 扩展或守护进程不可用类的错误：页面顶部持续提示，而非一闪而过的消息。 */
internal fun isUnavailableError(e: Throwable): Boolean =
    e is CoreException.DaemonUnreachable ||
        e is CoreException.ExtensionNotInstalled ||
        e is CoreException.ExtensionDisabled ||
        e is CoreException.ExtensionUnavailable

/** STARTED 期间轮询：转场开始即拉取一次（`silent = false`），之后每 [PROCESS_REFRESH_MS] 静默刷新；切后台或息屏即停。 */
@Composable
internal fun RefreshWhileVisible(refresh: (silent: Boolean) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val current by rememberUpdatedState(refresh)
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            current(false)
            while (true) {
                delay(PROCESS_REFRESH_MS)
                current(true)
            }
        }
    }
}

internal sealed interface ProcessRow {
    val key: String

    data class Group(val app: ProcessApp, val expanded: Boolean) : ProcessRow {
        override val key: String = "app:${app.key.userId}:${app.key.packageName}"
    }

    data class Child(val app: ProcessApp, val node: ProcessNode) : ProcessRow {
        override val key: String = "proc:${node.proc.pid}"
    }
}

/** 每个应用一行组行，[expanded] 里的应用后面跟其子进程。 */
internal fun processRows(apps: List<ProcessApp>, expanded: Set<AppKey>): List<ProcessRow> {
    val rows = ArrayList<ProcessRow>(apps.size)
    for (app in apps) {
        val open = app.key in expanded
        rows += ProcessRow.Group(app, open)
        if (open) app.procs.mapTo(rows) { ProcessRow.Child(app, it) }
    }
    return rows
}

/** 子进程名：本应用的进程去掉包名前缀，主进程显示包名，其余显示完整进程名。 */
internal fun childProcessName(packageName: String, processName: String): String =
    if (processName.startsWith("$packageName:")) processName.removePrefix(packageName)
    else processName

/** 紧凑内存文本：不足 1GB 用 MB，否则用 GB。 */
internal fun formatCompactKb(kb: Long): String {
    if (kb <= 0L) return "0MB"
    val mb = kb / 1024.0
    return if (mb >= 1024.0) String.format(Locale.getDefault(), "%.2fGB", mb / 1024.0)
    else String.format(Locale.getDefault(), "%.0fMB", mb)
}

/** UID 对应的用户组名：u0_a123 / root / system / radio / shell。 */
internal fun formatUidUserName(uid: Int): String {
    val userId = uid / 100_000
    val appId = uid % 100_000
    return when (appId) {
        0 -> "root"
        1000 -> "system"
        1001 -> "radio"
        2000 -> "shell"
        else -> if (appId >= 10_000) "u${userId}_a${appId - 10_000}" else "uid:$uid"
    }
}
