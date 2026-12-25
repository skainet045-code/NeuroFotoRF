package com.neurofotorf.image

import java.nio.FloatBuffer
import kotlin.math.roundToInt

/**
 * Converts an ONNX RGB tensor in planar NCHW order into Android ARGB pixels.
 *
 * The supplied buffer may be a slice or have a non-zero position; conversion
 * starts at its current position and does not mutate that position.
 */
internal object PlanarRgbConverter {
    fun toArgb(data: FloatBuffer, width: Int, height: Int): IntArray {
        require(width > 0 && height > 0) { "Image dimensions must be positive" }
        val pixelCount = Math.multiplyExact(width, height)
        val requiredFloats = Math.multiplyExact(pixelCount, CHANNEL_COUNT)
        require(data.remaining() >= requiredFloats) {
            "RGB output buffer is too short: expected at least $requiredFloats floats"
        }

        val redOffset = data.position()
        val greenOffset = redOffset + pixelCount
        val blueOffset = greenOffset + pixelCount
        val pixels = IntArray(pixelCount)

        for (index in 0 until pixelCount) {
            val red = channelToByte(data.get(redOffset + index))
            val green = channelToByte(data.get(greenOffset + index))
            val blue = channelToByte(data.get(blueOffset + index))
            pixels[index] = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
        }
        return pixels
    }

    private fun channelToByte(value: Float): Int {
        require(value.isFinite()) { "Model output contains a non-finite value" }
        return (value.coerceIn(0f, 1f) * 255f).roundToInt()
    }

    private const val CHANNEL_COUNT = 3
}
