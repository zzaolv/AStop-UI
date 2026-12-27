package com.zeaolv.astop.ui.overview

import org.junit.Assert.assertEquals
import org.junit.Test

/** 精简内核版本号格式化纯函数测试。 */
class KernelVersionFormatTest {
    @Test
    fun trimsAndroidKernelSuffixAfterAndroidReleaseTag() {
        assertEquals(
            "6.6.89-android15",
            formatShortKernelVersion("6.6.89-android15-8-g1a2b3c4d5e6f-ab123456"),
        )
        assertEquals(
            "6.1.75-android14",
            formatShortKernelVersion("  6.1.75-android14-11-maybe-dirty  "),
        )
    }

    @Test
    fun extractsNumericVersionWhenNoAndroidTagPresent() {
        assertEquals("5.15.123", formatShortKernelVersion("5.15.123-lineageos-g987654"))
        assertEquals("5.10", formatShortKernelVersion("5.10-custom-kernel"))
    }

    @Test
    fun handlesBlankAndNonStandardStringsGracefully() {
        assertEquals("", formatShortKernelVersion("   "))
        assertEquals("custom-build", formatShortKernelVersion("custom-build #1 SMP PREEMPT"))
    }
}
