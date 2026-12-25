package com.neurofotorf.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint

/**
 * Renders a face crop into canonical coordinates using a landmark-derived
 * similarity transform. This only rotates/scales/translates existing pixels;
 * it does not invent detail or perform neural face restoration.
 */
object FaceAlignmentBitmap {
    fun align(
        source: Bitmap,
        face: OnDeviceFaceDetector.DetectedFace,
        outputSize: Int = 512
    ): Bitmap {
        require(!source.isRecycled) { "Source bitmap is recycled" }
        require(outputSize >= 64)
        require(
            face.bounds.left >= 0 && face.bounds.top >= 0 &&
                face.bounds.right <= source.width && face.bounds.bottom <= source.height &&
                face.bounds.right > face.bounds.left && face.bounds.bottom > face.bounds.top
        ) { "Face bounds are outside the source bitmap" }

        // ML Kit names landmarks from the subject's perspective. Normalize them
        // to image-left/image-right so the canonical transform never flips a
        // frontal face by 180 degrees merely because of landmark naming.
        val eyes = listOf(
            requireNotNull(face.leftEye) { "Left eye landmark is missing" },
            requireNotNull(face.rightEye) { "Right eye landmark is missing" }
        ).sortedBy { it.x }
        val transform = FaceAlignmentGeometry.fromEyeLandmarks(
            eyes[0],
            eyes[1],
            outputSize
        )
        val cos = kotlin.math.cos(transform.rotationRadians)
        val sin = kotlin.math.sin(transform.rotationRadians)
        val matrix = Matrix().apply {
            setValues(
                floatArrayOf(
                    transform.scale * cos,
                    -transform.scale * sin,
                    transform.translateX,
                    transform.scale * sin,
                    transform.scale * cos,
                    transform.translateY,
                    0f, 0f, 1f
                )
            )
        }
        return Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888).also { output ->
            Canvas(output).apply {
                drawColor(Color.BLACK)
                drawBitmap(
                    source,
                    matrix,
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
                )
            }
        }
    }
}
