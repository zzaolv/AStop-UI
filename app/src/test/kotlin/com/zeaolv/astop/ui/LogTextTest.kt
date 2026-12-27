package com.zeaolv.astop.ui

import com.zeaolv.astop.R
import com.zeaolv.astop.ui.common.AppLogTextRenderer
import com.zeaolv.astop.ui.common.logString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 日志文案渲染：已知键、缺参数、未知键。 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class LogTextTest {
    private val res = RuntimeEnvironment.getApplication().resources
    private val renderer = AppLogTextRenderer(res)

    @Test
    fun knownCoreKeysRender() {
        val keys =
            listOf(
                "circuit_breaker.suspended" to R.string.log_circuit_breaker_suspended,
                "circuit_breaker.resumed" to R.string.log_circuit_breaker_resumed,
                "model.freeze_at_adjusted" to R.string.log_model_freeze_at_adjusted,
                "safe_mode.entered" to R.string.log_safe_mode_entered,
                "safe_mode.cleared" to R.string.log_safe_mode_cleared,
                "cardless.killed" to R.string.log_cardless_killed,
            )
        keys.forEach { (key, id) ->
            // 带不带 reason 参数结果一致
            assertEquals(res.getString(id), renderer.render(key, mapOf("reason" to "push"), null))
            assertEquals(res.getString(id), renderer.render(key, emptyMap(), null))
        }
    }

    @Test
    fun unknownKeyReturnsNull() {
        assertNull(renderer.render("no.such_key", emptyMap(), null))
        assertNull(renderer.render("process.no_such_key", emptyMap(), null))
        assertNull(renderer.render("memory.no_such_key", mapOf("a" to "b"), null))
    }

    @Test
    fun missingArgsFillEmptyInsteadOfThrowing() {
        assertEquals("5/s", res.logString(R.string.unit_per_second, mapOf("n" to "5"), "n"))
        val text = res.logString(R.string.unit_per_second, emptyMap(), "n")
        assertNotNull(text)
        assertEquals("/s", text)
    }

    @Test
    fun resourcesProviderIsReadPerCall() {
        var calls = 0
        val r = AppLogTextRenderer {
            calls++
            res
        }
        r.render("safe_mode.cleared", emptyMap(), null)
        r.render("safe_mode.cleared", emptyMap(), null)
        assertEquals(2, calls)
    }
}
