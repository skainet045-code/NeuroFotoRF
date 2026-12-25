package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Test

class TiledOutputSizeTest {
    @Test
    fun outputPixelBudgetScalesWithAvailableHeapClass() {
        assertEquals(4_000_000L, TiledOutputSize.maxOutputPixelsForMemoryClass(128))
        assertEquals(6_400_000L, TiledOutputSize.maxOutputPixelsForMemoryClass(256))
        assertEquals(12_800_000L, TiledOutputSize.maxOutputPixelsForMemoryClass(512))
    }

    @Test
    fun outputPixelBudgetHasSafeLowerAndUpperBounds() {
        assertEquals(4_000_000L, TiledOutputSize.maxOutputPixelsForMemoryClass(-1))
        assertEquals(4_000_000L, TiledOutputSize.maxOutputPixelsForMemoryClass(0))
        assertEquals(16_000_000L, TiledOutputSize.maxOutputPixelsForMemoryClass(1024))
        assertEquals(16_000_000L, TiledOutputSize.maxOutputPixelsForMemoryClass(Int.MAX_VALUE))
    }
}
