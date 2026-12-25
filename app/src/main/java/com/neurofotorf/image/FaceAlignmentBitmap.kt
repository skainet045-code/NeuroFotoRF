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
        require(face.bounds.right <= source.width && face.bounds.bottom <= source.height)
        val transform = FaceAlignmentGeometry.fromEyeLandmarks(
            face.leftEye,
            face.rightEye,
            outputSize
        )
        val matrix = Matrix().apply {
            setValues(
                floatArrayOf(
                    transform.scale * kotlin.math.cos(transform.rotationRadians),
                    -transform.scale * kotlin.math.sin(transform.rotationRadians),
                    transform.translateX,
                    transform.scale * kotlin.math.sin(transform.rotationRadians),
                    transform.scale * kotlin.math.cos(transform.rotationRadians),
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
