package com.neurofotorf.image

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.roundToInt

/** Converts Android ARGB pixels to and from the Real-ESRGAN planar RGB NCHW tensor contract. */
internal object RgbNchwTensor {
    /** Creates a direct FloatBuffer containing R plane, G plane, then B plane in [0, 1]. */
    fun toInputBuffer(pixels: IntArray): FloatBuffer {
        require(pixels.isNotEmpty()) { "Input pixel array must not be empty" }
        val floatCount = Math.multiplyExact(pixels.size, CHANNELS)
        val byteCount = Math.multiplyExact(floatCount, Float.SIZE_BYTES)
        val buffer = ByteBuffer.allocateDirect(byteCount)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()

        for (channel in 0 until CHANNELS) {
            for (pixel in pixels) {
                val component = when (channel) {
                    RED -> pixel ushr 16 and 0xFF
                    GREEN -> pixel ushr 8 and 0xFF
                    else -> pixel and 0xFF
                }
                buffer.put(component / 255f)
            }
        }
        buffer.rewind()
        return buffer
    }

    /** Converts a planar RGB NCHW output buffer to opaque ARGB pixels without changing its position. */
    fun toArgbPixels(buffer: FloatBuffer, width: Int, height: Int): IntArray {
        require(width > 0 && height > 0) { "Output dimensions must be positive" }
        val pixelCount = Math.multiplyExact(width, height)
        val expectedFloatCount = Math.multiplyExact(pixelCount, CHANNELS)
        require(buffer.remaining() == expectedFloatCount) {
            "Expected $expectedFloatCount output values, got ${buffer.remaining()}"
        }

        val values = buffer.duplicate()
        val baseOffset = values.position()
        val greenOffset = pixelCount
        val blueOffset = pixelCount * 2
        return IntArray(pixelCount) { index ->
            val red = toByte(values.get(baseOffset + index))
            val green = toByte(values.get(baseOffset + greenOffset + index))
            val blue = toByte(values.get(baseOffset + blueOffset + index))
            (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
        }
    }

    private fun toByte(value: Float): Int {
        require(value.isFinite()) { "Model output contains a non-finite value" }
        return (value.coerceIn(0f, 1f) * 255f).roundToInt()
    }

    private const val CHANNELS = 3
    private const val RED = 0
    private const val GREEN = 1
}