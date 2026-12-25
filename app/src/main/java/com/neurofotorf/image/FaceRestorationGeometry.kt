package com.neurofotorf.image

import kotlin.math.ceil
import kotlin.math.hypot

/**
 * Model-independent geometry for a future face-restoration adapter.
 * A validated detector box is an input; this class does not detect faces.
 */
object FaceRestorationGeometry {
    /**
     * Expands a face box to include surrounding context, clamped to the image.
     * The crop is square when the image can contain a square of the requested
     * size; narrow images produce a rectangular crop without clipping the face.
     */
    fun contextCrop(
        faceBounds: IntRect,
        imageWidth: Int,
        imageHeight: Int,
        contextScale: Float = 2.0f
    ): IntRect {
        require(imageWidth > 0 && imageHeight > 0)
        require(faceBounds.right <= imageWidth && faceBounds.bottom <= imageHeight)
        require(contextScale >= 1f && contextScale.isFinite())

        val faceSide = maxOf(faceBounds.width, faceBounds.height)
        val requestedSide = ceil(faceSide.toDouble() * contextScale).toInt()
            .coerceAtLeast(faceSide)
        val side = minOf(requestedSide, maxOf(imageWidth, imageHeight))
        val cropWidth = minOf(side, imageWidth)
        val cropHeight = minOf(side, imageHeight)
        val centerX = faceBounds.left + faceBounds.width / 2
        val centerY = faceBounds.top + faceBounds.height / 2
        val left = (centerX - cropWidth / 2).coerceIn(0, imageWidth - cropWidth)
        val top = (centerY - cropHeight / 2).coerceIn(0, imageHeight - cropHeight)
        return IntRect(left, top, left + cropWidth, top + cropHeight)
    }

    /**
     * Feather-composites a restored crop over its source crop. [faceBounds]
     * is crop-local. Pixels inside the face box use the restored result;
     * pixels outside fade smoothly to the original over [featherRadius].
     */
    fun blendRestoredCrop(
        sourceArgb: IntArray,
        restoredArgb: IntArray,
        width: Int,
        height: Int,
        faceBounds: IntRect,
        featherRadius: Float = 18f
    ): IntArray {
        require(width > 0 && height > 0)
        val pixelCount = width.toLong() * height.toLong()
        require(pixelCount <= Int.MAX_VALUE && sourceArgb.size.toLong() == pixelCount)
        require(restoredArgb.size == sourceArgb.size)
        require(faceBounds.right <= width && faceBounds.bottom <= height)
        require(featherRadius >= 0f && featherRadius.isFinite())

        if (featherRadius == 0f) {
            return sourceArgb.copyOf().also { out ->
                for (y in faceBounds.top until faceBounds.bottom) {
                    for (x in faceBounds.left until faceBounds.right) {
                        val index = y * width + x
                        out[index] = restoredArgb[index]
                    }
                }
            }
        }

        val out = sourceArgb.copyOf()
        for (y in 0 until height) {
            for (x in 0 until width) {
                val dx = when {
                    x < faceBounds.left -> (faceBounds.left - x).toFloat()
                    x >= faceBounds.right -> (x - faceBounds.right + 1).toFloat()
                    else -> 0f
                }
                val dy = when {
                    y < faceBounds.top -> (faceBounds.top - y).toFloat()
                    y >= faceBounds.bottom -> (y - faceBounds.bottom + 1).toFloat()
                    else -> 0f
                }
                val distance = hypot(dx, dy)
                val t = (1f - distance / featherRadius).coerceIn(0f, 1f)
                val weight = t * t * (3f - 2f * t)
                if (weight <= 0f) continue
                val index = y * width + x
                out[index] = blend(sourceArgb[index], restoredArgb[index], weight)
            }
        }
        return out
    }

    private fun blend(source: Int, restored: Int, weight: Float): Int {
        fun channel(shift: Int): Int {
            val a = source ushr shift and 0xff
            val b = restored ushr shift and 0xff
            return (a + (b - a) * weight).toInt().coerceIn(0, 255)
        }
        return (channel(24) shl 24) or (channel(16) shl 16) or
            (channel(8) shl 8) or channel(0)
    }
}
