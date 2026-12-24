package com.neurofotorf.image

data class Tile(val left: Int, val top: Int, val right: Int, val bottom: Int)

object TileGeometry {
    fun create(width: Int, height: Int, tileSize: Int = 256, overlap: Int = 16): List<Tile> {
        require(width > 0 && height > 0) { "Image dimensions must be positive" }
        require(tileSize > 0) { "tileSize must be positive" }
        require(overlap >= 0 && overlap < tileSize / 2) { "overlap must be in [0, tileSize/2)" }

        val stride = tileSize - overlap * 2
        fun starts(length: Int): List<Int> = buildList {
            var position = 0
            while (true) {
                add(position)
                if (position + tileSize >= length) break
                position += stride
            }
        }

        return buildList {
            for (top in starts(height)) for (left in starts(width)) {
                add(Tile(left, top, minOf(left + tileSize, width), minOf(top + tileSize, height)))
            }
        }
    }
}
