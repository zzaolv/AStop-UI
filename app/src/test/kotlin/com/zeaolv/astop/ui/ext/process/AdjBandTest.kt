package com.zeaolv.astop.ui.ext.process

import com.zeaolv.astop.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AdjBandTest {
    @Test
    fun bandBoundaries() {
        assertEquals(AdjBand.SYSTEM, adjBand(-900))
        assertEquals(AdjBand.FOREGROUND, adjBand(0))
        assertEquals(AdjBand.VISIBLE, adjBand(100))
        assertEquals(AdjBand.VISIBLE, adjBand(200))
        assertEquals(AdjBand.SERVICE, adjBand(500))
        assertEquals(AdjBand.SERVICE, adjBand(700))
        assertEquals(AdjBand.CACHED, adjBand(900))
        assertEquals(AdjBand.CACHED, adjBand(999))
    }

    @Test
    fun modifiedAdjShownOnlyWhenItDiffers() {
        assertEquals(AdjValues(935, 850), adjValues(935, 850))
        assertEquals(AdjValues(935, null), adjValues(935, 935))
        // 只读到一个值，或另一个是无效值
        assertEquals(AdjValues(850, null), adjValues(null, 850))
        assertEquals(AdjValues(935, null), adjValues(935, 1001))
        assertNull(adjValues(null, null))
    }

    @Test
    fun fgsTypeLabelsFollowBits() {
        assertEquals(emptyList<Int>(), fgsTypeLabels(0))
        assertEquals(listOf(R.string.process_card_fgs_location), fgsTypeLabels(0x8))
        assertEquals(
            listOf(R.string.process_card_fgs_media_playback, R.string.process_card_fgs_location),
            fgsTypeLabels(0x2 or 0x8),
        )
        assertEquals(listOf(R.string.process_card_fgs_special_use), fgsTypeLabels(0x40000000))
    }
}
