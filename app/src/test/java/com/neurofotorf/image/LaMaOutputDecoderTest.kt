package com.neurofotorf.image

import android.graphics.Color
import java.nio.FloatBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LaMaOutputDecoderTest {
    @Test fun decodesPlanarRgbAndPreservesInputBufferPosition() {
        // NCHW: R=[255, 0], G=[0, 128], B=[128, 255]
        val values = FloatBuffer.wrap(floatArrayOf(255f, 0f, 0f, 128f, 128f, 255f))
        values.position(0)
        val pixels = LaMaOutputDecoder.decodeRgbNchw(values, longArrayOf(1, 3, 1, 2), 2, 1)
        assertEquals(Color.rgb(255, 0, 128), pixels[0])
        assertEquals(Color.rgb(0, 128, 255), pixels[1])
        assertEquals(0, values.position())
    }

    @Test fun clampsFiniteOutOfRangeChannels() {
        val pixels = LaMaOutputDecoder.decodeRgbNchw(
            FloatBuffer.wrap(floatArrayOf(-4f, 300f, 12f)),
            longArrayOf(1, 3, 1, 1), 1, 1
        )
        assertEquals(Color.rgb(0, 255, 12), pixels[0])
    }

    @Test fun rejectsUnexpectedShape() {
        assertThrows(IllegalArgumentException::class.java) {
            LaMaOutputDecoder.decodeRgbNchw(
                FloatBuffer.wrap(FloatArray(3)), longArrayOf(1, 1, 1, 3), 1, 1
            )
        }
    }

    @Test fun rejectsWrongElementCount() {
        assertThrows(IllegalArgumentException::class.java) {
            LaMaOutputDecoder.decodeRgbNchw(
                FloatBuffer.wrap(floatArrayOf(1f, 2f)), longArrayOf(1, 3, 1, 1), 1, 1
            )
        }
    }

    @Test fun rejectsNanAndInfinity() {
        listOf(Float.NaN, Float.POSITIVE_INFINITY).forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) {
                LaMaOutputDecoder.decodeRgbNchw(
                    FloatBuffer.wrap(floatArrayOf(invalid, 0f, 0f)),
                    longArrayOf(1, 3, 1, 1), 1, 1
                )
            }
        }
    }
}
