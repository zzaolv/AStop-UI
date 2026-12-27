package com.zeaolv.astop.ui.ext.memory

import androidx.annotation.StringRes
import com.zeaolv.astop.R
import com.zeaolv.astop.sdk.MemorySettings
import com.zeaolv.astop.sdk.MemorySettingsInfo
import com.zeaolv.astop.sdk.ReclaimAction
import com.zeaolv.astop.sdk.ZramDisksizeMode
import com.zeaolv.astop.sdk.ZramSettings
import java.util.Locale

// 与界面无关的纯函数：校验、重建判定、文案键映射。

/** ZRAM 设置各数值的取值范围，以扩展为准（见 memory.proto 配置键表）。 */
internal object ZramRanges {
    val largeRamThresholdGb = 1..64
    val ratioPercent = 1..200
    val swappiness = 0..200
    val bgAppThreshold = 1..100
    val algoSwitchScreenOffSec = 0..3_600
    val algoSwitchCooldownSec = 0..86_400
}

internal object ButlerRanges {
    val runtimeMinutes = 1..120
    val gcCooldownMinutes = 1..120
    val compactionCooldownMinutes = 1..60
}

/** 草稿是否有超范围的值（有则不允许保存，避免被扩展悄悄夹取）。 */
internal fun isSettingsValid(info: MemorySettingsInfo, draft: MemorySettings): Boolean {
    val z = draft.zram
    if (z.disksizeMode == ZramDisksizeMode.FIXED) {
        val min = info.minDisksizeBytes
        val max = info.maxDisksizeBytes
        if (z.disksizeBytes < min || (max > 0 && z.disksizeBytes > max)) return false
    }
    return z.largeRamThresholdGb in ZramRanges.largeRamThresholdGb &&
        z.largeRamRatioPercent in ZramRanges.ratioPercent &&
        z.zstdRatioPercent in ZramRanges.ratioPercent &&
        z.defaultRatioPercent in ZramRanges.ratioPercent &&
        z.swappinessNormal in ZramRanges.swappiness &&
        z.swappinessAggressive in ZramRanges.swappiness &&
        z.bgAppThreshold in ZramRanges.bgAppThreshold &&
        z.bgAppThresholdExit in 0 until z.bgAppThreshold &&
        z.algoSwitchScreenOffSec in ZramRanges.algoSwitchScreenOffSec &&
        z.algoSwitchCooldownSec in ZramRanges.algoSwitchCooldownSec
}

/** 保存是否触发 ZRAM 重建（需确认）：接管开启（含刚打开）且容量或算法相关设置变了；swappiness、阈值、厂商属性等不重建。 */
internal fun triggersZramRebuild(saved: MemorySettings, draft: MemorySettings): Boolean {
    val a = saved.zram
    val b = draft.zram
    if (!b.enabled) return false
    if (!a.enabled) return true
    val sizeChanged =
        a.disksizeMode != b.disksizeMode ||
            (b.disksizeMode == ZramDisksizeMode.FIXED && a.disksizeBytes != b.disksizeBytes) ||
            (b.disksizeMode == ZramDisksizeMode.AUTO &&
                (a.largeRamThresholdGb != b.largeRamThresholdGb ||
                    a.largeRamRatioPercent != b.largeRamRatioPercent ||
                    a.zstdRatioPercent != b.zstdRatioPercent ||
                    a.defaultRatioPercent != b.defaultRatioPercent))
    val algoChanged =
        a.algorithmFollowSystem != b.algorithmFollowSystem ||
            (!b.algorithmFollowSystem &&
                (a.perfAlgorithms.firstOrNull() != b.perfAlgorithms.firstOrNull() ||
                    a.capAlgorithms.firstOrNull() != b.capAlgorithms.firstOrNull()))
    return sizeChanged || algoChanged
}

/** 按草稿估算"按内存比例"的容量（字节）；比例参数未变时直接用扩展给的参考值。 */
internal fun estimateAutoDisksize(
    info: MemorySettingsInfo,
    z: ZramSettings,
    saved: ZramSettings,
): Long {
    val same =
        z.largeRamThresholdGb == saved.largeRamThresholdGb &&
            z.largeRamRatioPercent == saved.largeRamRatioPercent &&
            z.zstdRatioPercent == saved.zstdRatioPercent &&
            z.defaultRatioPercent == saved.defaultRatioPercent
    if (same && info.autoDisksizeBytes > 0) return info.autoDisksizeBytes
    if (info.memTotalKb <= 0) return 0
    val large = info.memTotalKb > z.largeRamThresholdGb.toLong() * 1024 * 1024
    val hasZstd = info.supportedAlgorithms.any { it == "zstd" || it == "zstdn" }
    val percent =
        when {
            large -> z.largeRamRatioPercent
            hasZstd -> z.zstdRatioPercent
            else -> z.defaultRatioPercent
        }
    val raw = info.memTotalKb * 1024 / 100 * percent
    return raw / 4096 * 4096
}

/** 把 [value] 放到首位（偏好算法），其余顺序不变。 */
internal fun moveToFirst(list: List<String>, value: String): List<String> =
    listOf(value) + list.filter { it != value }

/** 选定算法：改为托管，常规与重度都把 [value] 放到首位。 */
internal fun ZramSettings.withAlgorithm(value: String): ZramSettings =
    copy(
        algorithmFollowSystem = false,
        perfAlgorithms = moveToFirst(perfAlgorithms, value),
        capAlgorithms = moveToFirst(capAlgorithms, value),
    )

/** 草稿的算法设置是否与已保存的不同。 */
internal fun algorithmDirty(saved: ZramSettings?, draft: ZramSettings): Boolean =
    saved != null &&
        (saved.algorithmFollowSystem != draft.algorithmFollowSystem ||
            saved.perfAlgorithms != draft.perfAlgorithms ||
            saved.capAlgorithms != draft.capAlgorithms)

/** “当前算法”行显示的值：有未保存的算法改动且两档首选相同时显示所选，否则显示内核正在用的。 */
internal fun algorithmRowValue(
    saved: ZramSettings?,
    draft: ZramSettings,
    current: String,
): String {
    if (!algorithmDirty(saved, draft) || draft.algorithmFollowSystem) return current
    val perf = draft.perfAlgorithms.firstOrNull()
    val cap = draft.capAlgorithms.firstOrNull()
    return if (perf != null && perf == cap) perf else current
}

internal fun driftKinds(drift: String): List<String> =
    drift.split(',').map { it.trim() }.filter { it.isNotEmpty() }

/** 重建 / 接管失败原因的文案；不认识的归为"原因未知"。 */
@StringRes
internal fun memoryReasonRes(reason: String): Int =
    when (reason) {
        "no_device" -> R.string.ext_memory_reason_no_device
        "swapoff_failed" -> R.string.ext_memory_reason_swapoff_failed
        "swapoff_timeout" -> R.string.ext_memory_reason_swapoff_timeout
        "reset_failed" -> R.string.ext_memory_reason_reset_failed
        "swapon_failed" -> R.string.ext_memory_reason_swapon_failed
        "low_memory" -> R.string.ext_memory_reason_low_memory
        else -> R.string.ext_memory_reason_unknown
    }

@StringRes
internal fun memoryDriftKindRes(kind: String): Int =
    when (kind) {
        "reset" -> R.string.ext_memory_drift_reset
        "disksize" -> R.string.ext_memory_drift_disksize
        "algorithm" -> R.string.ext_memory_drift_algorithm
        "swappiness" -> R.string.ext_memory_drift_swappiness
        else -> R.string.ext_memory_drift_unknown
    }

@StringRes
internal fun memoryActionRes(action: ReclaimAction): Int =
    when (action) {
        ReclaimAction.FILE -> R.string.ext_memory_action_file
        ReclaimAction.ANON -> R.string.ext_memory_action_anon
        ReclaimAction.FULL -> R.string.ext_memory_action_full
        ReclaimAction.INACTIVE -> R.string.ext_memory_action_inactive
        ReclaimAction.TRIM -> R.string.ext_memory_action_trim
        ReclaimAction.GC -> R.string.ext_memory_action_gc
    }

/** 日志动作键（file/anon/full/inactive）的文案；不认识的当作整理。 */
@StringRes
internal fun memoryLogReclaimRes(action: String): Int =
    when (action) {
        "file" -> R.string.ext_memory_log_reclaimed_file
        "anon" -> R.string.ext_memory_log_reclaimed_anon
        "inactive" -> R.string.ext_memory_log_reclaimed_inactive
        else -> R.string.ext_memory_log_reclaimed_full
    }

/** 不依赖 Context 的字节数格式（日志渲染只有 Resources）：< 1 MB 用 KB，< 1 GB 用 MB，否则 GB；无法解析返回空串。 */
internal fun formatBytesPlain(raw: String?, locale: Locale): String {
    val bytes = raw?.trim()?.toLongOrNull() ?: return ""
    val b = bytes.coerceAtLeast(0)
    return when {
        b < 1L shl 20 -> String.format(locale, "%d KB", b / 1024)
        b < 1L shl 30 -> String.format(locale, "%.1f MB", b / (1024.0 * 1024))
        else -> String.format(locale, "%.2f GB", b / (1024.0 * 1024 * 1024))
    }
}
