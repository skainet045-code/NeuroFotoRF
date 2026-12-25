package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelEnhancerTest {
    @Test
    fun qualityModePreservesPixelCountAndAlpha() {
        val input = intArrayOf(0x804080C0.toInt(), 0xFF808080.toInt())
        val result = PixelEnhancer.process(input, 2, 1, PixelEnhancementMode.QUALITY)
        assertEquals(2, result.size)
        assertEquals(0x80, result[0] ushr 24)
        assertEquals(0xFF, result[1] ushr 24)
    }

    @Test
    fun detailModeChangesAHighContrastCenterPixel() {
        val input = intArrayOf(
            0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt(),
            0xFF000000.toInt(), 0xFF808080.toInt(), 0xFF000000.toInt(),
            0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF000000.toInt()
        )
        val result = PixelEnhancer.process(input, 3, 3, PixelEnhancementMode.DETAIL)
        assertNotEquals(input[4], result[4])
    }

    @Test
    fun allSharpeningModesPreserveOriginalAlphaChannel() {
        val input = intArrayOf(
            0x10000000, 0x20000000, 0x30000000,
            0x40808080, 0x80787878.toInt(), 0xA0000000.toInt(),
            0xB0000000.toInt(), 0xC0000000.toInt(), 0xD0000000.toInt()
        )
        val sharpeningModes = listOf(
            PixelEnhancementMode.DETAIL,
            PixelEnhancementMode.NATURAL_SHARP,
            PixelEnhancementMode.STRONG_SHARP
        )

        sharpeningModes.forEach { mode ->
            val result = PixelEnhancer.process(input, 3, 3, mode)
            input.indices.forEach { index ->
                assertEquals("$mode changed alpha at pixel $index", input[index] ushr 24, result[index] ushr 24)
            }
        }
    }

    @Test
    fun denoiseModeReducesAnIsolatedBrightNoisePixel() {
        val input = IntArray(9) { 0xFF000000.toInt() }
        input[4] = 0xFFFFFFFF.toInt()
        val result = PixelEnhancer.process(input, 3, 3, PixelEnhancementMode.DENOISE)
        assertTrue((result[4] ushr 16) < (input[4] ushr 16))
        assertTrue((result[4] and 255) < (input[4] and 255))
    }

    @Test
    fun processingDoesNotModifyCallerPixelBuffer() {
        val input = intArrayOf(
            0xFF000000.toInt(), 0xFF404040.toInt(), 0xFF808080.toInt(),
            0xFFC0C0C0.toInt(), 0xFFFFFFFF.toInt(), 0xFF202020.toInt()
        )
        val original = input.copyOf()

        PixelEnhancer.process(input, 3, 2, PixelEnhancementMode.DETAIL)

        assertTrue(input.contentEquals(original))
    }

    @Test
    fun qualityModeChangesColorWhilePreservingAlpha() {
        val input = intArrayOf(0xFF4080C0.toInt())
        val result = PixelEnhancer.process(input, 1, 1, PixelEnhancementMode.QUALITY)
        assertNotEquals(input[0], result[0])
        assertEquals(0xFF, result[0] ushr 24)
    }

    @Test
    fun reportsProgressForEveryCompletedRow() {
        val progress = mutableListOf<Pair<Int, Int>>()
        PixelEnhancer.process(intArrayOf(-1, -1, -1, -1), 2, 2, PixelEnhancementMode.DENOISE, onProgress = { done, total ->
            progress += done to total
        })
        assertEquals(listOf(1 to 2, 2 to 2), progress)
    }

    @Test
    fun cancellationStopsProcessing() {
        assertThrows(ProcessingCancelledException::class.java) {
            PixelEnhancer.process(intArrayOf(-1), 1, 1, PixelEnhancementMode.QUALITY, isCancelled = { true })
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMismatchedPixelBuffer() {
        PixelEnhancer.process(intArrayOf(-1), 2, 2, PixelEnhancementMode.QUALITY)
    }

    @Test
    fun naturalAndStrongSharpeningProduceVisibleDifferentStrengths() {
        val input = IntArray(9) { 0xFF505050.toInt() }
        input[4] = 0xFF787878.toInt()
        val natural = PixelEnhancer.process(input, 3, 3, PixelEnhancementMode.NATURAL_SHARP)
        val strong = PixelEnhancer.process(input, 3, 3, PixelEnhancementMode.STRONG_SHARP)
        assertNotEquals(input[4], natural[4])
        assertTrue((strong[4] ushr 16) > (natural[4] ushr 16))
    }

    @Test
    fun vibranceBoostsMutedColor() {
        val input = intArrayOf(0xFF786E64.toInt())
        val result = PixelEnhancer.process(input, 1, 1, PixelEnhancementMode.VIBRANT)
        assertNotEquals(input[0], result[0])
        assertEquals(0xFF, result[0] ushr 24)
    }

}
