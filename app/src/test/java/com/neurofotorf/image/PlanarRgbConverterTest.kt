package com.neurofotorf.image

import java.nio.FloatBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PlanarRgbConverterTest {
    @Test
    fun convertsPlanarRgbChannelsToArgbPixels() {
        val data = floatArrayOf(
            1f, 0f,       // red plane
            0f, 0.5f,     // green plane
            0.25f, 1f     // blue plane
        )

        val result = PlanarRgbConverter.toArgb(FloatBuffer.wrap(data), width = 2, height = 1)

        assertArrayEquals(
            intArrayOf(0xFFFF0040.toInt(), 0xFF0080FF.toInt()),
            result
        )
    }

    @Test
    fun clampsFiniteValuesToByteRange() {
        val data = FloatBuffer.wrap(floatArrayOf(-1f, 2f, 2f, -2f, -1f, 3f))

        val result = PlanarRgbConverter.toArgb(data, width = 2, height = 1)

        assertArrayEquals(
            intArrayOf(0xFF00FF00.toInt(), 0xFFFF00FF.toInt()),
            result
        )
    }

    @Test
    fun honorsCurrentBufferPosition() {
        val data = FloatBuffer.wrap(floatArrayOf(99f, 1f, 0f, 0f, 1f, 0f, 1f))
        data.position(1)

        val result = PlanarRgbConverter.toArgb(data, width = 2, height = 1)

        assertArrayEquals(
            intArrayOf(0xFFFF0000.toInt(), 0xFF00FFFF.toInt()),
            result
        )
    }

    @Test
    fun rejectsBuffersThatAreTooShort() {
        val data = FloatBuffer.wrap(floatArrayOf(1f, 0f, 0f, 1f, 0f))

        assertThrows(IllegalArgumentException::class.java) {
            PlanarRgbConverter.toArgb(data, width = 2, height = 1)
        }
    }

    @Test
    fun rejectsNonFiniteValues() {
        val data = FloatBuffer.wrap(floatArrayOf(Float.NaN, 0f, 0f))

        assertThrows(IllegalArgumentException::class.java) {
            PlanarRgbConverter.toArgb(data, width = 1, height = 1)
        }
    }
}
