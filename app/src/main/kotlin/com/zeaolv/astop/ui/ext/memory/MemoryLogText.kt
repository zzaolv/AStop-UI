package com.zeaolv.astop.ui.ext.memory

import android.content.res.Resources
import com.zeaolv.astop.R

/**
 * 渲染扩展 `memory` 的用户日志（键以 `memory.` 开头），不认识的键返回 null；文案在 `strings_ext_memory.xml`，参数按名从 [args] 取。
 */
internal fun renderMemoryLog(res: Resources, textKey: String, args: Map<String, String>): String? {
    val locale = res.configuration.locales[0]
    return when (textKey) {
        "memory.butler.reclaimed" ->
            res.getString(
                memoryLogReclaimRes(args["action"].orEmpty()),
                formatBytesPlain(args["freed_bytes"], locale),
            )
        "memory.zram.adopted" -> res.getString(R.string.ext_memory_log_adopted)
        "memory.zram.rebuilt" ->
            res.getString(
                R.string.ext_memory_log_rebuilt,
                args["algorithm"].orEmpty(),
                formatBytesPlain(args["disksize_bytes"], locale),
            )
        "memory.zram.rebuild_failed" ->
            res.getString(
                R.string.ext_memory_log_rebuild_failed,
                res.getString(memoryReasonRes(args["reason"].orEmpty())),
            )
        "memory.zram.rebuild_postponed" -> res.getString(R.string.ext_memory_log_rebuild_postponed)
        "memory.zram.takeover_failed" ->
            res.getString(
                R.string.ext_memory_log_takeover_failed,
                res.getString(memoryReasonRes(args["reason"].orEmpty())),
            )
        "memory.zram.drift" ->
            res.getString(
                R.string.ext_memory_log_drift,
                res.getString(memoryDriftKindRes(args["kind"].orEmpty())),
            )
        else -> null
    }
}
