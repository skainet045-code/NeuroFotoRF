package com.neurofotorf.image

import java.nio.FloatBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LaMaInputTensorValidatorTest {
    @Test fun acceptsNormalizedPlanarImageAndPreservesPosition() {
        val values = FloatBuffer.wrap(floatArrayOf(1f, 0f, 0.5f, 0f, 0.25f, 1f))
        values.position(1)
        // The declared contract covers the remaining buffer, not already-consumed values.
        assertThrows(IllegalArgumentException::class.java) {
            LaMaInputTensorValidator.validateImageNchw(values, longArrayOf(1, 3, 1, 2), 2, 1)
        }
        assertEquals(1, values.position())

        values.position(0)
        LaMaInputTensorValidator.validateImageNchw(values, longArrayOf(1, 3, 1, 2), 2, 1)
        assertEquals(0, values.position())
    }

    @Test fun acceptsBinaryMaskAndPreservesPosition() {
        val values = FloatBuffer.wrap(floatArrayOf(0f, 1f, 1f, 0f))
        LaMaInputTensorValidator.validateMaskNchw(values, longArrayOf(1, 1, 2, 2), 2, 2)
        assertEquals(0, values.position())
    }

    @Test fun rejectsImageShapeAndElementCountMismatch() {
        assertThrows(IllegalArgumentException::class.java) {
            LaMaInputTensorValidator.validateImageNchw(
                FloatBuffer.wrap(FloatArray(6)), longArrayOf(1, 1, 2, 3), 2, 1
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            LaMaInputTensorValidator.validateImageNchw(
                FloatBuffer.wrap(FloatArray(5)), longArrayOf(1, 3, 1, 2), 2, 1
            )
        }
    }

    @Test fun rejectsNonFiniteAndOutOfRangeImageValues() {
        listOf(Float.NaN, Float.POSITIVE_INFINITY, -0.01f, 1.01f).forEach { invalid ->
            val values = FloatArray(6)
            values[2] = invalid
            assertThrows(IllegalArgumentException::class.java) {
                LaMaInputTensorValidator.validateImageNchw(
                    FloatBuffer.wrap(values), longArrayOf(1, 3, 1, 2), 2, 1
                )
            }
        }
    }

    @Test fun rejectsNonBinaryMaskValues() {
        listOf(0.5f, -1f, Float.NaN).forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) {
                LaMaInputTensorValidator.validateMaskNchw(
                    FloatBuffer.wrap(floatArrayOf(0f, invalid)),
                    longArrayOf(1, 1, 1, 2), 2, 1
                )
            }
        }
    }

    @Test fun rejectsNonPositiveDimensions() {
        assertThrows(IllegalArgumentException::class.java) {
            LaMaInputTensorValidator.validateMaskNchw(
                FloatBuffer.wrap(FloatArray(0)), longArrayOf(1, 1, 0, 2), 2, 0
            )
        }
    }
}
