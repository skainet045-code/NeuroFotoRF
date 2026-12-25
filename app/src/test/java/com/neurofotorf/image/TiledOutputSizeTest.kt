package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun calculatedDimensionsRespectBudgetAndModelScaleAcrossAspectRatios() {
        val cases = listOf(
            Triple(1_920, 1_080, 4),
            Triple(4_000, 3_000, 4),
            Triple(3_000, 4_000, 4),
            Triple(12_000, 300, 4),
            Triple(300, 12_000, 4),
            Triple(4_097, 2_731, 2),
            Triple(7, 5, 4)
        )
        val budgets = listOf(1L, 1_000L, 4_000_000L, 12_800_000L, 16_000_000L)

        for ((width, height, modelScale) in cases) {
            for (budget in budgets) {
                val result = TiledOutputSize.calculate(width, height, modelScale, budget)
                val pixels = result.width.toLong() * result.height.toLong()
                assertTrue("Invalid dimensions for ${width}x${height}", result.width > 0 && result.height > 0)
                assertTrue("Budget exceeded for ${width}x${height}: $pixels > $budget", pixels <= budget)
                assertTrue("Scale exceeded model scale", result.scale <= modelScale.toFloat())
                if (budget >= 1_000L) {
                    val sourceRatio = width.toDouble() / height
                    val resultRatio = result.width.toDouble() / result.height
                    assertTrue(
                        "Aspect ratio drifted for ${width}x${height}",
                        kotlin.math.abs(sourceRatio - resultRatio) / sourceRatio < 0.04
                    )
                }
            }
        }
    }

}
