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

    @Test
    fun fullX4IsReportedOnlyWhenTheOutputBudgetCanHoldIt() {
        val small = TiledOutputSize.calculate(
            sourceWidth = 640,
            sourceHeight = 480,
            modelScale = 4,
            maxOutputPixels = 16_000_000L
        )
        assertEquals(4f, small.scale, 0.0001f)
        assertEquals(2560, small.width)
        assertEquals(1920, small.height)

        val large = TiledOutputSize.calculate(
            sourceWidth = 8_000,
            sourceHeight = 6_000,
            modelScale = 4,
            maxOutputPixels = 16_000_000L
        )
        assertTrue(large.scale < 1f)
        assertTrue(large.width.toLong() * large.height.toLong() <= 16_000_000L)
    }

    @Test
    fun finalScaleReflectsTheActualMemoryBoundedOutputDimensions() {
        val result = TiledOutputSize.calculate(
            sourceWidth = 4_000,
            sourceHeight = 3_000,
            modelScale = 4,
            maxOutputPixels = 12_800_000L
        )
        val actualScaleX = result.width.toFloat() / 4_000f
        val actualScaleY = result.height.toFloat() / 3_000f

        assertEquals(result.scale, actualScaleX, 0.001f)
        assertEquals(result.scale, actualScaleY, 0.001f)
        assertTrue(result.scale < 4f)
    }

}
