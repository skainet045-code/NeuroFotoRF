package com.neurofotorf.image

import java.nio.FloatBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RgbNchwTensorTest {
    @Test
    fun inputBufferUsesPlanarRgbOrderAndNormalizesBytes() {
        val buffer = RgbNchwTensor.toInputBuffer(
            intArrayOf(0xFF010203.toInt(), 0xFFFE8040.toInt())
        )

        assertTrue(buffer.isDirect)
        assertEquals(6, buffer.remaining())
        assertEquals(1f / 255f, buffer.get(0), 0.000001f)
        assertEquals(254f / 255f, buffer.get(1), 0.000001f)
        assertEquals(2f / 255f, buffer.get(2), 0.000001f)
        assertEquals(128f / 255f, buffer.get(3), 0.000001f)
        assertEquals(3f / 255f, buffer.get(4), 0.000001f)
        assertEquals(64f / 255f, buffer.get(5), 0.000001f)
    }

    @Test
    fun outputBufferConvertsPlanarRgbToOpaqueArgbAndClamps() {
        val output = FloatBuffer.wrap(
            floatArrayOf(1.2f, -0.1f, 0.5f, 0.25f, 0f, 0.75f)
        )

        val pixels = RgbNchwTensor.toArgbPixels(output, width = 2, height = 1)

        assertEquals(0xFFFF8000.toInt(), pixels[0])
        assertEquals(0xFF0040BF.toInt(), pixels[1])
        assertEquals(0, output.position())
    }

    @Test
    fun outputBufferReadsFromCurrentPositionWithoutMutatingIt() {
        val output = FloatBuffer.wrap(floatArrayOf(-1f, 0.5f, 0.25f, 1f)).apply {
            position(1)
        }

        val pixels = RgbNchwTensor.toArgbPixels(output, width = 1, height = 1)

        assertEquals(0xFF8040FF.toInt(), pixels.single())
        assertEquals(1, output.position())
    }

    @Test(expected = IllegalArgumentException::class)
    fun outputBufferRejectsWrongElementCount() {
        RgbNchwTensor.toArgbPixels(FloatBuffer.wrap(floatArrayOf(0f, 0f, 0f)), 2, 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun outputBufferRejectsNonFiniteValues() {
        RgbNchwTensor.toArgbPixels(
            FloatBuffer.wrap(floatArrayOf(Float.NaN, 0f, 0f)),
            width = 1,
            height = 1
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun outputBufferRejectsNonPositiveDimensions() {
        RgbNchwTensor.toArgbPixels(FloatBuffer.wrap(floatArrayOf()), width = 0, height = 1)
    }

    @Test(expected = ArithmeticException::class)
    fun outputBufferRejectsDimensionsThatOverflowElementCount() {
        RgbNchwTensor.toArgbPixels(FloatBuffer.wrap(floatArrayOf()), Int.MAX_VALUE, Int.MAX_VALUE)
    }
}