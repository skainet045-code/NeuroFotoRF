package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InpaintingGeometryTest {
    @Test fun findsOnlyNonZeroMaskBounds() {
        val mask = ByteArray(8 * 6)
        mask[2 * 8 + 3] = 1
        mask[4 * 8 + 6] = 1
        assertEquals(IntRect(3, 2, 7, 5), InpaintingGeometry.maskBounds(mask, 8, 6))
    }

    @Test fun emptyMaskHasNoBounds() {
        assertNull(InpaintingGeometry.maskBounds(ByteArray(16), 4, 4))
    }

    @Test fun cropContainsDamageAndAddsContext() {
        val crop = InpaintingGeometry.contextCrop(IntRect(40, 30, 60, 50), 100, 100, 1.5f)
        assertEquals(IntRect(35, 25, 65, 55), crop)
    }

    @Test fun contextCropShiftsInsideImageAtEdges() {
        val crop = InpaintingGeometry.contextCrop(IntRect(0, 0, 20, 20), 100, 80, 2f)
        assertEquals(IntRect(0, 0, 40, 40), crop)
        val right = InpaintingGeometry.contextCrop(IntRect(90, 70, 100, 80), 100, 80, 2f)
        assertEquals(IntRect(80, 60, 100, 80), right)
    }

    @Test fun cropRemainsSquareWhenPhotoCanContainSquareContext() {
        val crop = InpaintingGeometry.contextCrop(IntRect(1000, 250, 3000, 2750), 4000, 3000, 1.5f)
        assertEquals(3000, crop.width)
        assertEquals(3000, crop.height)
        assertEquals(IntRect(500, 0, 3500, 3000), crop)
    }

    @Test fun smallDamageKeepsMoreContextAroundTheMask() {
        assertEquals(1.5f, InpaintingGeometry.contextScaleFor(IntRect(10, 10, 30, 30), 100, 80))
    }

    @Test fun largeMissingAreaUsesTighterContextToPreserveMoreDetail() {
        assertEquals(1.15f, InpaintingGeometry.contextScaleFor(IntRect(20, 10, 60, 50), 100, 80))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMaskWithWrongPixelCount() {
        InpaintingGeometry.maskBounds(ByteArray(3), 2, 2)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidContextScale() {
        InpaintingGeometry.contextCrop(IntRect(1, 1, 2, 2), 10, 10, 0.5f)
    }
}