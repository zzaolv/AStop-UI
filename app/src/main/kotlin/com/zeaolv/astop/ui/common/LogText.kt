package com.zeaolv.astop.ui.common

import android.content.res.Resources
import androidx.annotation.StringRes
import com.zeaolv.astop.R
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.LogTextRenderer
import com.zeaolv.astop.ui.ext.memory.renderMemoryLog
import com.zeaolv.astop.ui.ext.power.renderPowerLog
import com.zeaolv.astop.ui.ext.process.renderProcessLog
import com.zeaolv.astop.ui.ext.wakechain.renderWakeChainLog

/**
 * 渲染用户日志文案（`log.text_key` + `log.args`）：按键的第一段分派，`process.`、`wakechain.`、`power.`、`memory.` 交给对应扩展；
 * 扩展返回 null 或无扩展前缀时查核心文案表；都不认识返回 null，由 core-sdk 回退到"键 {参数}"。 在后台线程调用；[resources]
 * 每次渲染时取，使应用内切换语言后立即生效。
 */
class AppLogTextRenderer(private val resources: () -> Resources) : LogTextRenderer {
    constructor(res: Resources) : this({ res })

    override fun render(textKey: String, args: Map<String, String>, app: AppKey?): String? {
        val res = resources()
        val ext =
            when (textKey.substringBefore('.')) {
                "process" -> renderProcessLog(res, textKey, args)
                "wakechain" -> renderWakeChainLog(res, textKey, args)
                "power" -> renderPowerLog(res, textKey, args)
                "memory" -> renderMemoryLog(res, textKey, args)
                else -> null
            }
        return ext ?: renderCoreLog(res, textKey, args)
    }
}

/**
 * 核心写入的用户日志：`circuit_breaker.suspended` / `.resumed`、`model.freeze_at_adjusted`、`safe_mode.entered`
 * / `.cleared`、`cardless.killed`、`kill_policy.killed`；`reason` 参数只给时间线用，文案不含参数。
 */
internal fun renderCoreLog(res: Resources, textKey: String, args: Map<String, String>): String? {
    val id =
        when (textKey) {
            "circuit_breaker.suspended" -> R.string.log_circuit_breaker_suspended
            "circuit_breaker.resumed" -> R.string.log_circuit_breaker_resumed
            "model.freeze_at_adjusted" -> R.string.log_model_freeze_at_adjusted
            "safe_mode.entered" -> R.string.log_safe_mode_entered
            "safe_mode.cleared" -> R.string.log_safe_mode_cleared
            "cardless.killed" -> R.string.log_cardless_killed
            "kill_policy.killed" -> R.string.log_kill_policy_killed
            else -> return null
        }
    return res.logString(id, args)
}

/** 取文案并按名填入参数：[names] 依次对应 `%1$s`、`%2$s`…；缺少的参数填空串，不抛异常；扩展的渲染函数也用它。 */
internal fun Resources.logString(
    @StringRes id: Int,
    args: Map<String, String>,
    vararg names: String,
): String = getString(id, *Array<Any>(names.size) { args[names[it]].orEmpty() })
