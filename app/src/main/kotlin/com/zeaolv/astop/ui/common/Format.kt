package com.zeaolv.astop.ui.common

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.zeaolv.astop.R
import java.time.Duration
import java.time.Instant
import java.util.Locale

fun formatBytes(context: Context, bytes: Long): String =
    Formatter.formatShortFileSize(context, bytes.coerceAtLeast(0))

/** 速率：自适应 KB/s、MB/s、GB/s。 */
@Suppress("UNUSED_PARAMETER")
fun formatRate(context: Context, bytesPerSecond: Long): String {
    val kb = bytesPerSecond.coerceAtLeast(0) / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB/s", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2f MB/s", mb)
    return String.format(Locale.US, "%.2f GB/s", mb / 1024.0)
}

fun formatDateTime(context: Context, instant: Instant): String =
    DateUtils.formatDateTime(
        context,
        instant.toEpochMilli(),
        DateUtils.FORMAT_SHOW_DATE or
            DateUtils.FORMAT_SHOW_TIME or
            DateUtils.FORMAT_ABBREV_MONTH or
            DateUtils.FORMAT_SHOW_YEAR,
    )

fun formatTime(context: Context, instant: Instant): String =
    DateUtils.formatDateTime(context, instant.toEpochMilli(), DateUtils.FORMAT_SHOW_TIME)

/** 时长：< 1 分钟显示秒，< 1 小时显示分，否则小时加分。 */
fun formatDuration(context: Context, duration: Duration): String {
    val total = duration.seconds.coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    return when {
        hours > 0 -> context.getString(R.string.duration_hours_minutes, hours, minutes)
        minutes > 0 -> context.getString(R.string.duration_minutes, minutes)
        else -> context.getString(R.string.duration_seconds, total)
    }
}

fun formatPercent(value: Int): String = String.format(Locale.getDefault(), "%d%%", value)

@Composable
fun rememberBytes(bytes: Long): String {
    val context = LocalContext.current
    return remember(context, bytes) { formatBytes(context, bytes) }
}

@Composable
fun rememberDateTime(instant: Instant): String {
    val context = LocalContext.current
    return remember(context, instant) { formatDateTime(context, instant) }
}

@Composable
fun rememberDuration(duration: Duration): String {
    val context = LocalContext.current
    return remember(context, duration) { formatDuration(context, duration) }
}
