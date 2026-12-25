package com.neurofotorf.image

import kotlin.math.ceil
import kotlin.math.hypot

/**
 * Geometry and compositing primitives for a future face-restoration adapter.
 * A face detector must supply a validated box; this class does not detect faces.
 */
object FaceRestorationGeometry {
    fun contextCrop(
        faceBounds: IntRect,
        imageWidth: Int,
        imageHeight: Int,
        contextScale: Float = 2.0f
    ): IntRect {
        require(imageWidth > 0 && imageHeight > 0)
        require(
            faceBounds.left >= 0 && faceBounds.top >= 0 &&
                faceBounds.right <= imageWidth && faceBounds.bottom <= imageHeight &&
                faceBounds.right > faceBounds.left && faceBounds.bottom > faceBounds.top
        ) { "Face bounds must be a non-empty rectangle inside the image" }
        require(contextScale >= 1f && contextScale.isFinite())
        val side = ceil(maxOf(faceBounds.width, faceBounds.height) * contextScale)
            .toInt().coerceAtLeast(maxOf(faceBounds.width, faceBounds.height))
            .coerceAtMost(maxOf(imageWidth, imageHeight))
        val cropWidth = minOf(side, imageWidth)
        val cropHeight = minOf(side, imageHeight)
        val centerX = (faceBounds.left + faceBounds.right) / 2
        val centerY = (faceBounds.top + faceBounds.bottom) / 2
        val left = (centerX - cropWidth / 2).coerceIn(0, imageWidth - cropWidth)
        val top = (centerY - cropHeight / 2).coerceIn(0, imageHeight - cropHeight)
        return IntRect(left, top, left + cropWidth, top + cropHeight)
    }

    /**
     * Feather-composites a restored crop over its source crop. The supplied face
     * box is crop-local. Outside the face box, weight falls smoothly to zero
     * across [featherRadius] pixels, avoiding a hard rectangular paste seam.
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
        require(sourceArgb.size.toLong() == width.toLong() * height)
        require(restoredArgb.size == sourceArgb.size)
        require(
            faceBounds.left >= 0 && faceBounds.top >= 0 &&
                faceBounds.right <= width && faceBounds.bottom <= height &&
                faceBounds.right > faceBounds.left && faceBounds.bottom > faceBounds.top
        ) { "Face bounds must be a non-empty rectangle inside the crop" }
        require(featherRadius >= 0f && featherRadius.isFinite())
        if (featherRadius == 0f) {
            return sourceArgb.copyOf().also { out ->
                for (y in faceBounds.top until faceBounds.bottom) {
                    for (x in faceBounds.left until faceBounds.right) {
                        val i = y * width + x
                        out[i] = restoredArgb[i]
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
