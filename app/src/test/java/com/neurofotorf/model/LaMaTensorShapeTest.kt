package com.neurofotorf.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LaMaTensorShapeTest {
    private val imageShape = longArrayOf(1, 3, 512, 512)

    @Test fun acceptsFixedBatchOne() {
        assertTrue(LaMaTensorShape.matches(imageShape, imageShape))
    }

    @Test fun acceptsDynamicBatchAxis() {
        assertTrue(LaMaTensorShape.matches(longArrayOf(-1, 3, 512, 512), imageShape))
    }

    @Test fun rejectsWrongChannelsOrSpatialDimensions() {
        assertFalse(LaMaTensorShape.matches(longArrayOf(-1, 1, 512, 512), imageShape))
        assertFalse(LaMaTensorShape.matches(longArrayOf(-1, 3, 256, 512), imageShape))
    }

    @Test fun rejectsWrongRankAndUnsupportedBatch() {
        assertFalse(LaMaTensorShape.matches(longArrayOf(-1, 3, 512), imageShape))
        assertFalse(LaMaTensorShape.matches(longArrayOf(2, 3, 512, 512), imageShape))
        assertFalse(LaMaTensorShape.matches(longArrayOf(0, 3, 512, 512), imageShape))
    }
}
