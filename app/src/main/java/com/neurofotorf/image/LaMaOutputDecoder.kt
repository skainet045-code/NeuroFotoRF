package com.neurofotorf.image

import android.graphics.Color
import java.nio.FloatBuffer

/**
 * Decodes the pinned LaMa export contract: FLOAT32 RGB in NCHW order,
 * shape [1, 3, height, width], values expressed on the 0..255 scale.
 *
 * The source buffer is not mutated. Non-finite values and shape mismatches
 * fail closed instead of silently turning corrupted model output into pixels.
 */
object LaMaOutputDecoder {
    fun decodeRgbNchw(
        values: FloatBuffer,
        shape: LongArray,
        width: Int,
        height: Int
    ): IntArray {
        require(width > 0 && height > 0) { "LaMa output dimensions must be positive" }
        val plane = Math.multiplyExact(width, height)
        val expected = Math.multiplyExact(plane, 3)
        require(shape.contentEquals(longArrayOf(1L, 3L, height.toLong(), width.toLong()))) {
            "LaMa output shape does not match [1, 3, H, W]"
        }
        val buffer = values.duplicate()
        require(buffer.remaining() == expected) {
            "LaMa output element count does not match its declared shape"
        }
        val red = FloatArray(plane)
        val green = FloatArray(plane)
        val blue = FloatArray(plane)
        for (index in 0 until plane) {
            red[index] = checkedChannel(buffer.get())
            green[index] = checkedChannel(buffer.get())
            blue[index] = checkedChannel(buffer.get())
        }
        return IntArray(plane) { index ->
            Color.argb(255, red[index].toInt(), green[index].toInt(), blue[index].toInt())
        }
    }

    private fun checkedChannel(value: Float): Int {
        require(value.isFinite()) { "LaMa output contains a non-finite channel value" }
        return value.coerceIn(0f, 255f).toInt()
    }
}
