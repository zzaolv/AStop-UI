package com.zeaolv.astop.ui.diagnostics

import com.zeaolv.astop.sdk.HealthCheck
import com.zeaolv.astop.sdk.HealthLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 挂钩到功能的前缀映射与健康检查合并。 */
class HookFeaturesTest {
    private fun hook(id: String, level: HealthLevel = HealthLevel.OK, ex: Int = 0) =
        HealthCheck("hook.$id", level, if (ex > 0) "exceptions=$ex" else null)

    @Test
    fun prefixMapping() {
        assertEquals(HookFeature.FCM, hookFeatureOf("broadcast.fcm_ingress"))
        assertEquals(HookFeature.BROADCAST, hookFeatureOf("broadcast.skip_policy"))
        assertEquals(
            HookFeature.COLOROS_DEEP_SLEEP,
            hookFeatureOf("rom.coloros.battery.deep_sleep_exit"),
        )
        assertEquals(HookFeature.FOREGROUND, hookFeatureOf("rom.oneui.activity.set_visible"))
        assertEquals(HookFeature.PUSH_RELEASE, hookFeatureOf("rom.push.release"))
        assertEquals(HookFeature.XIAOMI_KILL, hookFeatureOf("rom.miui.cleaner.kill"))
        assertNull(hookFeatureOf("something.unknown"))
    }

    @Test
    fun keepsNonHookOrderAndMergesWorstLevel() {
        val out =
            groupHealthChecks(
                listOf(
                    HealthCheck("btf", HealthLevel.OK, null),
                    hook("wake.a", HealthLevel.DEGRADED, 1),
                    HealthCheck("pidfd", HealthLevel.OK, null),
                    hook("wake.b", HealthLevel.DOWN, 2),
                    hook("alarm.c", HealthLevel.OK),
                )
            )
        assertEquals(listOf("btf", "pidfd", "hook_feature.WAKE"), out.map { it.id })
        val wake = out.last()
        assertEquals(HealthLevel.DOWN, wake.level)
        assertEquals("exceptions=3", wake.detail)
    }

    @Test
    fun unknownLevelOutranksOkOnly() {
        val out =
            groupHealthChecks(
                listOf(
                    hook("doze.a", HealthLevel.UNKNOWN),
                    hook("doze.b", HealthLevel.OK),
                    hook("job.a", HealthLevel.UNKNOWN),
                    hook("job.b", HealthLevel.DEGRADED),
                )
            )
        assertEquals(HealthLevel.DEGRADED, out.first { it.id == "hook_feature.JOB" }.level)
        assertEquals(HealthLevel.UNKNOWN, out.first { it.id == "hook_feature.DOZE" }.level)
        assertNull(out.first { it.id == "hook_feature.DOZE" }.detail)
    }

    @Test
    fun unknownHookKeptRaw() {
        val out = groupHealthChecks(listOf(hook("mystery.x", HealthLevel.DEGRADED, 4)))
        assertEquals(listOf(hook("mystery.x", HealthLevel.DEGRADED, 4)), out)
    }

    @Test
    fun extensionHooksMergedPerExtension() {
        val out =
            groupHealthChecks(
                listOf(
                    hook("ext.power", HealthLevel.OK),
                    hook("ext.power.1", HealthLevel.DEGRADED, 2),
                    hook("ext.memory.3", HealthLevel.OK),
                )
            )
        assertEquals(listOf("hook_ext.power", "hook_ext.memory"), out.map { it.id })
        assertEquals(HealthLevel.DEGRADED, out[0].level)
        assertEquals("exceptions=2", out[0].detail)
    }

    @Test
    fun gmsHooksMergedIntoHeartbeat() {
        val out =
            groupHealthChecks(
                listOf(
                    HealthCheck("gms_heartbeat", HealthLevel.OK, null),
                    hook("gms.heartbeat.timer.1", HealthLevel.DEGRADED, 2),
                )
            )
        assertEquals(
            listOf(HealthCheck("gms_heartbeat", HealthLevel.DEGRADED, "exceptions=2")),
            out,
        )

        val own =
            groupHealthChecks(
                listOf(
                    HealthCheck("gms_heartbeat", HealthLevel.DEGRADED, "version_too_old"),
                    hook("gms.heartbeat.timer.1", HealthLevel.OK, 1),
                )
            )
        assertEquals(
            listOf(HealthCheck("gms_heartbeat", HealthLevel.DEGRADED, "version_too_old")),
            own,
        )
    }

    @Test
    fun gmsHooksFormOwnRowWithoutHeartbeatCheck() {
        val out = groupHealthChecks(listOf(hook("gms.heartbeat.timer.1", HealthLevel.OK)))
        assertEquals(listOf("hook_feature.GMS_HEARTBEAT"), out.map { it.id })
    }
}
