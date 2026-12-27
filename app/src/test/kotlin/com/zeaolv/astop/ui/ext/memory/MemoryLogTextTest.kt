package com.zeaolv.astop.ui.ext.memory

import com.zeaolv.astop.ui.common.AppLogTextRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 内存扩展日志文案：原因与类型渲染成结果文案，不泄漏键名与参数名。 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class MemoryLogTextTest {
    private val res = RuntimeEnvironment.getApplication().resources
    private val renderer = AppLogTextRenderer(res)

    private fun render(key: String, vararg args: Pair<String, String>) =
        renderer.render(key, args.toMap(), null)

    @Test
    fun reclaimedShowsFreedSize() {
        val text =
            render("memory.butler.reclaimed", "action" to "file", "freed_bytes" to "50331648")
        assertEquals("Reclaimed file cache, freed 48.0 MB", text)
        assertNotNull(
            render("memory.butler.reclaimed", "action" to "inactive", "freed_bytes" to "0")
        )
    }

    @Test
    fun rebuildAndTakeoverReasonsAreReadable() {
        val failed = render("memory.zram.rebuild_failed", "reason" to "swapoff_timeout")
        assertEquals("ZRAM rebuild failed: turning off swap timed out", failed)
        val takeover = render("memory.zram.takeover_failed", "reason" to "no_device")
        assertTrue(takeover!!.contains("no usable ZRAM device"))
        // 不认识的原因不显示原始键
        val unknown = render("memory.zram.rebuild_failed", "reason" to "weird")
        assertTrue(unknown!!.endsWith("unknown reason"))
    }

    @Test
    fun rebuiltDriftAdoptedPostponed() {
        assertTrue(
            render("memory.zram.rebuilt", "algorithm" to "zstd", "disksize_bytes" to "4294967296")!!
                .contains("zstd")
        )
        assertTrue(render("memory.zram.drift", "kind" to "reset")!!.contains("reset"))
        assertNotNull(render("memory.zram.adopted"))
        assertNotNull(render("memory.zram.rebuild_postponed"))
    }

    @Test
    fun unknownKeyReturnsNull() {
        assertNull(renderMemoryLog(res, "memory.unknown", emptyMap()))
    }
}
