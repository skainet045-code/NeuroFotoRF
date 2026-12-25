package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FaceAlignmentGeometryTest {
    @Test
    fun horizontalEyesMapToCanonicalEyeLine() {
        val transform = FaceAlignmentGeometry.fromEyeLandmarks(
            FacePoint(100f, 100f), FacePoint(200f, 100f)
        )
        val left = transform.map(FacePoint(100f, 100f))
        val right = transform.map(FacePoint(200f, 100f))
        assertEquals(163.84f, left.x, 0.02f)
        assertEquals(348.16f, right.x, 0.02f)
        assertEquals(194.56f, left.y, 0.02f)
        assertEquals(194.56f, right.y, 0.02f)
    }

    @Test
    fun rotatedEyeLineIsDeskewed() {
        val transform = FaceAlignmentGeometry.fromEyeLandmarks(
            FacePoint(100f, 100f), FacePoint(200f, 150f)
        )
        val left = transform.map(FacePoint(100f, 100f))
        val right = transform.map(FacePoint(200f, 150f))
        assertEquals(0f, right.y - left.y, 0.02f)
        assertEquals(184.32f, right.x - left.x, 0.03f)
    }

    @Test
    fun rejectsMissingAndDegenerateLandmarks() {
        assertThrows(IllegalArgumentException::class.java) {
            FaceAlignmentGeometry.fromEyeLandmarks(null, FacePoint(10f, 10f))
        }
        assertThrows(IllegalArgumentException::class.java) {
            FaceAlignmentGeometry.fromEyeLandmarks(FacePoint(5f, 5f), FacePoint(5f, 5f))
        }
    }
}
