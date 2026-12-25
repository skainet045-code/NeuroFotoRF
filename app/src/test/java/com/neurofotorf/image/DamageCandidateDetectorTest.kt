package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DamageCandidateDetectorTest {
    @Test
    fun detectsLongDarkHorizontalScratchOnUniformPaper() {
        val width = 96
        val height = 64
        val pixels = IntArray(width * height) { 0xffd0d0d0.toInt() }
        for (x in 12..82) pixels[31 * width + x] = 0xff303030.toInt()

        val result = DamageCandidateDetector.detectPixels(pixels, width, height)

        assertTrue(result.candidatePixels > 20)
        assertTrue(result.mask[31 * width + 40].toInt() != 0)
        // The proposed repair region must cover the scratch width, not just its centerline.
        assertTrue(result.mask[30 * width + 40].toInt() != 0)
        assertTrue(result.mask[32 * width + 40].toInt() != 0)
        assertTrue(result.coverage < 0.15f)
    }

    @Test
    fun detectsVerticalScratch() {
        val width = 64
        val height = 96
        val pixels = IntArray(width * height) { 0xffc8c8c8.toInt() }
        for (y in 10..84) pixels[y * width + 28] = 0xff252525.toInt()

        val result = DamageCandidateDetector.detectPixels(pixels, width, height)

        assertTrue(result.mask[42 * width + 28].toInt() != 0)
    }

    @Test
    fun rejectsDenseRepeatedLinesInsteadOfSuggestingLargeRepairArea() {
        val width = 96
        val height = 96
        val pixels = IntArray(width * height) { 0xffeeeeee.toInt() }
        for (y in 4 until height step 5) {
            for (x in 2 until width - 2) pixels[y * width + x] = 0xff303030.toInt()
        }

        val result = DamageCandidateDetector.detectPixels(pixels, width, height)

        assertEquals(0, result.candidatePixels)
    }

    @Test
    fun ignoresUniformUndamagedPhoto() {
        val pixels = IntArray(80 * 60) { 0xffa0a0a0.toInt() }

        val result = DamageCandidateDetector.detectPixels(pixels, 80, 60)

        assertEquals(0, result.candidatePixels)
    }

    @Test
    fun rejectsIsolatedSinglePixelNoise() {
        val width = 40
        val height = 40
        val pixels = IntArray(width * height) { 0xffa0a0a0.toInt() }
        pixels[20 * width + 20] = 0xffffffff.toInt()

        val result = DamageCandidateDetector.detectPixels(pixels, width, height)

        assertEquals(0, result.candidatePixels)
    }

    @Test
    fun tinyImageReturnsEmptyMaskInsteadOfFailing() {
        val result = DamageCandidateDetector.detectPixels(
            intArrayOf(0xff000000.toInt(), 0xffffffff.toInt()), 1, 2
        )
        assertEquals(2, result.mask.size)
        assertEquals(0, result.candidatePixels)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMismatchedPixelBuffer() {
        DamageCandidateDetector.detectPixels(IntArray(10), 5, 5)
    }
}
