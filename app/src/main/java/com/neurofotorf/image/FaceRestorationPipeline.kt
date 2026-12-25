package com.neurofotorf.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import ai.onnxruntime.OrtSession

/**
 * End-to-end local face enhancement pipeline for one already-open, approved
 * ONNX model session. Detection, alignment, inference and blending all run
 * synchronously; callers must invoke this from a background dispatcher.
 *
 * The caller owns [session] and must close it after this call. Intermediate
 * bitmaps and pixel arrays are scoped to one face and released before the next.
 */
object FaceRestorationPipeline {
    data class Result(
        val bitmap: Bitmap,
        val detectedFaces: Int,
        val restoredFaces: Int,
        val skippedFaces: Int
    )

    fun restore(
        source: Bitmap,
        session: OrtSession,
        featherRadius: Float = 20f
    ): Result {
        require(!source.isRecycled) { "Source bitmap is recycled" }
        require(featherRadius >= 0f && featherRadius.isFinite())

        val faces = OnDeviceFaceDetector.detect(source)
        val output = source.copy(Bitmap.Config.ARGB_8888, true)
            ?: error("Unable to copy source photo")
        var restoredCount = 0
        var skippedCount = 0

        try {
            for (face in faces) {
                if (!face.hasFivePointAlignment) {
                    skippedCount++
                    continue
                }
                val cropRect = FaceRestorationGeometry.contextCrop(
                    face.bounds, output.width, output.height, contextScale = 2.2f
                )
                // The inverse-warp and feather blend need several temporary
                // buffers. Skip exceptionally large contexts rather than risk
                // exhausting the app heap on high-resolution scans.
                val cropPixels = cropRect.width.toLong() * cropRect.height.toLong()
                if (cropPixels > MAX_CONTEXT_PIXELS) {
                    skippedCount++
                    continue
                }
                val crop = Bitmap.createBitmap(
                    output, cropRect.left, cropRect.top, cropRect.width, cropRect.height
                )
                var aligned: Bitmap? = null
                var restored: Bitmap? = null
                var warped: Bitmap? = null
                try {
                    val eyes = listOf(
                        requireNotNull(face.leftEye),
                        requireNotNull(face.rightEye)
                    ).sortedBy { it.x }
                    val localLeft = FacePoint(
                        eyes[0].x - cropRect.left, eyes[0].y - cropRect.top
                    )
                    val localRight = FacePoint(
                        eyes[1].x - cropRect.left, eyes[1].y - cropRect.top
                    )
                    val transform = FaceAlignmentGeometry.fromEyeLandmarks(
                        localLeft, localRight, OUTPUT_SIZE
                    )
                    val forward = matrixFor(transform)
                    aligned = Bitmap.createBitmap(
                        OUTPUT_SIZE, OUTPUT_SIZE, Bitmap.Config.ARGB_8888
                    )
                    Canvas(aligned!!).apply {
                        drawColor(android.graphics.Color.BLACK)
                        drawBitmap(
                            crop, forward,
                            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                        )
                    }

                    restored = FaceRestorationOrtInference.restore(aligned!!, session)

                    val inverse = Matrix()
                    check(forward.invert(inverse)) { "Unable to invert face alignment transform" }
                    warped = Bitmap.createBitmap(
                        crop.width, crop.height, Bitmap.Config.ARGB_8888
                    )
                    Canvas(warped!!).apply {
                        drawColor(android.graphics.Color.BLACK)
                        drawBitmap(
                            restored!!, inverse,
                            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                        )
                    }

                    val localBounds = IntRect(
                        (face.bounds.left - cropRect.left).coerceIn(0, crop.width - 1),
                        (face.bounds.top - cropRect.top).coerceIn(0, crop.height - 1),
                        (face.bounds.right - cropRect.left).coerceIn(1, crop.width),
                        (face.bounds.bottom - cropRect.top).coerceIn(1, crop.height)
                    )
                    val sourcePixels = IntArray(crop.width * crop.height)
                    val restoredPixels = IntArray(crop.width * crop.height)
                    crop.getPixels(sourcePixels, 0, crop.width, 0, 0, crop.width, crop.height)
                    warped!!.getPixels(
                        restoredPixels, 0, crop.width, 0, 0, crop.width, crop.height
                    )
                    val blended = FaceRestorationGeometry.blendRestoredCrop(
                        sourcePixels, restoredPixels, crop.width, crop.height,
                        localBounds, featherRadius
                    )
                    output.setPixels(
                        blended, 0, crop.width,
                        cropRect.left, cropRect.top, crop.width, crop.height
                    )
                    restoredCount++
                } finally {
                    if (crop !== output && !crop.isRecycled) crop.recycle()
                    aligned?.recycle()
                    restored?.recycle()
                    warped?.recycle()
                }
            }
            return Result(output, faces.size, restoredCount, skippedCount)
        } catch (error: Throwable) {
            output.recycle()
            throw error
        }
    }

    private fun matrixFor(transform: FaceAlignmentTransform): Matrix {
        val cos = kotlin.math.cos(transform.rotationRadians)
        val sin = kotlin.math.sin(transform.rotationRadians)
        return Matrix().apply {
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
    }

    private const val OUTPUT_SIZE = 512
    private const val MAX_CONTEXT_PIXELS = 4_194_304L
}
