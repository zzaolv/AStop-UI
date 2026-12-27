package com.zeaolv.astop.ui.ext.power

import android.content.res.Resources
import com.zeaolv.astop.R
import com.zeaolv.astop.ui.common.logString

/**
 * 渲染扩展 `power` 的用户日志（键以 `power.` 开头），不认识的键返回 null；文案在 `strings_ext_power.xml`，参数按名从 [args] 取：
 * `power.drain_fast` 用 `drop`（下降百分点）、`seconds`、`level`、`watts`；`power.multiplier_learned` 用
 * `voltage`、`current`。
 */
internal fun renderPowerLog(res: Resources, textKey: String, args: Map<String, String>): String? =
    when (textKey) {
        "power.drain_fast" ->
            res.logString(
                R.string.ext_power_log_drain_fast,
                args,
                "drop",
                "seconds",
                "level",
                "watts",
            )
        "power.multiplier_learned" ->
            res.logString(R.string.ext_power_log_multiplier_learned, args, "voltage", "current")
        "power.battery_unreadable" -> res.logString(R.string.ext_power_log_battery_unreadable, args)
        "power.storage_unavailable" ->
            res.logString(R.string.ext_power_log_storage_unavailable, args)
        else -> null
    }
