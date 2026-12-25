package com.neurofotorf.image

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.graphics.Bitmap
import com.neurofotorf.model.FaceRestorationModelContract
import com.neurofotorf.model.FaceRestorationOrtSessionValidator

/** Runs one approved face-restoration graph; caller owns and closes the session. */
object FaceRestorationOrtInference {
    fun restore(
        alignedFace: Bitmap,
        session: OrtSession,
        preferredOutputName: String? = null
    ): Bitmap {
        require(!alignedFace.isRecycled) { "Aligned face bitmap is recycled" }
        val size = FaceRestorationModelContract.FACE_SIZE
        require(alignedFace.width == size && alignedFace.height == size) {
            "Face input must be 512x512"
        }
        // Auxiliary outputs are ignored. If multiple face-sized outputs exist,
        // model-specific configuration must name the intended output explicitly.
        val io = FaceRestorationOrtSessionValidator.validate(session, preferredOutputName)
        val pixels = IntArray(size * size)
        alignedFace.getPixels(pixels, 0, size, 0, 0, size, size)
        val inputBuffer = FaceRestorationTensor.encodeInput(pixels, size, size)
        val shape = longArrayOf(1L, 3L, size.toLong(), size.toLong())
        return OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), inputBuffer, shape).use { input ->
            session.run(mapOf(io.input to input), setOf(io.output)).use { result ->
                val output = result.get(io.output).orElseThrow {
                    IllegalStateException("Face-restoration model returned no image output")
                } as? OnnxTensor ?: error("Face-restoration output is not a tensor")
                val info = output.info as? TensorInfo ?: error("Face-restoration output has no tensor metadata")
                require(info.shape.contentEquals(shape)) { "Face-restoration output must be [1,3,512,512]" }
                val values = output.floatBuffer ?: error("Face-restoration output is not float32")
                val outputPixels = FaceRestorationTensor.decodeOutput(values, size, size)
                Bitmap.createBitmap(outputPixels, size, size, Bitmap.Config.ARGB_8888)
            }
        }
    }
}
