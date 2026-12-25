package com.neurofotorf.image

data class Tile(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/** Pure Kotlin tile planning and pixel helpers used by the Android bitmap compositor. */
object ImageTiler {
    fun createTiles(
        width: Int,
        height: Int,
        tileSize: Int = 256,
        overlap: Int = 16
    ): List<Tile> {
        require(width > 0 && height > 0)
        require(tileSize > 0 && overlap >= 0 && overlap.toLong() * 2L < tileSize.toLong())
        val stride = tileSize - overlap

        fun starts(length: Int): List<Int> = buildList {
            var position = 0
            while (true) {
                add(position)
                if (position.toLong() + tileSize.toLong() >= length.toLong()) break
                position = Math.addExact(position, stride)
            }
        }

        val xStarts = starts(width)
        val yStarts = starts(height)
        return buildList {
            for (top in yStarts) {
                for (left in xStarts) {
                    add(
                        Tile(
                            left = left,
                            top = top,
                            right = minOf(left.toLong() + tileSize, width.toLong()).toInt(),
                            bottom = minOf(top.toLong() + tileSize, height.toLong()).toInt()
                        )
                    )
                }
            }
        }
    }

    /** Pads a compact row-major edge tile by repeating its final column and row. */
    fun padTilePixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        tileSize: Int
    ): IntArray {
        require(width > 0 && height > 0 && tileSize > 0)
        require(width <= tileSize && height <= tileSize) { "Tile dimensions exceed padded size" }
        val sourceCount = Math.multiplyExact(width, height)
        require(pixels.size == sourceCount) { "Pixel count does not match tile dimensions" }
        val paddedCount = Math.multiplyExact(tileSize, tileSize)
        val padded = IntArray(paddedCount)

        for (y in 0 until height) {
            val sourceOffset = y * width
            val targetOffset = y * tileSize
            System.arraycopy(pixels, sourceOffset, padded, targetOffset, width)
            val edgePixel = padded[targetOffset + width - 1]
            for (x in width until tileSize) {
                padded[targetOffset + x] = edgePixel
            }
        }

        val lastRowOffset = (height - 1) * tileSize
        for (y in height until tileSize) {
            System.arraycopy(padded, lastRowOffset, padded, y * tileSize, tileSize)
        }
        return padded
    }

    /** Mutates ARGB pixels so only incoming left/top overlap edges are feathered. */
    fun applyFeatherAlpha(
        pixels: IntArray,
        width: Int,
        height: Int,
        overlap: Int,
        hasLeftNeighbor: Boolean,
        hasTopNeighbor: Boolean
    ) {
        require(width > 0 && height > 0 && overlap >= 0)
        require(pixels.size == Math.multiplyExact(width, height)) {
            "Pixel count does not match tile dimensions"
        }
        if (overlap == 0 || (!hasLeftNeighbor && !hasTopNeighbor)) return
        require(!hasLeftNeighbor || overlap <= width) { "Left overlap exceeds tile width" }
        require(!hasTopNeighbor || overlap <= height) { "Top overlap exceeds tile height" }

        for (y in 0 until height) {
            for (x in 0 until width) {
                var alpha = 255
                if (hasLeftNeighbor && x < overlap) {
                    alpha = minOf(alpha, 255 * (x + 1) / overlap)
                }
                if (hasTopNeighbor && y < overlap) {
                    alpha = minOf(alpha, 255 * (y + 1) / overlap)
                }
                val index = y * width + x
                pixels[index] = (pixels[index] and 0x00FFFFFF) or (alpha shl 24)
            }
        }
    }
}

/** Compatibility facade retained for existing callers and geometry tests. */
object TileGeometry {
    fun create(width: Int, height: Int, tileSize: Int = 256, overlap: Int = 16): List<Tile> =
        ImageTiler.createTiles(width, height, tileSize, overlap)
}