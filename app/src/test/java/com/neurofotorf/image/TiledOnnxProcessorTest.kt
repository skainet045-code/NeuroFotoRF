package com.neurofotorf.image
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
class TiledOnnxProcessorTest {
    @Test fun tilesCoverImageWithinBounds() {
        val w=513; val h=389; val tiles=TileGeometry.create(w,h)
        assertEquals(0,tiles.minOf{it.left}); assertEquals(0,tiles.minOf{it.top})
        assertEquals(w,tiles.maxOf{it.right}); assertEquals(h,tiles.maxOf{it.bottom})
        assertTrue(tiles.all{it.width in 1..256&&it.height in 1..256})
    }
    @Test fun smallImageProducesOneTile() { assertEquals(listOf(Tile(0,0,120,90)),TileGeometry.create(120,90)) }
    @Test fun overlapStrideIs240() { assertEquals(listOf(0,240,480),TileGeometry.create(600,100).map{it.left}) }
}
