package com.zeaolv.astop.ui.diagnostics

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.sdk.HealthCheck
import com.zeaolv.astop.sdk.HealthLevel

/** 系统挂钩对应的用户可见功能；声明顺序即列表顺序。 */
enum class HookFeature(@StringRes val title: Int, val icon: ImageVector, val color: Color) {
    SYSTEM_READY(
        R.string.diag_hook_feature_system_ready,
        AStopIcons.power.outline,
        TileColors.Green,
    ),
    CONTROL_CHANNEL(
        R.string.diag_hook_feature_control_channel,
        AStopIcons.link.outline,
        TileColors.Blue,
    ),
    PROCESS(R.string.diag_hook_feature_process, AStopIcons.process.outline, TileColors.Purple),
    FOREGROUND(R.string.diag_hook_feature_foreground, AStopIcons.eye.outline, TileColors.Sky),
    RECENTS(R.string.diag_hook_feature_recents, AStopIcons.apps.outline, TileColors.Indigo),
    FCM(R.string.diag_hook_feature_fcm, AStopIcons.cloud.outline, TileColors.Orange),
    BROADCAST(R.string.diag_hook_feature_broadcast, AStopIcons.share.outline, TileColors.Teal),
    WAKE(R.string.diag_hook_feature_wake, AStopIcons.alarm.outline, TileColors.Orange),
    WAKELOCK(R.string.diag_hook_feature_wakelock, AStopIcons.lock.outline, TileColors.Yellow),
    AUDIO(R.string.diag_hook_feature_audio, AStopIcons.music.outline, TileColors.Pink),
    LOCATION(R.string.diag_hook_feature_location, AStopIcons.location.outline, TileColors.Green),
    OVERLAY(R.string.diag_hook_feature_overlay, AStopIcons.overview.outline, TileColors.Purple),
    JOB(R.string.diag_hook_feature_job, AStopIcons.timer.outline, TileColors.Indigo),
    PROVIDER(R.string.diag_hook_feature_provider, AStopIcons.database.outline, TileColors.Teal),
    MEDIA_CONTROLS(
        R.string.diag_hook_feature_media_controls,
        AStopIcons.play.outline,
        TileColors.Pink,
    ),
    ANR(R.string.diag_hook_feature_anr, AStopIcons.warning.outline, TileColors.Red),
    DEFENSE(R.string.diag_hook_feature_defense, AStopIcons.shield.outline, TileColors.Blue),
    SYSTEM_FREEZER(
        R.string.diag_hook_feature_system_freezer,
        AStopIcons.frozen.outline,
        TileColors.Sky,
    ),
    DOZE(R.string.diag_hook_feature_doze, AStopIcons.moon.outline, TileColors.Indigo),
    TUNING(R.string.diag_hook_feature_tuning, AStopIcons.sliders.outline, TileColors.Orange),
    GMS_HEARTBEAT(
        R.string.diag_hook_feature_gms_heartbeat,
        AStopIcons.cloud.outline,
        TileColors.Green,
    ),
    VENDOR_SOURCE(
        R.string.diag_hook_feature_vendor_source,
        AStopIcons.network.outline,
        TileColors.Teal,
    ),
    PUSH_RELEASE(R.string.diag_hook_feature_push_release, AStopIcons.bell.outline, TileColors.Pink),
    COLOROS_KILL(R.string.diag_hook_feature_coloros_kill, AStopIcons.ban.outline, TileColors.Red),
    COLOROS_DEEP_SLEEP(
        R.string.diag_hook_feature_coloros_deep_sleep,
        AStopIcons.moon.outline,
        TileColors.Indigo,
    ),
    COLOROS_HANS(
        R.string.diag_hook_feature_coloros_hans,
        AStopIcons.frozen.outline,
        TileColors.Sky,
    ),
    COLOROS_NET(R.string.diag_hook_feature_coloros_net, AStopIcons.wifi.outline, TileColors.Teal),
    COLOROS_PUSH(R.string.diag_hook_feature_coloros_push, AStopIcons.bell.outline, TileColors.Pink),
    COLOROS_STARTUP(
        R.string.diag_hook_feature_coloros_startup,
        AStopIcons.rocket.outline,
        TileColors.Orange,
    ),
    XIAOMI_KILL(R.string.diag_hook_feature_xiaomi_kill, AStopIcons.ban.outline, TileColors.Red),
    XIAOMI_FREEZER(
        R.string.diag_hook_feature_xiaomi_freezer,
        AStopIcons.frozen.outline,
        TileColors.Sky,
    ),
    XIAOMI_NET(R.string.diag_hook_feature_xiaomi_net, AStopIcons.wifi.outline, TileColors.Teal),
    XIAOMI_NOTIFICATION(
        R.string.diag_hook_feature_xiaomi_notification,
        AStopIcons.bell.outline,
        TileColors.Pink,
    ),
    XIAOMI_POWERKEEPER(
        R.string.diag_hook_feature_xiaomi_powerkeeper,
        AStopIcons.battery.outline,
        TileColors.Green,
    ),
    VIVO(R.string.diag_hook_feature_vivo, AStopIcons.frozen.outline, TileColors.Blue),
}

/** 前缀到功能的映射；按前缀长度降序排，最长前缀优先。 */
private val PREFIXES: List<Pair<String, HookFeature>> =
    listOf(
            "system." to HookFeature.SYSTEM_READY,
            "broker." to HookFeature.CONTROL_CHANNEL,
            "proc." to HookFeature.PROCESS,
            "fg." to HookFeature.FOREGROUND,
            "rom.oneui.activity." to HookFeature.FOREGROUND,
            "task." to HookFeature.RECENTS,
            "broadcast.fcm_ingress" to HookFeature.FCM,
            "broadcast." to HookFeature.BROADCAST,
            "wake." to HookFeature.WAKE,
            "alarm." to HookFeature.WAKE,
            "wakelock." to HookFeature.WAKELOCK,
            "activity.audio_" to HookFeature.AUDIO,
            "activity.location_" to HookFeature.LOCATION,
            "activity.overlay_" to HookFeature.OVERLAY,
            "job." to HookFeature.JOB,
            "provider." to HookFeature.PROVIDER,
            "systemui." to HookFeature.MEDIA_CONTROLS,
            "anr." to HookFeature.ANR,
            "defense." to HookFeature.DEFENSE,
            "freezer." to HookFeature.SYSTEM_FREEZER,
            "doze." to HookFeature.DOZE,
            "tuning." to HookFeature.TUNING,
            "gms." to HookFeature.GMS_HEARTBEAT,
            "source.vendor." to HookFeature.VENDOR_SOURCE,
            "rom.push." to HookFeature.PUSH_RELEASE,
            "push." to HookFeature.PUSH_RELEASE,
            "rom.coloros.athena." to HookFeature.COLOROS_KILL,
            "rom.coloros.battery." to HookFeature.COLOROS_DEEP_SLEEP,
            "rom.coloros.hans." to HookFeature.COLOROS_HANS,
            "rom.coloros.net." to HookFeature.COLOROS_NET,
            "rom.coloros.push." to HookFeature.COLOROS_PUSH,
            "rom.coloros.startup." to HookFeature.COLOROS_STARTUP,
            "rom.miui.cleaner." to HookFeature.XIAOMI_KILL,
            "rom.miui.process_manager." to HookFeature.XIAOMI_KILL,
            "rom.miui.greeze." to HookFeature.XIAOMI_FREEZER,
            "rom.miui.scout." to HookFeature.XIAOMI_FREEZER,
            "rom.miui.net." to HookFeature.XIAOMI_NET,
            "rom.miui.notification." to HookFeature.XIAOMI_NOTIFICATION,
            "rom.miui.powerkeeper." to HookFeature.XIAOMI_POWERKEEPER,
            "rom.vivo." to HookFeature.VIVO,
        )
        .sortedByDescending { it.first.length }

private const val HOOK_PREFIX = "hook."
private const val EXT_PREFIX = "ext."
private const val GMS_CHECK = "gms_heartbeat"

/** [hookId] 不带 `hook.` 前缀；没有对应功能返回 null。 */
fun hookFeatureOf(hookId: String): HookFeature? =
    PREFIXES.firstOrNull { hookId.startsWith(it.first) }?.second

/** `ext.<extId>` 或 `ext.<extId>.<n>` 得到扩展 id；其他返回 null。 */
internal fun hookExtensionOf(hookId: String): String? =
    if (hookId.startsWith(EXT_PREFIX)) {
        hookId.removePrefix(EXT_PREFIX).substringBefore('.').ifEmpty { null }
    } else null

/** 严重度：DOWN > DEGRADED > UNKNOWN > OK。 */
private fun rank(l: HealthLevel): Int =
    when (l) {
        HealthLevel.OK -> 0
        HealthLevel.UNKNOWN -> 1
        HealthLevel.DEGRADED -> 2
        HealthLevel.DOWN -> 3
    }

private fun List<HealthCheck>.worst(): HealthLevel =
    maxByOrNull { rank(it.level) }?.level ?: HealthLevel.OK

private fun List<HealthCheck>.exceptionsDetail(): String? {
    val sum = sumOf { it.detail?.removePrefix("exceptions=")?.toIntOrNull() ?: 0 }
    return if (sum > 0) "exceptions=$sum" else null
}

/** 把逐个挂钩的检查合并成面向用户的功能项：非挂钩项保持原序在前， 随后是按功能、按扩展合并的行，认不出的挂钩保持原样放最后。 */
fun groupHealthChecks(checks: List<HealthCheck>): List<HealthCheck> {
    val others = ArrayList<HealthCheck>()
    val byFeature = LinkedHashMap<HookFeature, MutableList<HealthCheck>>()
    val byExt = LinkedHashMap<String, MutableList<HealthCheck>>()
    val unmapped = ArrayList<HealthCheck>()
    for (c in checks) {
        if (!c.id.startsWith(HOOK_PREFIX)) {
            others += c
            continue
        }
        val hookId = c.id.removePrefix(HOOK_PREFIX)
        val ext = hookExtensionOf(hookId)
        val feature = hookFeatureOf(hookId)
        when {
            ext != null -> byExt.getOrPut(ext) { ArrayList() } += c
            feature != null -> byFeature.getOrPut(feature) { ArrayList() } += c
            else -> unmapped += c
        }
    }
    // 谷歌服务挂钩并入已有的心跳修正项
    val gmsHooks = byFeature[HookFeature.GMS_HEARTBEAT]
    val gmsIndex = others.indexOfFirst { it.id == GMS_CHECK }
    if (gmsHooks != null && gmsIndex >= 0) {
        val gms = others[gmsIndex]
        others[gmsIndex] =
            gms.copy(
                level = (gmsHooks + gms).worst(),
                detail = gms.detail ?: gmsHooks.exceptionsDetail(),
            )
        byFeature.remove(HookFeature.GMS_HEARTBEAT)
    }
    val result = ArrayList<HealthCheck>(others)
    for (f in HookFeature.entries) {
        val group = byFeature[f] ?: continue
        result += HealthCheck("hook_feature.${f.name}", group.worst(), group.exceptionsDetail())
    }
    for ((ext, group) in byExt) {
        result += HealthCheck("hook_ext.$ext", group.worst(), group.exceptionsDetail())
    }
    result += unmapped
    return result
}
