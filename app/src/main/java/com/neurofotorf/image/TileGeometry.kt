package com.neurofotorf.image

data class Tile(val left: Int, val top: Int, val right: Int, val bottom: Int)

object TileGeometry {
    fun create(width: Int, height: Int, tileSize: Int = 256, overlap: Int = 16): List<Tile> {
        require(width > 0 && height > 0) { "Image dimensions must be positive" }
        require(tileSize > 0) { "tileSize must be positive" }
        require(overlap >= 0 && overlap < tileSize / 2) { "overlap must be in [0, tileSize/2)" }

        val stride = tileSize - overlap * 2
        fun starts(length: Int): List<Int> {
            if (length <= tileSize) return listOf(0)
            val result = mutableListOf(0)
            while (true) {
                val previous = result.last()
                if (previous + tileSize >= length) break
                val candidate = previous + stride
                val finalStart = length - tileSize
                if (candidate + tileSize >= length) {
                    if (finalStart != previous) result += finalStart
                    break
                }
                result += candidate
            }
            return result
        }

        return buildList {
            for (top in starts(height)) for (left in starts(width)) {
                add(Tile(left, top, minOf(left + tileSize, width), minOf(top + tileSize, height)))
            }
        }
    }
}
