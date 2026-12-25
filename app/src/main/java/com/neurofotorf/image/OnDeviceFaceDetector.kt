package com.neurofotorf.image

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions

/** Image-space point in decoded bitmap coordinates. */
data class FacePoint(val x: Float, val y: Float)

/**
 * Local, bundled ML Kit face detection adapter.
 *
 * The detector is created per call and always closed. Call from Dispatchers.IO
 * or another background dispatcher; Tasks.await must never run on the UI thread.
 * This class detects and measures faces only; it does not reconstruct pixels.
 */
object OnDeviceFaceDetector {
    data class DetectedFace(
        val bounds: IntRect,
        val leftEye: FacePoint?,
        val rightEye: FacePoint?,
        val noseBase: FacePoint?,
        val mouthLeft: FacePoint?,
        val mouthRight: FacePoint?,
        val headEulerY: Float,
        val headEulerZ: Float
    ) {
        val hasFivePointAlignment: Boolean
            get() = leftEye != null && rightEye != null && noseBase != null &&
                mouthLeft != null && mouthRight != null
    }

    fun detect(bitmap: Bitmap): List<DetectedFace> {
        require(!bitmap.isRecycled) { "Input bitmap is recycled" }
        require(bitmap.width >= 32 && bitmap.height >= 32) { "Image is too small for face detection" }

        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .setMinFaceSize(0.04f)
            .build()
        val detector = FaceDetection.getClient(options)
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            return Tasks.await(detector.process(image)).mapNotNull { face ->
                face.toDetectedFace(bitmap.width, bitmap.height)
            }
        } finally {
            detector.close()
        }
    }

    private fun Face.toDetectedFace(imageWidth: Int, imageHeight: Int): DetectedFace? {
        val clipped = Rect(boundingBox)
        if (!clipped.intersect(0, 0, imageWidth, imageHeight)) return null
        if (clipped.width() < 12 || clipped.height() < 12) return null

        fun point(type: Int): FacePoint? {
            val position = getLandmark(type)?.position ?: return null
            if (!position.x.isFinite() || !position.y.isFinite()) return null
            return FacePoint(
                position.x.coerceIn(0f, (imageWidth - 1).toFloat()),
                position.y.coerceIn(0f, (imageHeight - 1).toFloat())
            )
        }

        return DetectedFace(
            bounds = IntRect(clipped.left, clipped.top, clipped.right, clipped.bottom),
            leftEye = point(com.google.mlkit.vision.face.FaceLandmark.LEFT_EYE),
            rightEye = point(com.google.mlkit.vision.face.FaceLandmark.RIGHT_EYE),
            noseBase = point(com.google.mlkit.vision.face.FaceLandmark.NOSE_BASE),
            mouthLeft = point(com.google.mlkit.vision.face.FaceLandmark.MOUTH_LEFT),
            mouthRight = point(com.google.mlkit.vision.face.FaceLandmark.MOUTH_RIGHT),
            headEulerY = headEulerAngleY,
            headEulerZ = headEulerAngleZ
        )
    }
}
