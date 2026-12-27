package com.zeaolv.astop.ui.apps

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AppStatusKind
import com.zeaolv.astop.designsystem.theme.StatusTextStyle
import com.zeaolv.astop.sdk.ActualFreezeBackend
import com.zeaolv.astop.sdk.AppActivity
import com.zeaolv.astop.sdk.AppState
import com.zeaolv.astop.sdk.AppSummary
import com.zeaolv.astop.sdk.HoldReason
import com.zeaolv.astop.sdk.NetWakeDetail
import com.zeaolv.astop.sdk.NetWakePacket
import com.zeaolv.astop.sdk.NetWakeScope
import com.zeaolv.astop.sdk.NetWakeSource
import com.zeaolv.astop.sdk.TimelineEntry
import com.zeaolv.astop.sdk.TimelineKind
import com.zeaolv.astop.sdk.TimelineReason
import com.zeaolv.astop.sdk.WakeCause
import com.zeaolv.astop.sdk.WakeCauseTrigger
import com.zeaolv.astop.ui.ext.process.childProcessName
import java.time.Instant

/**
 * 应用状态展示逻辑：对外 4 个状态；后台的三个阶段由 `freezeAt` 推算（冻结时序：宽限 2 秒 → 观察 3 秒 → 倒计时 5 秒）， 即距 `freezeAt` 8
 * 秒以上为"宽限"，5～8 秒为"观察"，其后为"倒计时"；有暂不冻结原因（`hold`）或没有 `freezeAt` 的后台应用显示"后台运行"。
 */
object AppStatusLogic {
    const val OBSERVE_END_MS = 8_000L
    const val COUNTDOWN_MS = 5_000L

    fun kindOf(summary: AppSummary, now: Instant): AppStatusKind =
        when (summary.state) {
            AppState.NOT_RUNNING -> AppStatusKind.NotRunning
            AppState.FOREGROUND -> AppStatusKind.Foreground
            AppState.FROZEN -> AppStatusKind.Frozen
            AppState.BACKGROUND -> backgroundKind(summary.hold, summary.freezeAt, now)
        }

    fun backgroundKind(hold: HoldReason?, freezeAt: Instant?, now: Instant): AppStatusKind {
        if (hold != null || freezeAt == null) return AppStatusKind.BackgroundRunning
        val remaining = freezeAt.toEpochMilli() - now.toEpochMilli()
        return when {
            remaining > OBSERVE_END_MS -> AppStatusKind.Grace
            remaining > COUNTDOWN_MS -> AppStatusKind.Observing
            else -> AppStatusKind.Countdown
        }
    }

    /** 状态徽章是否随时间变化（需每秒刷新）。 */
    fun isTimeDependent(summary: AppSummary): Boolean =
        summary.state == AppState.BACKGROUND && summary.hold == null && summary.freezeAt != null

    /** 状态行是否带随时间变化的文字（倒计时、已冻结时长），需每秒刷新。 */
    fun isTicking(summary: AppSummary): Boolean =
        isTimeDependent(summary) ||
            (summary.state == AppState.FROZEN && summary.frozenSince != null)

    /** 标准 / 趣味两套文案，按外观设置选择。 */
    @StringRes
    fun labelRes(kind: AppStatusKind, style: StatusTextStyle): Int {
        val fun_ = style == StatusTextStyle.Playful
        return when (kind) {
            AppStatusKind.NotRunning ->
                if (fun_) R.string.status_not_running_fun else R.string.status_not_running
            AppStatusKind.Foreground -> R.string.status_foreground
            AppStatusKind.Grace -> if (fun_) R.string.status_grace_fun else R.string.status_grace
            AppStatusKind.Observing ->
                if (fun_) R.string.status_observing_fun else R.string.status_observing
            AppStatusKind.Countdown ->
                if (fun_) R.string.status_countdown_fun else R.string.status_countdown
            AppStatusKind.BackgroundRunning -> R.string.status_background
            AppStatusKind.Frozen -> R.string.status_frozen
        }
    }

    @StringRes
    fun holdRes(hold: HoldReason): Int =
        when (hold) {
            HoldReason.EXEMPT -> R.string.hold_exempt
            HoldReason.CRITICAL -> R.string.hold_critical
            HoldReason.ACTIVITY -> R.string.hold_activity
            HoldReason.WAKE_OBSERVATION -> R.string.hold_wake_observation
            HoldReason.SAFE_MODE -> R.string.hold_safe_mode
            HoldReason.CIRCUIT_BREAKER -> R.string.hold_circuit_breaker
        }

    @StringRes
    fun activityRes(a: AppActivity): Int =
        when (a) {
            AppActivity.AUDIO -> R.string.activity_audio
            AppActivity.LOCATION -> R.string.activity_location
            AppActivity.NETWORK -> R.string.activity_network
            AppActivity.VPN -> R.string.activity_vpn
            AppActivity.WALLPAPER -> R.string.activity_wallpaper
            AppActivity.PROJECTION -> R.string.activity_projection
            AppActivity.DEPENDENCY -> R.string.activity_dependency
            AppActivity.JOB -> R.string.activity_job
            AppActivity.AUTOFILL -> R.string.activity_autofill
            AppActivity.COMPONENT -> R.string.activity_component
        }

    /** 按枚举顺序取前 [max] 个活动，用「 · 」连接，超出时写成「… 等 N 项」；空集合返回 null。 */
    @Composable
    fun activityText(activities: Set<AppActivity>, max: Int = Int.MAX_VALUE): String? {
        if (activities.isEmpty()) return null
        val res = LocalContext.current.resources
        val sorted = activities.sortedBy { it.ordinal }
        val shown = sorted.take(max).joinToString(" · ") { res.getString(activityRes(it)) }
        return if (sorted.size > max) res.getString(R.string.activity_more, shown, sorted.size)
        else shown
    }

    /** 暂不冻结原因文案：因活动暂不冻结且有活动明细时显示具体活动。 */
    @Composable
    fun holdText(hold: HoldReason, activities: Set<AppActivity>, max: Int = Int.MAX_VALUE): String =
        (if (hold == HoldReason.ACTIVITY) activityText(activities, max) else null)
            ?: stringResource(holdRes(hold))
}

/** 时间线与最近事件的结果文案，只写结果，不写进程角色、唤醒来源、阈值。 */
object TimelineText {
    @StringRes
    fun kindRes(kind: TimelineKind): Int =
        when (kind) {
            TimelineKind.FREEZE -> R.string.timeline_freeze
            TimelineKind.UNFREEZE -> R.string.timeline_unfreeze
            TimelineKind.PROCESS_ENDED -> R.string.timeline_process_ended
            TimelineKind.FREEZE_PAUSED -> R.string.timeline_freeze_paused
            TimelineKind.FREEZE_RESUMED -> R.string.timeline_freeze_resumed
        }

    @StringRes
    fun reasonRes(reason: TimelineReason): Int =
        when (reason) {
            TimelineReason.BACK_TO_FOREGROUND -> R.string.reason_back_to_foreground
            TimelineReason.USER_ACTION -> R.string.reason_user_action
            TimelineReason.PUSH_WAKE -> R.string.reason_push_wake
            TimelineReason.MESSAGE_WAKE -> R.string.reason_message_wake
            TimelineReason.NETWORK_WAKE -> R.string.reason_network_wake
            TimelineReason.TIMED_WAKE -> R.string.reason_timed_wake
            TimelineReason.NETWORK_CHANGE -> R.string.reason_network_change
            TimelineReason.PROTECTIVE_WAKE -> R.string.reason_protective_wake
            TimelineReason.SETTINGS_CHANGE -> R.string.reason_settings_change
            TimelineReason.CIRCUIT_BREAKER -> R.string.reason_circuit_breaker
            TimelineReason.SAFE_MODE -> R.string.reason_safe_mode
        }
}

/** 如"已解冻 · 推送唤醒"。 */
@Composable
fun timelineLine(kind: TimelineKind, reason: TimelineReason?): String {
    val head = stringResource(TimelineText.kindRes(kind))
    return if (reason == null) head
    else
        stringResource(R.string.timeline_line, head, stringResource(TimelineText.reasonRes(reason)))
}

/** 网络唤醒的详情行，如"内核 · 新连接 · :push（推送进程） · 整个应用"；供时间线各处共用。 */
@Composable
fun netWakeDetailText(d: NetWakeDetail, packageName: String): String {
    val parts = ArrayList<String>(5)
    parts +=
        stringResource(
            if (d.source == NetWakeSource.KERNEL) R.string.nw_src_kernel else R.string.nw_src_vendor
        )
    val packet =
        when (d.packet) {
            NetWakePacket.SYN -> stringResource(R.string.nw_pkt_syn)
            NetWakePacket.CLOSE -> stringResource(R.string.nw_pkt_close)
            NetWakePacket.DATA -> stringResource(R.string.nw_pkt_data, d.dataLen)
            NetWakePacket.ACK -> stringResource(R.string.nw_pkt_ack)
            NetWakePacket.UNKNOWN -> stringResource(R.string.nw_pkt_unknown)
        }
    parts += if (d.burst) stringResource(R.string.nw_pkt_burst, packet) else packet
    val proc = d.ownerProcess
    val owner =
        when {
            !proc.isNullOrEmpty() -> childProcessName(packageName, proc)
            d.ownerPid != null -> stringResource(R.string.nw_owner_pid, d.ownerPid!!)
            else -> stringResource(R.string.nw_owner_unknown)
        }
    parts += if (d.ownerIsPush) stringResource(R.string.nw_owner_push, owner) else owner
    parts +=
        stringResource(
            if (d.scope == NetWakeScope.WHOLE_APP) R.string.nw_scope_app else R.string.nw_scope_push
        )
    if (d.deferred) parts += stringResource(R.string.nw_deferred)
    return parts.joinToString(" · ")
}

/** 消息 / 保护性唤醒的原因行，如"方式二 · push"；供时间线各处共用。 */
@Composable
fun wakeCauseText(c: WakeCause, packageName: String): String {
    val trigger =
        stringResource(
            when (c.trigger) {
                WakeCauseTrigger.NOTIFICATION_CLICKED -> R.string.wc_notification_clicked
                WakeCauseTrigger.NOTIFICATION_SERVICE -> R.string.wc_method_4
                WakeCauseTrigger.PUSH_MESSAGE -> R.string.wc_method_1
                WakeCauseTrigger.PUSH_RECOVERED -> R.string.wc_method_2
                WakeCauseTrigger.RESTARTED_APP_PACKET -> R.string.wc_method_3
                WakeCauseTrigger.BINDER_WHILE_FREEZING -> R.string.wc_method_1
                WakeCauseTrigger.SAFETY_VALVE -> R.string.wc_method_2
                WakeCauseTrigger.BROADCAST -> R.string.wc_broadcast
                WakeCauseTrigger.SERVICE_START -> R.string.wc_service_start
                WakeCauseTrigger.PROVIDER -> R.string.wc_provider
                WakeCauseTrigger.WIDGET -> R.string.wc_widget
                WakeCauseTrigger.ACTIVITY_SESSION -> R.string.wc_activity_session
                WakeCauseTrigger.SIGNAL -> R.string.wc_signal
                WakeCauseTrigger.VENDOR_THAW -> R.string.wc_method_3
                WakeCauseTrigger.PENDING_BINDER -> R.string.wc_method_4
                WakeCauseTrigger.SYNC_CALL_SAFE_MODE -> R.string.wc_method_5
                WakeCauseTrigger.CIRCUIT_BREAKER -> R.string.wc_method_6
                WakeCauseTrigger.PULSE_FAILED -> R.string.wc_method_7
                WakeCauseTrigger.NET_SOURCE_UNAVAILABLE -> R.string.wc_method_8
                WakeCauseTrigger.SYNC_CALL -> R.string.wc_method_9
                WakeCauseTrigger.CHILD_CALL -> R.string.wc_method_10
                WakeCauseTrigger.UNKNOWN -> R.string.wc_unknown
            }
        )
    val caller = c.caller ?: return trigger
    // 本应用自己的进程只显示进程后缀（去掉冒号），其他应用 / 系统显示原名
    val shown =
        if (caller.startsWith(packageName)) {
            childProcessName(packageName, caller).removePrefix(":")
        } else {
            caller
        }
    return "$trigger · $shown"
}

@Composable fun timelineLine(entry: TimelineEntry): String = timelineLine(entry.kind, entry.reason)

/** `HH:mm:ss`；负数按 0。 */
fun formatClock(totalSeconds: Long): String {
    val t = totalSeconds.coerceAtLeast(0)
    return String.format(java.util.Locale.ROOT, "%02d:%02d:%02d", t / 3600, t / 60 % 60, t % 60)
}

/** 紧凑时长："12s"、"4m 10s"、"1h 2m"；负数按 0，缩写与语言无关。 */
fun formatShortDuration(totalSeconds: Long): String {
    val t = totalSeconds.coerceAtLeast(0)
    return when {
        t < 60 -> "${t}s"
        t < 3600 -> "${t / 60}m ${t % 60}s"
        else -> "${t / 3600}h ${t / 60 % 60}m"
    }
}

/** 单元本次冻结实际使用方式的显示名；未知返回 null。 */
@StringRes
fun actualBackendRes(backend: ActualFreezeBackend): Int? =
    when (backend) {
        ActualFreezeBackend.MANAGER -> R.string.running_mech_manager
        ActualFreezeBackend.UID_NODE -> R.string.running_mech_uid
        ActualFreezeBackend.MILLET -> R.string.running_mech_millet
        ActualFreezeBackend.HANS -> R.string.running_mech_hans
        ActualFreezeBackend.SIGNAL -> R.string.running_mech_signal
        ActualFreezeBackend.UNKNOWN -> null
    }
