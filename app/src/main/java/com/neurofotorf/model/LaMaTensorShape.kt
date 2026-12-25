package com.neurofotorf.model

/**
 * LaMa's exported graph leaves only the batch axis dynamic. ONNX Runtime reports
 * a symbolic/dynamic dimension as -1, while inference still supplies batch size 1.
 */
internal object LaMaTensorShape {
    fun matches(actual: LongArray, expected: LongArray): Boolean {
        if (actual.size != expected.size || expected.isEmpty()) return false
        if (actual[0] != 1L && actual[0] != -1L) return false
        return (1 until expected.size).all { index -> actual[index] == expected[index] }
    }
}
