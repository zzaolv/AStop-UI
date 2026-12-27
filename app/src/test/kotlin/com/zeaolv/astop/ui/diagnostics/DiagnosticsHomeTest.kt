package com.zeaolv.astop.ui.diagnostics

import com.zeaolv.astop.sdk.HealthCheck
import com.zeaolv.astop.sdk.HealthLevel
import org.junit.Assert.assertEquals
import org.junit.Test

/** 诊断首页的去重与排序纯函数测试。 */
class DiagnosticsHomeTest {
    @Test
    fun unsupportedGmsIsShownWithoutAnActionableWarning() {
        val items =
            homeItems(
                emptyList(),
                listOf(
                    HealthCheck("gms_heartbeat", HealthLevel.DEGRADED, "version_too_old"),
                    HealthCheck("cgroup_freeze_node", HealthLevel.DEGRADED, null),
                ),
            )
        assertEquals(listOf("cgroup_freeze_node:WARN", "gms_heartbeat:NEUTRAL"), items.map(::label))
    }

    private fun check(id: String, level: HealthLevel) = HealthCheck(id, level, null)

    private fun label(item: HomeItem) =
        when (item) {
            is HomeItem.Service -> "${item.kind.name}:${item.status.name}"
            is HomeItem.Check -> "${item.check.id}:${item.status.name}"
        }

    @Test
    fun putsErrorsThenWarningsAndKeepsOrderWithinLevel() {
        val items =
            homeItems(
                listOf(
                    ServiceKind.DAEMON to RowStatus.OK,
                    ServiceKind.PROBE to RowStatus.WARN,
                    ServiceKind.DATABASE to RowStatus.NEUTRAL,
                ),
                listOf(
                    check("btf", HealthLevel.DEGRADED),
                    check("pidfd", HealthLevel.OK),
                    check("hook.a", HealthLevel.DOWN),
                ),
            )
        assertEquals(
            listOf("hook.a:ERROR", "PROBE:WARN", "btf:WARN", "DAEMON:OK", "DATABASE:NEUTRAL"),
            items.map(::label),
        )
        assertEquals(3, items.count { it.status.isIssue })
    }

    @Test
    fun mergesDuplicateChecksIntoServiceRowWithWorstStatus() {
        val items =
            homeItems(
                listOf(
                    ServiceKind.KERNEL to RowStatus.WARN,
                    ServiceKind.LICENSE to RowStatus.OK,
                ),
                listOf(
                    check("kernel_source", HealthLevel.DEGRADED),
                    check("license", HealthLevel.DOWN),
                ),
            )
        assertEquals(listOf("LICENSE:ERROR", "KERNEL:WARN"), items.map(::label))
    }

    @Test
    fun summaryPrefersDaemonDownThenIssues() {
        assertEquals(HomeSummary.DAEMON_DOWN, homeSummary(true, true, true, 2))
        assertEquals(HomeSummary.CHECKING, homeSummary(false, false, false, 0))
        assertEquals(HomeSummary.ISSUES, homeSummary(false, true, false, 1))
        assertEquals(HomeSummary.CHECKING, homeSummary(false, true, false, 0))
        assertEquals(HomeSummary.OK, homeSummary(false, true, true, 0))
    }
}
