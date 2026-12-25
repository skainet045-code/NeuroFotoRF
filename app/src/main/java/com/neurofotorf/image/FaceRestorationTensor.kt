package com.neurofotorf.image

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.roundToInt

/**
 * GFPGAN-style face-restoration tensor contract.
 *
 * Input/output are RGB planar NCHW float32 in [-1, 1]. This class deliberately
 * contains no model/session code: an approved checkpoint adapter must validate
 * its own ONNX metadata before calling these conversion helpers.
 */
object FaceRestorationTensor {
    fun encodeInput(argbPixels: IntArray, width: Int, height: Int): FloatBuffer {
        require(width > 0 && height > 0)
        val pixelCount = width.toLong() * height
        require(pixelCount <= Int.MAX_VALUE / 12 && argbPixels.size.toLong() == pixelCount) {
            "Pixel count does not match dimensions"
        }
        val count = pixelCount.toInt()
        val buffer = ByteBuffer.allocateDirect(count * 3 * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (channelShift in intArrayOf(16, 8, 0)) {
            for (pixel in argbPixels) {
                val value = (pixel ushr channelShift) and 0xff
                buffer.put(value / 127.5f - 1f)
            }
        }
        return buffer.apply { flip() }
    }

    /** Decodes exactly [3, height, width] RGB planes in [-1, 1] to ARGB pixels. */
    fun decodeOutput(output: FloatBuffer, width: Int, height: Int): IntArray {
        require(width > 0 && height > 0)
        val pixelCountLong = width.toLong() * height
        require(pixelCountLong <= Int.MAX_VALUE / 3)
        val pixelCount = pixelCountLong.toInt()
        require(output.remaining() == pixelCount * 3) {
            "Expected ${pixelCount * 3} output floats, got ${output.remaining()}"
        }
        val red = FloatArray(pixelCount)
        val green = FloatArray(pixelCount)
        val blue = FloatArray(pixelCount)
        for (i in 0 until pixelCount) red[i] = output.get()
        for (i in 0 until pixelCount) green[i] = output.get()
        for (i in 0 until pixelCount) blue[i] = output.get()

        fun byte(value: Float): Int {
            require(value.isFinite()) { "Face model output contains NaN or infinity" }
            return (((value.coerceIn(-1f, 1f) + 1f) * 127.5f).roundToInt())
                .coerceIn(0, 255)
        }

        return IntArray(pixelCount) { i ->
            (0xff shl 24) or (byte(red[i]) shl 16) or
                (byte(green[i]) shl 8) or byte(blue[i])
        }
    }
}
