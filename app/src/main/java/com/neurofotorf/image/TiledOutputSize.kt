package com.neurofotorf.image

import kotlin.math.roundToInt
import kotlin.math.sqrt

data class TiledOutputDimensions(
    val width: Int,
    val height: Int,
    val scale: Float
)

data class TiledInputDimensions(val width: Int, val height: Int)

/**
 * Keeps the assembled bitmap below a memory budget while preserving the model's
 * full scale for smaller photos. Tiles are inferred at the model's native scale
 * and only resized when they are composited onto the final bitmap.
 */
object TiledOutputSize {
    /**
     * Smallest model input whose native-scale output covers the requested result.
     * Ceiling division keeps the last output row/column available for clipping.
     */
    fun inferenceInputDimensions(
        outputWidth: Int,
        outputHeight: Int,
        modelScale: Int
    ): TiledInputDimensions {
        require(outputWidth > 0 && outputHeight > 0)
        require(modelScale > 0)
        return TiledInputDimensions(
            ((outputWidth.toLong() + modelScale - 1L) / modelScale).toInt(),
            ((outputHeight.toLong() + modelScale - 1L) / modelScale).toInt()
        )
    }

    /** Conservative ARGB_8888 output budget based on the app's Dalvik heap class. */
    fun maxOutputPixelsForMemoryClass(memoryClassMb: Int): Long =
        (memoryClassMb.coerceAtLeast(0).toLong() * 25_000L)
            .coerceIn(4_000_000L, 16_000_000L)

    fun calculate(
        sourceWidth: Int,
        sourceHeight: Int,
        modelScale: Int,
        maxOutputPixels: Long
    ): TiledOutputDimensions {
        require(sourceWidth > 0 && sourceHeight > 0)
        require(modelScale > 0)
        require(maxOutputPixels > 0)

        val sourcePixels = sourceWidth.toDouble() * sourceHeight.toDouble()
        var effectiveScale = minOf(
            modelScale.toDouble(),
            sqrt(maxOutputPixels.toDouble() / sourcePixels)
        )
        var outputWidth = (sourceWidth * effectiveScale).roundToInt().coerceAtLeast(1)
        var outputHeight = (sourceHeight * effectiveScale).roundToInt().coerceAtLeast(1)

        // Account for rounding at the image edges so the configured pixel budget
        // is never exceeded.
        while (outputWidth.toLong() * outputHeight.toLong() > maxOutputPixels) {
            effectiveScale *= 0.999
            outputWidth = (sourceWidth * effectiveScale).roundToInt().coerceAtLeast(1)
            outputHeight = (sourceHeight * effectiveScale).roundToInt().coerceAtLeast(1)
        }

        return TiledOutputDimensions(outputWidth, outputHeight, effectiveScale.toFloat())
    }
}
