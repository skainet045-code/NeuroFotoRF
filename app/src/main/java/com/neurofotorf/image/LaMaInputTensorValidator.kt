package com.neurofotorf.image

import java.nio.FloatBuffer

/**
 * Validates the exact LaMa input contract before buffers cross the ONNX Runtime boundary.
 * Image is FLOAT32 RGB NCHW in [0, 1]; mask is FLOAT32 NCHW with binary 0/1 values.
 * Validation reads duplicates and never changes the caller's buffer position.
 */
object LaMaInputTensorValidator {
    fun validateImageNchw(values: FloatBuffer, shape: LongArray, width: Int, height: Int) {
        validateShape(shape, longArrayOf(1L, 3L, height.toLong(), width.toLong()), width, height, 3)
        validateValues(values, Math.multiplyExact(Math.multiplyExact(width, height), 3)) { value ->
            require(value.isFinite() && value in 0f..1f) {
                "LaMa image input must contain finite RGB values in [0, 1]"
            }
        }
    }

    fun validateMaskNchw(values: FloatBuffer, shape: LongArray, width: Int, height: Int) {
        validateShape(shape, longArrayOf(1L, 1L, height.toLong(), width.toLong()), width, height, 1)
        validateValues(values, Math.multiplyExact(width, height)) { value ->
            require(value == 0f || value == 1f) {
                "LaMa mask input must contain binary 0/1 values"
            }
        }
    }

    private fun validateShape(
        actual: LongArray,
        expected: LongArray,
        width: Int,
        height: Int,
        channels: Int
    ) {
        require(width > 0 && height > 0) { "LaMa input dimensions must be positive" }
        require(actual.contentEquals(expected)) { "LaMa input shape does not match its NCHW contract" }
        Math.multiplyExact(Math.multiplyExact(width, height), channels)
    }

    private inline fun validateValues(
        values: FloatBuffer,
        expectedCount: Int,
        validate: (Float) -> Unit
    ) {
        val buffer = values.duplicate()
        require(buffer.remaining() == expectedCount) {
            "LaMa input element count does not match its declared shape"
        }
        while (buffer.hasRemaining()) validate(buffer.get())
    }
}
