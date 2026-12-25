package com.neurofotorf.image

import kotlin.math.ceil

data class IntRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    init { require(left >= 0 && top >= 0 && right > left && bottom > top) }
}

/** Geometry helpers for mapping a painted mask to LaMa's fixed 512px input. */
object InpaintingGeometry {
    fun maskBounds(mask: ByteArray, width: Int, height: Int): IntRect? {
        require(width > 0 && height > 0)
        require(mask.size == Math.multiplyExact(width, height))
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        for (index in mask.indices) {
            if (mask[index].toInt() != 0) {
                val x = index % width
                val y = index / width
                minX = minOf(minX, x)
                minY = minOf(minY, y)
                maxX = maxOf(maxX, x)
                maxY = maxOf(maxY, y)
            }
        }
        return if (maxX < 0) null else IntRect(minX, minY, maxX + 1, maxY + 1)
    }

    /**
     * Splits a bounded damage region into overlapping source-space tiles.
     * The final tile on each axis is anchored to the region edge so there is
     * no uncovered strip when the dimension is not divisible by the stride.
     */
    fun overlappingTiles(
        region: IntRect,
        imageWidth: Int,
        imageHeight: Int,
        tileSize: Int = 512,
        overlap: Int = 64
    ): List<IntRect> {
        require(imageWidth > 0 && imageHeight > 0)
        require(region.right <= imageWidth && region.bottom <= imageHeight)
        require(tileSize > 0)
        require(overlap >= 0 && overlap < tileSize)
        val tileWidth = minOf(tileSize, region.width)
        val tileHeight = minOf(tileSize, region.height)
        val xs = tileStarts(region.left, region.right, tileWidth, overlap)
        val ys = tileStarts(region.top, region.bottom, tileHeight, overlap)
        return buildList(xs.size * ys.size) {
            for (top in ys) {
                for (left in xs) {
                    add(IntRect(left, top, left + tileWidth, top + tileHeight))
                }
            }
        }
    }

    private fun tileStarts(start: Int, end: Int, tileSize: Int, overlap: Int): List<Int> {
        val length = end - start
        if (length <= tileSize) return listOf(start)
        val stride = tileSize - overlap
        val lastStart = end - tileSize
        val starts = ArrayList<Int>()
        var current = start
        while (current < lastStart) {
            starts.add(current)
            current += stride
        }
        if (starts.lastOrNull() != lastStart) starts.add(lastStart)
        return starts
    }

    fun contextCrop(
        bounds: IntRect,
        imageWidth: Int,
        imageHeight: Int,
        contextScale: Float = 1.5f
    ): IntRect {
        require(imageWidth > 0 && imageHeight > 0)
        require(bounds.right <= imageWidth && bounds.bottom <= imageHeight)
        require(contextScale >= 1f && contextScale.isFinite())
        val damageSide = maxOf(bounds.width, bounds.height)
        val desiredSide = ceil(damageSide * contextScale).toInt()
        // Keep the model crop square whenever the image can contain it. If the
        // painted region itself exceeds the short image edge, include the whole
        // damage region and accept a rectangular crop rather than clipping it.
        val side = minOf(desiredSide, minOf(imageWidth, imageHeight))
            .coerceAtLeast(damageSide)
        val cropWidth = minOf(side, imageWidth)
        val cropHeight = minOf(side, imageHeight)
        val centerX = (bounds.left + bounds.right) / 2
        val centerY = (bounds.top + bounds.bottom) / 2
        val left = (centerX - cropWidth / 2).coerceIn(0, imageWidth - cropWidth)
        val top = (centerY - cropHeight / 2).coerceIn(0, imageHeight - cropHeight)
        return IntRect(left, top, left + cropWidth, top + cropHeight)
    }
}
