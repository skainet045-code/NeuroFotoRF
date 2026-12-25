package com.neurofotorf.image

import java.nio.FloatBuffer

/** Float32 NCHW boundary helpers for the manifest-pinned DDColor graph. */
internal object DdColorTensor {
    data class Chroma(val width: Int, val height: Int, val a: FloatArray, val b: FloatArray)

    fun encodeInput(neutralGrayArgb: IntArray): FloatBuffer =
        RgbNchwTensor.toInputBuffer(neutralGrayArgb)

    fun decodeOutput(buffer: FloatBuffer, width: Int, height: Int): Chroma {
        require(width > 0 && height > 0) { "Chroma dimensions must be positive" }
        val pixels = Math.multiplyExact(width, height)
        val expected = Math.multiplyExact(pixels, 2)
        require(buffer.remaining() == expected) {
            "Expected $expected DDColor output values, got ${buffer.remaining()}"
        }
        val values = buffer.duplicate()
        val offset = values.position()
        return Chroma(
            width = width,
            height = height,
            a = FloatArray(pixels) { values.get(offset + it) },
            b = FloatArray(pixels) { values.get(offset + pixels + it) }
        )
    }
}
