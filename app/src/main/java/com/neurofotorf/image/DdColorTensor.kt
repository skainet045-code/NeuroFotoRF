package com.neurofotorf.image

import java.nio.FloatBuffer

/**
 * Float32 NCHW boundary for the proposed DDColor-Tiny contract:
 * RGB [1,3,512,512] -> Lab chroma [1,2,512,512].
 *
 * This codec deliberately does not own an OrtSession or model artifact.
 */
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
        val a = FloatArray(pixels) { values.get(offset + it) }
        val b = FloatArray(pixels) { values.get(offset + pixels + it) }
        require(a.all(Float::isFinite) && b.all(Float::isFinite)) {
            "DDColor output contains non-finite chroma values"
        }
        return Chroma(width, height, a, b)
    }
}
