package com.neurofotorf.image

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class LaMaTensorEncoderTest {
    @Test fun imageUsesPlanarRgbNchwAndNormalizesToZeroOne() {
        val pixels = intArrayOf(Color.rgb(255, 128, 0), Color.rgb(0, 64, 255))
        val values = LaMaTensorEncoder.imageNchw(pixels, 2, 1)
        assertEquals(6, values.remaining())
        assertEquals(1f, values.get(0), 0.0001f)
        assertEquals(0f, values.get(1), 0.0001f)
        assertEquals(128f / 255f, values.get(2), 0.0001f)
        assertEquals(64f / 255f, values.get(3), 0.0001f)
        assertEquals(0f, values.get(4), 0.0001f)
        assertEquals(1f, values.get(5), 0.0001f)
    }

    @Test fun maskIsBinaryWithOneMeaningFill() {
        val values = LaMaTensorEncoder.maskNchw(intArrayOf(0, 127, 128, 255), 2, 2)
        assertEquals(listOf(0f, 0f, 1f, 1f), List(4) { values.get(it) })
    }

    @Test(expected = IllegalArgumentException::class)
    fun imageRejectsWrongPixelCount() {
        LaMaTensorEncoder.imageNchw(intArrayOf(0), 2, 2)
    }
}
