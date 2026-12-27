package com.zeaolv.astop.ui.ext.process

import android.content.res.Resources
import com.zeaolv.astop.R
import com.zeaolv.astop.ui.common.logString

/**
 * 渲染扩展 `process` 的用户日志（键以 `process.` 开头），不认识的键返回 null；文案在 `strings_ext_process.xml`，参数按名从 [args] 取。
 * `process.killed` 用 `count`（结束进程组的进程数）或 `pid`（单个进程），都没有时用无参文案；`process.force_stopped` 无参数。
 */
internal fun renderProcessLog(res: Resources, textKey: String, args: Map<String, String>): String? =
    when (textKey) {
        "process.killed" ->
            when {
                !args["count"].isNullOrEmpty() ->
                    res.logString(R.string.ext_process_log_killed_group, args, "count")
                !args["pid"].isNullOrEmpty() ->
                    res.logString(R.string.ext_process_log_killed, args, "pid")
                else -> res.getString(R.string.ext_process_log_killed_plain)
            }
        "process.force_stopped" -> res.getString(R.string.ext_process_log_force_stopped)
        else -> null
    }
