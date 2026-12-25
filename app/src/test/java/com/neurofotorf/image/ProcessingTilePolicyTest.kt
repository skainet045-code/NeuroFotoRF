package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessingTilePolicyTest {
    @Test fun lowHeapKeepsSmallTiles() {
        assertEquals(128, tileSizeForMemoryClass(192))
    }

    @Test fun ordinaryMobileHeapUses192PixelTiles() {
        assertEquals(192, tileSizeForMemoryClass(256))
        assertEquals(192, tileSizeForMemoryClass(383))
    }

    @Test fun largerHeapUses256PixelTiles() {
        assertEquals(256, tileSizeForMemoryClass(512))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidMemoryClass() {
        tileSizeForMemoryClass(0)
    }

    @Test fun aiModesRequireRealModel() {
        assertTrue(EnhancementMode.PORTRAIT.requiresAiModel)
        assertTrue(EnhancementMode.SUPER_SHARP_X2.requiresAiModel)
        assertFalse(EnhancementMode.COLOR.requiresAiModel)
    }

    @Test fun aiModesSkipRedundantCpuSharpening() {
        assertFalse(shouldApplyCpuPostFilter(EnhancementMode.PORTRAIT))
        assertFalse(shouldApplyCpuPostFilter(EnhancementMode.SUPER_SHARP_X2))
        assertTrue(shouldApplyCpuPostFilter(EnhancementMode.COLOR))
        assertTrue(shouldApplyCpuPostFilter(EnhancementMode.DENOISE))
    }
}
