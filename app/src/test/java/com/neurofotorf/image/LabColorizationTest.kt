package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LabColorizationTest {
    @Test
    fun zeroChromaReconstructsNeutralGrayscale() {
        val source = intArrayOf(0xff000000.toInt(), 0xff404040.toInt(), 0xff808080.toInt(), 0xffffffff.toInt())
        val l = LabColorization.extractLuminance(source, 2, 2)
        val result = LabColorization.applyChroma(l, FloatArray(4), FloatArray(4))
        for (i in result.indices) {
            val r = result[i] ushr 16 and 0xff
            val g = result[i] ushr 8 and 0xff
            val b = result[i] and 0xff
            assertEquals(r, g)
            assertEquals(g, b)
            assertEquals((source[i] ushr 16 and 0xff).toFloat(), r.toFloat(), 2f)
        }
    }

    @Test
    fun predictedChromaAddsColor() {
        val l = LabColorization.extractLuminance(intArrayOf(0xff808080.toInt()), 1, 1)
        val result = LabColorization.applyChroma(l, floatArrayOf(65f), floatArrayOf(40f))
        assertNotEquals(0xff808080.toInt(), result[0])
        assertNotEquals(result[0] ushr 16 and 0xff, result[0] ushr 8 and 0xff)
    }

    @Test
    fun nonFiniteChromaFallsBackToNeutralAndOutOfRangeIsClamped() {
        val l = LabColorization.extractLuminance(intArrayOf(0xff777777.toInt()), 1, 1)
        val neutral = LabColorization.applyChroma(l, floatArrayOf(Float.NaN), floatArrayOf(Float.POSITIVE_INFINITY))
        val clamped = LabColorization.applyChroma(l, floatArrayOf(1000f), floatArrayOf(-1000f))
        val explicitlyClamped = LabColorization.applyChroma(l, floatArrayOf(127f), floatArrayOf(-128f))
        assertEquals(explicitlyClamped[0], clamped[0])
        val red = neutral[0] ushr 16 and 0xff
        val green = neutral[0] ushr 8 and 0xff
        val blue = neutral[0] and 0xff
        assertTrue(kotlin.math.abs(red - green) <= 1)
        assertTrue(kotlin.math.abs(green - blue) <= 1)
    }


    @Test
    fun neutralGrayModelInputPreservesSourceLightness() {
        val source = intArrayOf(0xff804020.toInt(), 0xff204060.toInt())
        val neutral = LabColorization.neutralGrayPixels(source, 2, 1)
        for (pixel in neutral) {
            assertEquals(pixel ushr 16 and 0xff, pixel ushr 8 and 0xff)
            assertEquals(pixel ushr 8 and 0xff, pixel and 0xff)
        }
    }

    @Test
    fun rowCompositingPreservesExactNeutralSourceWhenChromaIsZero() {
        val source = intArrayOf(0xff202020.toInt(), 0xff808080.toInt(), 0xffe0e0e0.toInt())
        val result = LabColorization.colorizeRow(
            source, 0, 3, 1,
            FloatArray(4), FloatArray(4), 2, 2
        )
        assertEquals(source.toList(), result.toList())
    }

    @Test
    fun rowCompositingInterpolatesChromaAcrossSourceWidth() {
        val source = intArrayOf(0xff808080.toInt(), 0xff808080.toInt(), 0xff808080.toInt())
        val result = LabColorization.colorizeRow(
            source, 0, 3, 1,
            floatArrayOf(80f, -80f), floatArrayOf(0f, 0f), 2, 1
        )
        assertNotEquals(result.first(), result.last())
    }

    @Test
    fun invalidDimensionsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            LabColorization.extractLuminance(intArrayOf(0), 2, 1)
        }
        val l = LabColorization.extractLuminance(intArrayOf(0xff000000.toInt()), 1, 1)
        assertThrows(IllegalArgumentException::class.java) {
            LabColorization.applyChroma(l, FloatArray(0), FloatArray(1))
        }
    }
}
