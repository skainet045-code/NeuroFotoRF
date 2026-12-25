package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FaceRestorationGeometryTest {
    @Test
    fun contextCropAddsContextAndStaysInsideImage() {
        val crop = FaceRestorationGeometry.contextCrop(
            faceBounds = IntRect(40, 30, 80, 70),
            imageWidth = 160,
            imageHeight = 120
        )
        assertEquals(80, crop.width)
        assertEquals(80, crop.height)
        assertEquals(20, crop.left)
        assertEquals(10, crop.top)
    }

    @Test
    fun contextCropClampsToImageBoundsWithoutClippingFace() {
        val crop = FaceRestorationGeometry.contextCrop(
            faceBounds = IntRect(20, 10, 60, 50),
            imageWidth = 100,
            imageHeight = 60
        )
        assertEquals(80, crop.width)
        assertEquals(60, crop.height)
        assertEquals(0, crop.left)
        assertEquals(0, crop.top)
        assert(crop.right <= 100 && crop.bottom <= 60)
    }

    @Test
    fun contextCropHandlesFaceNearBottomRightEdge() {
        val crop = FaceRestorationGeometry.contextCrop(
            faceBounds = IntRect(80, 70, 100, 90),
            imageWidth = 100,
            imageHeight = 100
        )
        assertEquals(40, crop.width)
        assertEquals(40, crop.height)
        assertEquals(60, crop.left)
        assertEquals(60, crop.top)
    }

    @Test
    fun featherBlendPreservesFarPixelsAndChangesFaceAndFeather() {
        val source = IntArray(20 * 20) { 0xff202020.toInt() }
        val restored = IntArray(20 * 20) { 0xffeeeeee.toInt() }
        val result = FaceRestorationGeometry.blendRestoredCrop(
            source, restored, 20, 20, IntRect(7, 7, 13, 13), featherRadius = 3f
        )
        assertEquals(source[0], result[0])
        assertEquals(restored[9 * 20 + 9], result[9 * 20 + 9])
        assertNotEquals(source[7 * 20 + 6], result[7 * 20 + 6])
    }

    @Test
    fun zeroFeatherReplacesOnlyFaceBox() {
        val source = IntArray(16) { 0xff000000.toInt() }
        val restored = IntArray(16) { 0xffffffff.toInt() }
        val result = FaceRestorationGeometry.blendRestoredCrop(
            source, restored, 4, 4, IntRect(1, 1, 3, 3), featherRadius = 0f
        )
        assertEquals(source[0], result[0])
        assertEquals(restored[5], result[5])
        assertEquals(source[3], result[3])
    }

    @Test
    fun invalidInputsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationGeometry.contextCrop(IntRect(0, 0, 5, 5), 4, 4)
        }
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationGeometry.blendRestoredCrop(
                intArrayOf(0), intArrayOf(0), 2, 2, IntRect(0, 0, 1, 1)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationGeometry.blendRestoredCrop(
                intArrayOf(0), intArrayOf(0), 1, 1, IntRect(0, 0, 1, 1),
                featherRadius = Float.NaN
            )
        }
    }
}
