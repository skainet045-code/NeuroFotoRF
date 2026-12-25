package com.neurofotorf.image

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.graphics.Bitmap
import com.neurofotorf.model.FaceRestorationModelContract

/**
 * Runs one already-open, license-approved face-restoration ONNX session.
 *
 * The caller owns [session] and must close it before opening another model
 * session. The method owns and closes every tensor and run result it creates.
 */
object FaceRestorationOrtInference {
    fun restore(alignedFace: Bitmap, session: OrtSession): Bitmap {
        require(!alignedFace.isRecycled) { "Aligned face bitmap is recycled" }
        require(
            alignedFace.width == FaceRestorationModelContract.FACE_SIZE &&
                alignedFace.height == FaceRestorationModelContract.FACE_SIZE
        ) { "Face input must be 512x512" }

        // Reject unsupported graph layouts before allocating a large tensor.
        com.neurofotorf.model.FaceRestorationOrtSessionValidator.validate(session)

        val pixels = IntArray(FaceRestorationModelContract.FACE_SIZE *
            FaceRestorationModelContract.FACE_SIZE)
        alignedFace.getPixels(
            pixels, 0, FaceRestorationModelContract.FACE_SIZE,
            0, 0, FaceRestorationModelContract.FACE_SIZE,
            FaceRestorationModelContract.FACE_SIZE
        )
        val inputBuffer = FaceRestorationTensor.encodeInput(
            pixels,
            FaceRestorationModelContract.FACE_SIZE,
            FaceRestorationModelContract.FACE_SIZE
        )
        val shape = longArrayOf(
            1L, 3L,
            FaceRestorationModelContract.FACE_SIZE.toLong(),
            FaceRestorationModelContract.FACE_SIZE.toLong()
        )

        return OnnxTensor.createTensor(
            OrtEnvironment.getEnvironment(), inputBuffer, shape
        ).use { input ->
            session.run(mapOf(FaceRestorationModelContract.INPUT_NAME to input)).use { result ->
                val value = result.get(FaceRestorationModelContract.OUTPUT_NAME).orElseThrow {
                    IllegalStateException("Face-restoration model returned no output")
                }
                val output = value as? OnnxTensor
                    ?: error("Face-restoration output is not a tensor")
                val info = output.info as? TensorInfo
                    ?: error("Face-restoration output has no tensor metadata")
                require(info.shape.contentEquals(shape)) {
                    "Face-restoration output must be [1,3,512,512]"
                }
                val values = output.floatBuffer
                    ?: error("Face-restoration output is not float32")
                val outputPixels = FaceRestorationTensor.decodeOutput(
                    values,
                    FaceRestorationModelContract.FACE_SIZE,
                    FaceRestorationModelContract.FACE_SIZE
                )
                Bitmap.createBitmap(
                    outputPixels,
                    FaceRestorationModelContract.FACE_SIZE,
                    FaceRestorationModelContract.FACE_SIZE,
                    Bitmap.Config.ARGB_8888
                )
            }
        }
    }
}
