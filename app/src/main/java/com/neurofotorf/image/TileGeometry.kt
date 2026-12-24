package com.neurofotorf.image

data class Tile(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}
object TileGeometry {
    fun create(width: Int, height: Int, tileSize: Int = 256, overlap: Int = 16): List<Tile> {
        require(width > 0 && height > 0)
        require(tileSize > 0 && overlap >= 0 && overlap.toLong() * 2L < tileSize.toLong())
        val stride = tileSize - overlap
        fun starts(length: Int): List<Int> = buildList {
            var p = 0
            while (true) { add(p); if (p + tileSize >= length) break; p += stride }
        }
        return buildList {
            for (top in starts(height)) for (left in starts(width))
                add(Tile(left, top, minOf(left + tileSize, width), minOf(top + tileSize, height)))
        }
    }
}
