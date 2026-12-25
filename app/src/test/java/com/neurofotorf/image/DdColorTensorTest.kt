package com.neurofotorf.image

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DdColorTensorTest {
    @Test fun inputIsRgbPlanarFloat32Nchw() {
        val buffer = DdColorTensor.encodeInput(intArrayOf(0xff804020.toInt()))
        assertEquals(3, buffer.remaining())
        assertEquals(128f / 255f, buffer.get(), 0.0001f)
        assertEquals(64f / 255f, buffer.get(), 0.0001f)
        assertEquals(32f / 255f, buffer.get(), 0.0001f)
    }

    @Test fun outputSplitsLabChromaPlanesWithoutMovingSourceBuffer() {
        val buffer = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(floatArrayOf(12f, 13f, -4f, -5f)).flip()
        val chroma = DdColorTensor.decodeOutput(buffer, 2, 1)
        assertEquals(listOf(12f, 13f), chroma.a.toList())
        assertEquals(listOf(-4f, -5f), chroma.b.toList())
        assertEquals(0, buffer.position())
    }

    @Test fun outputRejectsUnexpectedElementCount() {
        val buffer = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(1f).flip()
        assertThrows(IllegalArgumentException::class.java) {
            DdColorTensor.decodeOutput(buffer, 2, 2)
        }
    }

    @Test fun outputRejectsInvalidDimensions() {
        val buffer = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder()).asFloatBuffer()
        assertThrows(IllegalArgumentException::class.java) {
            DdColorTensor.decodeOutput(buffer, 0, 1)
        }
    }
}
