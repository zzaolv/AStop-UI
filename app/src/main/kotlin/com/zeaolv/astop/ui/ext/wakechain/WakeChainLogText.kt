package com.zeaolv.astop.ui.ext.wakechain

import android.content.res.Resources
import androidx.annotation.StringRes
import com.zeaolv.astop.R
import com.zeaolv.astop.ui.common.logString

/**
 * 渲染扩展 `wakechain` 的用户日志（键以 `wakechain.` 开头），不认识的键返回 null；文案在 `strings_ext_wakechain.xml`，参数按名从
 * [args] 取：
 * - `wakechain.mode_set`：`mode`（allow / restrict / strict）；
 * - `wakechain.rule_saved`、`wakechain.rule_deleted`：`effect`（allow / deny）、`source`（user / model）；
 * - `wakechain.bypass_detected`：`count`；其余键无参数。
 */
internal fun renderWakeChainLog(
    res: Resources,
    textKey: String,
    args: Map<String, String>,
): String? =
    when (textKey) {
        "wakechain.mode_set" ->
            res.getString(
                when (args["mode"]) {
                    "restrict" -> R.string.ext_wakechain_log_mode_restrict
                    "strict" -> R.string.ext_wakechain_log_mode_strict
                    else -> R.string.ext_wakechain_log_mode_allow
                }
            )
        "wakechain.rule_saved" ->
            ruleLog(
                res,
                args,
                R.string.ext_wakechain_log_rule_saved_deny,
                R.string.ext_wakechain_log_rule_saved_allow,
            )
        "wakechain.rule_deleted" ->
            ruleLog(
                res,
                args,
                R.string.ext_wakechain_log_rule_deleted_deny,
                R.string.ext_wakechain_log_rule_deleted_allow,
            )
        "wakechain.rule_undone" -> res.getString(R.string.ext_wakechain_log_rule_undone)
        "wakechain.paused_safe_mode" -> res.getString(R.string.ext_wakechain_log_paused)
        "wakechain.resumed" -> res.getString(R.string.ext_wakechain_log_resumed)
        "wakechain.probe_sync_stalled" -> res.getString(R.string.ext_wakechain_log_sync_stalled)
        "wakechain.bypass_detected" ->
            res.logString(R.string.ext_wakechain_log_bypass, args, "count")
        else -> null
    }

/** 按效果选文案，来源（你 / 智能助手）作为参数。 */
private fun ruleLog(
    res: Resources,
    args: Map<String, String>,
    @StringRes deny: Int,
    @StringRes allow: Int,
): String {
    val source =
        res.getString(
            if (args["source"] == "model") R.string.ext_wakechain_log_source_model
            else R.string.ext_wakechain_log_source_user
        )
    return res.getString(if (args["effect"] == "allow") allow else deny, source)
}
