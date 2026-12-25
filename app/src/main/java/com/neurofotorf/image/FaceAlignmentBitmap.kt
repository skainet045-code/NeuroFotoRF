package com.neurofotorf.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint

/**
 * Extracts a context-preserving square crop around a detected face and aligns
 * it to canonical coordinates. This is geometry only, not neural restoration.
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

        // Keep context around the face (hair, jaw, shoulders) rather than
        // transforming the entire photograph into a mostly-black square.
        val cropRect = FaceRestorationGeometry.contextCrop(
            face.bounds,
            source.width,
            source.height,
            contextScale = 2.2f
        )
        val crop = Bitmap.createBitmap(
            source,
            cropRect.left,
            cropRect.top,
            cropRect.width,
            cropRect.height
        )
        var output: Bitmap? = null
        try {
            // ML Kit names landmarks from the subject's perspective. Normalize
            // to image-left/image-right before calculating the similarity map.
            val eyes = listOf(
                requireNotNull(face.leftEye) { "Left eye landmark is missing" },
                requireNotNull(face.rightEye) { "Right eye landmark is missing" }
            ).sortedBy { it.x }
            val localLeft = FacePoint(eyes[0].x - cropRect.left, eyes[0].y - cropRect.top)
            val localRight = FacePoint(eyes[1].x - cropRect.left, eyes[1].y - cropRect.top)
            require(
                localLeft.x in 0f..crop.width.toFloat() &&
                    localLeft.y in 0f..crop.height.toFloat() &&
                    localRight.x in 0f..crop.width.toFloat() &&
                    localRight.y in 0f..crop.height.toFloat()
            ) { "Eye landmarks fall outside the context crop" }
            val transform = FaceAlignmentGeometry.fromEyeLandmarks(
                localLeft,
                localRight,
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
            output = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)
            Canvas(output!!).apply {
                drawColor(Color.BLACK)
                drawBitmap(
                    crop,
                    matrix,
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
                )
            }
            return output!!
        } catch (error: Throwable) {
            output?.recycle()
            throw error
        } finally {
            // Android may return the original bitmap when the crop covers the
            // entire source. Never recycle caller-owned input in that case.
            if (crop !== source && !crop.isRecycled) crop.recycle()
        }
    }
}
