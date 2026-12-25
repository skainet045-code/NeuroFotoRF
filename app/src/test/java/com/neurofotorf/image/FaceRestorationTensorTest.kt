package com.neurofotorf.image

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FaceRestorationTensorTest {
    @Test fun inputIsRgbPlanarFloat32NchwAndNormalized() {
        val buffer = FaceRestorationTensor.encodeInput(intArrayOf(0xff804020.toInt()), 1, 1)
        assertEquals(3, buffer.remaining())
        assertEquals(128f / 127.5f - 1f, buffer.get(), 0.0001f)
        assertEquals(64f / 127.5f - 1f, buffer.get(), 0.0001f)
        assertEquals(32f / 127.5f - 1f, buffer.get(), 0.0001f)
    }

    @Test fun outputConvertsPlanarRgbBackToArgb() {
        val buffer = ByteBuffer.allocateDirect(12).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(floatArrayOf(-1f, 0f, 1f)).flip()
        val pixel = FaceRestorationTensor.decodeOutput(buffer, 1, 1).single()
        assertEquals(0xff0080ff.toInt(), pixel)
    }

    @Test fun outputClampsOutOfRangeValues() {
        val buffer = ByteBuffer.allocateDirect(12).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(floatArrayOf(-2f, 0f, 2f)).flip()
        assertEquals(0xff0080ff.toInt(), FaceRestorationTensor.decodeOutput(buffer, 1, 1).single())
    }

    @Test fun rejectsWrongTensorLength() {
        val buffer = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(0f).flip()
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationTensor.decodeOutput(buffer, 1, 1)
        }
    }

    @Test fun rejectsPixelDimensionMismatch() {
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationTensor.encodeInput(intArrayOf(0), 2, 1)
        }
    }

    @Test fun rejectsNonFiniteModelOutput() {
        val buffer = ByteBuffer.allocateDirect(12).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(floatArrayOf(Float.NaN, 0f, 0f)).flip()
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationTensor.decodeOutput(buffer, 1, 1)
        }
    }
}
