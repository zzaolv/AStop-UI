package com.zeaolv.astop.ui.ext.wakechain

import androidx.annotation.StringRes
import com.zeaolv.astop.R
import com.zeaolv.astop.sdk.TimeRange
import com.zeaolv.astop.sdk.WakeComponent
import com.zeaolv.astop.sdk.WakeMode
import com.zeaolv.astop.sdk.WakePausedReason
import com.zeaolv.astop.sdk.WakeStatus
import com.zeaolv.astop.sdk.WakeTargetState
import java.time.Clock

internal object WakeReason {
    const val SYSTEM_ROLE = 0x1001
    const val RECENT_INTERACTION = 0x1002
    const val NOTIFICATION = 0x1003
    const val PUSH = 0x1004
    const val SAME_UID = 0x1005
    const val TARGET_FOREGROUND = 0x1006
    const val LAUNCHER = 0x1007
    const val RULE_ALLOW = 0x1008
    const val SAFE_ACTION = 0x1009
    const val DISABLED = 0x100B
    const val SYSTEM_UID = 0x100C
    const val NOT_READY = 0x100D
    const val CRITICAL = 0x100F
    const val TARGET_RUNNING = 0x1010
    const val FOREGROUND_CALLER = 0x1011
    const val MODE_ALLOW = 0x1012
    const val SAFE_MODE = 0x1015
    const val DEFAULT_ALLOW = 0x1016
    const val MODE_DENY = 0x2001
    const val RULE_DENY = 0x2004
    const val DEFAULT_DENY = 0x200C
}

/** 原因码 -> 一句话结果（只写结果，不写内部名）；不认识的码按放行 / 拦截给通用文案。 */
@StringRes
internal fun wakeResultRes(code: Int, blocked: Boolean): Int =
    when (code) {
        WakeReason.SYSTEM_ROLE -> R.string.ext_wakechain_result_system_role
        WakeReason.RECENT_INTERACTION -> R.string.ext_wakechain_result_recent
        WakeReason.NOTIFICATION -> R.string.ext_wakechain_result_notification
        WakeReason.PUSH -> R.string.ext_wakechain_result_push
        WakeReason.SAME_UID -> R.string.ext_wakechain_result_self
        WakeReason.TARGET_FOREGROUND -> R.string.ext_wakechain_result_target_foreground
        WakeReason.LAUNCHER -> R.string.ext_wakechain_result_launcher
        WakeReason.RULE_ALLOW -> R.string.ext_wakechain_result_rule_allow
        WakeReason.SAFE_ACTION -> R.string.ext_wakechain_result_safe_action
        WakeReason.DISABLED -> R.string.ext_wakechain_result_disabled
        WakeReason.SYSTEM_UID -> R.string.ext_wakechain_result_system_app
        WakeReason.NOT_READY -> R.string.ext_wakechain_result_not_ready
        WakeReason.CRITICAL -> R.string.ext_wakechain_result_critical
        WakeReason.TARGET_RUNNING -> R.string.ext_wakechain_result_target_running
        WakeReason.FOREGROUND_CALLER -> R.string.ext_wakechain_result_foreground_caller
        WakeReason.MODE_ALLOW -> R.string.ext_wakechain_result_mode_allow
        WakeReason.SAFE_MODE -> R.string.ext_wakechain_result_paused
        WakeReason.DEFAULT_ALLOW -> R.string.ext_wakechain_result_default_allow
        WakeReason.MODE_DENY -> R.string.ext_wakechain_result_mode_deny
        WakeReason.RULE_DENY -> R.string.ext_wakechain_result_rule_deny
        WakeReason.DEFAULT_DENY -> R.string.ext_wakechain_result_default_deny
        else ->
            if (blocked) R.string.ext_wakechain_result_blocked
            else R.string.ext_wakechain_result_allowed
    }

@StringRes
internal fun wakeComponentRes(c: WakeComponent?): Int =
    when (c) {
        WakeComponent.ACTIVITY -> R.string.ext_wakechain_component_activity
        WakeComponent.SERVICE -> R.string.ext_wakechain_component_service
        WakeComponent.BROADCAST -> R.string.ext_wakechain_component_broadcast
        WakeComponent.PROVIDER -> R.string.ext_wakechain_component_provider
        null -> R.string.ext_wakechain_component_any
    }

@StringRes
internal fun wakeModeRes(m: WakeMode): Int =
    when (m) {
        WakeMode.ALLOW -> R.string.ext_wakechain_mode_allow
        WakeMode.RESTRICT -> R.string.ext_wakechain_mode_restrict
        WakeMode.STRICT -> R.string.ext_wakechain_mode_strict
    }

@StringRes
internal fun wakeModeHintRes(m: WakeMode): Int =
    when (m) {
        WakeMode.ALLOW -> R.string.ext_wakechain_mode_allow_hint
        WakeMode.RESTRICT -> R.string.ext_wakechain_mode_restrict_hint
        WakeMode.STRICT -> R.string.ext_wakechain_mode_strict_hint
    }

@StringRes
internal fun wakeTargetStateRes(s: WakeTargetState): Int =
    when (s) {
        WakeTargetState.NOT_RUNNING -> R.string.ext_wakechain_state_not_running
        WakeTargetState.BACKGROUND -> R.string.ext_wakechain_state_background
        WakeTargetState.FOREGROUND -> R.string.ext_wakechain_state_foreground
        WakeTargetState.FROZEN -> R.string.ext_wakechain_state_frozen
    }

/** 诊断步骤标识 -> 检查项文案；不认识的步骤返回 null（界面跳过）。 */
@StringRes
internal fun wakeStepRes(step: String): Int? =
    when (step) {
        "system_uid" -> R.string.ext_wakechain_step_system_uid
        "rules_ready" -> R.string.ext_wakechain_step_ready
        "global_enabled" -> R.string.ext_wakechain_step_enabled
        "rules_suspended" -> R.string.ext_wakechain_step_suspended
        "same_uid" -> R.string.ext_wakechain_step_self
        "critical_target" -> R.string.ext_wakechain_step_critical
        "target_foreground" -> R.string.ext_wakechain_step_target_foreground
        "foreground_caller" -> R.string.ext_wakechain_step_foreground_caller
        "launcher_caller" -> R.string.ext_wakechain_step_launcher
        "push_action" -> R.string.ext_wakechain_step_push
        "safe_action" -> R.string.ext_wakechain_step_safe_action
        "recent_interaction" -> R.string.ext_wakechain_step_recent
        "rule_match" -> R.string.ext_wakechain_step_rule
        "default_allow" -> R.string.ext_wakechain_step_default
        else -> null
    }

/** 扩展整体的运行情况（主页用结果描述）。 */
internal enum class WakeRunState {
    RUNNING,
    DISABLED,
    SAFE_MODE,
    PROBE_OFFLINE,
    SYNCING,
}

internal fun WakeStatus.runState(): WakeRunState =
    when (pausedReason) {
        WakePausedReason.DISABLED -> WakeRunState.DISABLED
        WakePausedReason.SAFE_MODE -> WakeRunState.SAFE_MODE
        WakePausedReason.PROBE_OFFLINE -> WakeRunState.PROBE_OFFLINE
        WakePausedReason.NONE ->
            when {
                enforcing -> WakeRunState.RUNNING
                !probeOnline -> WakeRunState.PROBE_OFFLINE
                else -> WakeRunState.SYNCING
            }
    }

internal val WakeStatus.syncPending: Boolean
    get() = probeOnline && ackedVersion != rulesVersion

internal val WakeStatus.hooksIncomplete: Boolean
    get() = probeOnline && !(hookActivity && hookService && hookBroadcast)

internal object WakeLimits {
    const val GRACE_MAX_SECONDS = 600
    const val RECENT_MAX_SECONDS = 1800
    const val RETENTION_MIN_DAYS = 1
    const val RETENTION_MAX_DAYS = 30
    const val PRIORITY_MIN = -1000
    const val PRIORITY_MAX = 1000
}

/** [clock] 所在时区本地日的时间范围：0 点到次日 0 点。 */
internal fun todayRange(clock: Clock): TimeRange {
    val zone = clock.zone
    val day = clock.instant().atZone(zone).toLocalDate()
    return TimeRange(
        day.atStartOfDay(zone).toInstant(),
        day.plusDays(1).atStartOfDay(zone).toInstant(),
    )
}
