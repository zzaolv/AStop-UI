package com.zeaolv.astop.data

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AnnouncementTest {
    private val raw =
        """{"version":3,"announcement":{"id":"news","title":"提示","body":"详细信息","expires_at":4102444800,"min_version":7,"max_version":9,"action":"updates"}}"""

    @Test
    fun checksVersionRangeAndNeverAcceptsExternalTargets() {
        assertNull(parseAnnouncement(raw, 6))
        assertNull(parseAnnouncement(raw, 10))
        assertEquals("news/3", parseAnnouncement(raw, 7)?.key)
        assertEquals(4102444800000L, parseAnnouncement(raw, 9)?.expires)
        assertTrue(
            runCatching { parseAnnouncement(raw.replace("updates", "https://invalid"), 8) }
                .isFailure
        )
        assertTrue(runCatching { parseAnnouncement("{}", 8) }.isFailure)
    }
}
