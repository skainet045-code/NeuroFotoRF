package com.neurofotorf.image

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Runs one fixed-size LaMa crop and composites generated pixels only through the brush mask. */
object LaMaInpainting {
    const val INPUT_SIZE = 512

    fun process(source: Bitmap, mask: Bitmap, session: OrtSession): Bitmap {
        require(source.width == mask.width && source.height == mask.height) {
            "Damage mask dimensions must match the source photo"
        }
        val width = source.width
        val height = source.height
        val maskPixels = IntArray(Math.multiplyExact(width, height))
        mask.getPixels(maskPixels, 0, width, 0, 0, width, height)
        val maskBytes = ByteArray(maskPixels.size) { index ->
            (Color.alpha(maskPixels[index])).toByte()
        }
        val bounds = InpaintingGeometry.maskBounds(maskBytes, width, height)
            ?: throw IllegalArgumentException("Нарисуйте кистью область для восстановления")
        val crop = InpaintingGeometry.contextCrop(bounds, width, height)
        val sourceCrop = Bitmap.createBitmap(source, crop.left, crop.top, crop.width, crop.height)
        val maskCrop = Bitmap.createBitmap(mask, crop.left, crop.top, crop.width, crop.height)
        val inputImage = Bitmap.createScaledBitmap(sourceCrop, INPUT_SIZE, INPUT_SIZE, true)
        val inputMask = Bitmap.createScaledBitmap(maskCrop, INPUT_SIZE, INPUT_SIZE, false)
        try {
            val imagePixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            val maskScaledPixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            inputImage.getPixels(imagePixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            inputMask.getPixels(maskScaledPixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            val imageBuffer = ByteBuffer.allocateDirect(INPUT_SIZE * INPUT_SIZE * 3 * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer()
            val maskBuffer = ByteBuffer.allocateDirect(INPUT_SIZE * INPUT_SIZE * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer()
            for (channel in 0..2) {
                for (pixel in imagePixels) {
                    val component = when (channel) {
                        0 -> Color.red(pixel)
                        1 -> Color.green(pixel)
                        else -> Color.blue(pixel)
                    }
                    imageBuffer.put(component / 255f)
                }
            }
            for (pixel in maskScaledPixels) maskBuffer.put(Color.alpha(pixel) / 255f)
            imageBuffer.rewind()
            maskBuffer.rewind()

            val outputPixels = OnnxTensor.createTensor(
                OrtEnvironment.getEnvironment(), imageBuffer, longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
            ).use { imageTensor ->
                OnnxTensor.createTensor(
                    OrtEnvironment.getEnvironment(), maskBuffer, longArrayOf(1, 1, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
                ).use { maskTensor ->
                    session.run(mapOf("image" to imageTensor, "mask" to maskTensor)).use { result ->
                        val tensor = result.get("output").orElseThrow {
                            IllegalStateException("LaMa did not return output")
                        } as? OnnxTensor ?: error("LaMa output is not a tensor")
                        val values = tensor.floatBuffer ?: error("LaMa output is not float32")
                        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
                        val plane = INPUT_SIZE * INPUT_SIZE
                        for (index in pixels.indices) {
                            val red = values.get(index).toInt().coerceIn(0, 255)
                            val green = values.get(plane + index).toInt().coerceIn(0, 255)
                            val blue = values.get(2 * plane + index).toInt().coerceIn(0, 255)
                            pixels[index] = Color.rgb(red, green, blue)
                        }
                        pixels
                    }
                }
            }

            val generated = Bitmap.createBitmap(outputPixels, INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
            val scaledGenerated = Bitmap.createScaledBitmap(generated, crop.width, crop.height, true)
            val output = source.copy(Bitmap.Config.ARGB_8888, true)
            val originalCropPixels = IntArray(crop.width * crop.height)
            val generatedCropPixels = IntArray(crop.width * crop.height)
            val maskCropPixels = IntArray(crop.width * crop.height)
            sourceCrop.getPixels(originalCropPixels, 0, crop.width, 0, 0, crop.width, crop.height)
            scaledGenerated.getPixels(generatedCropPixels, 0, crop.width, 0, 0, crop.width, crop.height)
            maskCrop.getPixels(maskCropPixels, 0, crop.width, 0, 0, crop.width, crop.height)
            for (index in originalCropPixels.indices) {
                val alpha = Color.alpha(maskCropPixels[index]) / 255f
                if (alpha <= 0f) continue
                val original = originalCropPixels[index]
                val fill = generatedCropPixels[index]
                originalCropPixels[index] = Color.rgb(
                    mix(Color.red(original), Color.red(fill), alpha),
                    mix(Color.green(original), Color.green(fill), alpha),
                    mix(Color.blue(original), Color.blue(fill), alpha)
                )
            }
            output.setPixels(originalCropPixels, 0, crop.width, crop.left, crop.top, crop.width, crop.height)
            generated.recycle()
            if (scaledGenerated !== generated) scaledGenerated.recycle()
            return output
        } finally {
            if (inputImage !== sourceCrop) inputImage.recycle()
            if (inputMask !== maskCrop) inputMask.recycle()
            sourceCrop.recycle()
            maskCrop.recycle()
        }
    }

    private fun mix(original: Int, generated: Int, alpha: Float): Int =
        (original * (1f - alpha) + generated * alpha).toInt().coerceIn(0, 255)
}
