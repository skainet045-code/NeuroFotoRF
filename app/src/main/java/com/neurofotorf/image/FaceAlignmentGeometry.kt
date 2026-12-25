package com.neurofotorf.image

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Similarity transform that maps the detected eye line to a canonical 512px
 * face crop. This is alignment only; it does not enhance or synthesize pixels.
 */
data class FaceAlignmentTransform(
    val scale: Float,
    val rotationRadians: Float,
    val translateX: Float,
    val translateY: Float,
    val outputSize: Int = 512
) {
    private val a: Float get() = scale * cos(rotationRadians)
    private val b: Float get() = scale * sin(rotationRadians)

    fun map(point: FacePoint): FacePoint = FacePoint(
        a * point.x - b * point.y + translateX,
        b * point.x + a * point.y + translateY
    )
}

object FaceAlignmentGeometry {
    /**
     * Aligns the eye midpoint to (50%, 38%) and eye distance to 36% of output.
     * Refuses missing, coincident, non-finite, or implausibly distant landmarks.
     */
    fun fromEyeLandmarks(
        leftEye: FacePoint?,
        rightEye: FacePoint?,
        outputSize: Int = 512,
        targetEyeDistanceFraction: Float = 0.36f,
        targetEyeMidpointYFraction: Float = 0.38f
    ): FaceAlignmentTransform {
        require(outputSize >= 64)
        require(targetEyeDistanceFraction in 0.1f..0.8f)
        require(targetEyeMidpointYFraction in 0.1f..0.8f)
        val left = requireNotNull(leftEye) { "Left eye landmark is missing" }
        val right = requireNotNull(rightEye) { "Right eye landmark is missing" }
        require(left.x.isFinite() && left.y.isFinite() &&
            right.x.isFinite() && right.y.isFinite()) { "Eye landmarks must be finite" }

        val dx = right.x - left.x
        val dy = right.y - left.y
        val distance = hypot(dx, dy)
        require(distance >= 2f && distance.isFinite()) { "Eye landmarks are too close" }

        val angle = -atan2(dy, dx)
        val scale = outputSize * targetEyeDistanceFraction / distance
        val midpointX = (left.x + right.x) * 0.5f
        val midpointY = (left.y + right.y) * 0.5f
        val targetX = outputSize * 0.5f
        val targetY = outputSize * targetEyeMidpointYFraction
        val a = scale * cos(angle)
        val b = scale * sin(angle)
        val tx = targetX - (a * midpointX - b * midpointY)
        val ty = targetY - (b * midpointX + a * midpointY)
        return FaceAlignmentTransform(scale, angle, tx, ty, outputSize)
    }
}
