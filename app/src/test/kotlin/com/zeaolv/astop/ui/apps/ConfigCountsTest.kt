package com.zeaolv.astop.ui.apps

import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.FreezeMode
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class ConfigCountsTest {
    @Test
    fun includesDefaultsAndKeepsCriticalSeparate() {
        val regular = defaultSummary(AppKey(0, "app"), false)
        val apps =
            listOf(
                ConfigApp(regular, "a", known = false),
                ConfigApp(regular.copy(critical = true), "b"),
                ConfigApp(regular.copy(mode = FreezeMode.EXEMPT), "c"),
            )
        assertArrayEquals(intArrayOf(3, 1, 1, 1), configCounts(apps))
    }
}
