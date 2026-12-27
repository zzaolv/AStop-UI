package com.zeaolv.astop.ui.ext.memory

import com.zeaolv.astop.sdk.MemorySettings
import com.zeaolv.astop.sdk.MemorySettingsInfo
import com.zeaolv.astop.sdk.ZramDisksizeMode
import com.zeaolv.astop.sdk.ZramSettings
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryLogicTest {
    private val info =
        MemorySettingsInfo(
            settings = MemorySettings(),
            defaults = MemorySettings(),
            memTotalKb = 8L * 1024 * 1024,
            autoDisksizeBytes = 0,
            maxDisksizeBytes = 32L shl 30,
            minDisksizeBytes = 64L shl 20,
            supportedAlgorithms = listOf("lz4", "zstd"),
            currentAlgorithm = "lz4",
        )

    @Test
    fun rebuildOnlyWhenTakeoverAndSizeOrAlgorithmChange() {
        val saved = MemorySettings()
        val on = saved.copy(zram = saved.zram.copy(enabled = true))
        assertTrue(triggersZramRebuild(saved, on))
        // 已接管：只改 swappiness 不重建
        assertFalse(triggersZramRebuild(on, on.copy(zram = on.zram.copy(swappinessNormal = 80))))
        assertTrue(
            triggersZramRebuild(
                on,
                on.copy(zram = on.zram.copy(disksizeMode = ZramDisksizeMode.SYSTEM)),
            )
        )
        // 只观察：任何改动都不重建
        assertFalse(
            triggersZramRebuild(saved, saved.copy(zram = saved.zram.copy(zstdRatioPercent = 60)))
        )
    }

    @Test
    fun fixedSizeOutsideRangeIsInvalid() {
        val z = MemorySettings().zram.copy(disksizeMode = ZramDisksizeMode.FIXED)
        assertFalse(isSettingsValid(info, MemorySettings(zram = z.copy(disksizeBytes = 1))))
        assertTrue(isSettingsValid(info, MemorySettings(zram = z.copy(disksizeBytes = 4L shl 30))))
    }

    @Test
    fun autoEstimateFollowsRatios() {
        val z = MemorySettings().zram
        // 8 GB 不超过大内存门槛 12 GB，支持 zstd：70%，按 4 KiB 对齐
        val est = estimateAutoDisksize(info, z, z)
        assertEquals((8L shl 30) / 100 * 70 / 4096 * 4096, est)
    }

    @Test
    fun moveToFirstKeepsOthers() {
        assertEquals(listOf("b", "a", "c"), moveToFirst(listOf("a", "b", "c"), "b"))
        assertEquals(listOf("x", "a"), moveToFirst(listOf("a"), "x"))
    }

    @Test
    fun withAlgorithmSetsBothTiersAndManaged() {
        val z = ZramSettings(algorithmFollowSystem = true).withAlgorithm("zstd")
        assertFalse(z.algorithmFollowSystem)
        assertEquals("zstd", z.perfAlgorithms.first())
        assertEquals("zstd", z.capAlgorithms.first())
    }

    @Test
    fun algorithmRowValueShowsPickedOnlyWhenDirtyAndSame() {
        val saved = ZramSettings(algorithmFollowSystem = true)
        assertEquals("lz4", algorithmRowValue(saved, saved, "lz4"))
        // 从跟随系统改为固定当前算法：也算改动，显示所选
        assertEquals("lz4", algorithmRowValue(saved, saved.withAlgorithm("lz4"), "zstd"))
        assertEquals("zstd", algorithmRowValue(saved, saved.withAlgorithm("zstd"), "lz4"))
        // 两档首选不同：显示内核当前
        val split = saved.withAlgorithm("zstd").copy(perfAlgorithms = listOf("lz4"))
        assertEquals("lzo", algorithmRowValue(saved, split, "lzo"))
        assertTrue(algorithmDirty(saved, split))
        assertFalse(algorithmDirty(saved, saved))
    }

    @Test
    fun plainBytesFormat() {
        assertEquals("48.0 MB", formatBytesPlain("50331648", Locale.US))
        assertEquals("2.00 GB", formatBytesPlain((2L shl 30).toString(), Locale.US))
        assertEquals("", formatBytesPlain("abc", Locale.US))
    }

    @Test
    fun driftKindsSplit() {
        assertEquals(listOf("reset", "disksize"), driftKinds("reset, disksize"))
        assertTrue(driftKinds("").isEmpty())
    }
}
