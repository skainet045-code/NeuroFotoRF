package com.neurofotorf.image

import android.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** Pure NCHW encoders for the LaMa image and binary hole-mask inputs. */
object LaMaTensorEncoder {
    fun imageNchw(pixels: IntArray, width: Int, height: Int): FloatBuffer {
        require(width > 0 && height > 0 && pixels.size == Math.multiplyExact(width, height))
        val buffer = ByteBuffer.allocateDirect(Math.multiplyExact(pixels.size, 12))
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (channel in 0..2) {
            for (pixel in pixels) {
                val value = when (channel) {
                    0 -> Color.red(pixel)
                    1 -> Color.green(pixel)
                    else -> Color.blue(pixel)
                }
                buffer.put(value / 255f)
            }
        }
        return buffer.apply { rewind() }
    }

    fun maskNchw(alpha: IntArray, width: Int, height: Int): FloatBuffer {
        require(width > 0 && height > 0 && alpha.size == Math.multiplyExact(width, height))
        val buffer = ByteBuffer.allocateDirect(Math.multiplyExact(alpha.size, 4))
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        alpha.forEach { buffer.put(if (it >= 128) 1f else 0f) }
        return buffer.apply { rewind() }
    }
}
