package com.neurofotorf.model

import android.content.Context
import java.io.File

enum class ModelTask {
    SUPER_RESOLUTION,
    INPAINTING,
    COLORIZATION
}

data class ModelTensorSpec(
    val name: String,
    val elementType: String,
    val shape: List<Long>,
    val layout: String,
    val colorOrder: String,
    val minimumValue: Float,
    val maximumValue: Float
)

data class ModelDefinition(
    val id: String,
    val displayName: String,
    val fileName: String,
    val revision: String,
    val downloadUrls: List<String>,
    val sha256: String,
    val maxBytes: Long,
    val expectedSizeBytes: Long? = null,
    val task: ModelTask,
    val licenseSpdx: String,
    val licenseUrl: String,
    val provenanceUrl: String,
    val inputTensors: List<ModelTensorSpec>,
    val outputTensors: List<ModelTensorSpec>
) {
    init {
        require(id.matches(Regex("[a-z0-9][a-z0-9-]*"))) { "Invalid model id" }
        require(fileName.matches(Regex("[A-Za-z0-9._-]+")) && fileName != "." && fileName != "..") {
            "Invalid model filename"
        }
        require(revision.isNotBlank()) { "Model revision must be pinned" }
        require(displayName.isNotBlank() && licenseSpdx.isNotBlank()) {
            "Model display name and license must be specified"
        }
        require(licenseUrl.startsWith("https://") && provenanceUrl.startsWith("https://")) {
            "License and provenance links must use HTTPS"
        }
        require(downloadUrls.isNotEmpty()) { "At least one model mirror is required" }
        require(downloadUrls.all { it.startsWith("https://", ignoreCase = true) }) {
            "Model mirrors must use HTTPS"
        }
        require(sha256.matches(Regex("[a-fA-F0-9]{64}"))) { "Invalid SHA-256" }
        require(maxBytes > 0L) { "Model size limit must be positive" }
        require(expectedSizeBytes == null || (expectedSizeBytes > 0L && expectedSizeBytes <= maxBytes)) {
            "Expected model size must fit within the configured download limit"
        }
        require(inputTensors.isNotEmpty() && outputTensors.isNotEmpty()) {
            "Model tensor contracts must not be empty"
        }
        require((inputTensors + outputTensors).all { tensor ->
            tensor.name.isNotBlank() &&
                tensor.elementType.isNotBlank() &&
                tensor.shape.isNotEmpty() &&
                tensor.shape.all { it == -1L || it > 0L } &&
                tensor.minimumValue.isFinite() &&
                tensor.maximumValue.isFinite() &&
                tensor.minimumValue <= tensor.maximumValue
        }) { "Invalid model tensor contract" }
    }
}

/**
 * Trusted, APK-pinned metadata for downloadable ONNX artifacts.
 *
 * Model binaries are never bundled in the APK. The checksum, URL revision,
 * licence and tensor contract are reviewed with every catalog update.
 */
object ModelCatalog {
    const val FILE_NAME = "realesrgan-x4plus.onnx"
    const val DOWNLOAD_URL =
        "https://huggingface.co/skillsafe-ai/realesrgan-x4plus/resolve/107475e49b7d46412cc966481efccc3500955801/model.onnx"
    const val MIRROR_URL =
        "https://models.skillsafe.ai/realesrgan-x4plus@v0.2.5.0/model.onnx"
    const val SHA256 =
        "4851ec156207d271f5328605d0582eeb851e656227da8aca093ced9e60789291"
    const val INPUT_NAME = "input"
    const val OUTPUT_NAME = "output"
    const val SCALE_FACTOR = 4

    val REAL_ESRGAN_X4PLUS = ModelDefinition(
        id = "realesrgan-x4plus",
        displayName = "Real-ESRGAN x4plus",
        fileName = FILE_NAME,
        revision = "107475e49b7d46412cc966481efccc3500955801",
        downloadUrls = listOf(DOWNLOAD_URL, MIRROR_URL),
        sha256 = SHA256,
        maxBytes = 256L * 1024L * 1024L,
        task = ModelTask.SUPER_RESOLUTION,
        licenseSpdx = "BSD-3-Clause",
        licenseUrl = "https://github.com/xinntao/Real-ESRGAN/blob/master/LICENSE",
        provenanceUrl = "https://huggingface.co/skillsafe-ai/realesrgan-x4plus",
        inputTensors = listOf(
            ModelTensorSpec(
                name = INPUT_NAME,
                elementType = "FLOAT32",
                shape = listOf(1L, 3L, -1L, -1L),
                layout = "NCHW",
                colorOrder = "RGB",
                minimumValue = 0f,
                maximumValue = 1f
            )
        ),
        outputTensors = listOf(
            ModelTensorSpec(
                name = OUTPUT_NAME,
                elementType = "FLOAT32",
                shape = listOf(1L, 3L, -1L, -1L),
                layout = "NCHW",
                colorOrder = "RGB",
                minimumValue = 0f,
                maximumValue = 1f
            )
        )
    )

    
    val LAMA_INPAINTING = ModelDefinition(
        id = "lama-inpainting",
        displayName = "LaMa · восстановление повреждений",
        fileName = "lama-fp32.onnx",
        revision = "d979e5c755d09d8b146fc977c78ec3ea9cdc72ed",
        downloadUrls = listOf(
            "https://huggingface.co/gumka/lama-onnx/resolve/d979e5c755d09d8b146fc977c78ec3ea9cdc72ed/lama_fp32.onnx"
        ),
        sha256 = "1faef5301d78db7dda502fe59966957ec4b79dd64e16f03ed96913c7a4eb68d6",
        maxBytes = 240L * 1024L * 1024L,
        expectedSizeBytes = 208_044_816L,
        task = ModelTask.INPAINTING,
        licenseSpdx = "Apache-2.0",
        licenseUrl = "https://huggingface.co/gumka/lama-onnx/blob/d979e5c755d09d8b146fc977c78ec3ea9cdc72ed/LICENSE",
        provenanceUrl = "https://huggingface.co/gumka/lama-onnx/commit/d979e5c755d09d8b146fc977c78ec3ea9cdc72ed",
        inputTensors = listOf(
            ModelTensorSpec("image", "FLOAT32", listOf(1L, 3L, 512L, 512L), "NCHW", "RGB", 0f, 1f),
            ModelTensorSpec("mask", "FLOAT32", listOf(1L, 1L, 512L, 512L), "NCHW", "GRAY", 0f, 1f)
        ),
        outputTensors = listOf(
            ModelTensorSpec("output", "FLOAT32", listOf(1L, 3L, 512L, 512L), "NCHW", "RGB", 0f, 255f)
        )
    )

    val DDCOLOR_TINY = ModelDefinition(
        id = "ddcolor-tiny",
        displayName = "DDColor-Tiny · AI-колоризация",
        fileName = "ddcolor-tiny-fp16.onnx",
        revision = "c4c98361d19eda29908cc960be39e8eeb44fc530",
        downloadUrls = listOf(
            "https://huggingface.co/edgetools/ddcolor/resolve/c4c98361d19eda29908cc960be39e8eeb44fc530/ddcolor-tiny-fp16.onnx"
        ),
        sha256 = "2653da00dc15e54a45e5200b61dbf82ee9ceaf56b02bb9b9657569ac775e82e6",
        maxBytes = 160L * 1024L * 1024L,
        task = ModelTask.COLORIZATION,
        licenseSpdx = "Apache-2.0",
        licenseUrl = "https://github.com/piddnad/DDColor/blob/2adb63f2656ac41cbdf7b894cddd94121a3faf13/LICENSE",
        provenanceUrl = "https://huggingface.co/edgetools/ddcolor/tree/c4c98361d19eda29908cc960be39e8eeb44fc530",
        inputTensors = listOf(
            ModelTensorSpec("input", "FLOAT32", listOf(1L, 3L, 512L, 512L), "NCHW", "RGB", 0f, 1f)
        ),
        outputTensors = listOf(
            ModelTensorSpec("output", "FLOAT32", listOf(1L, 2L, 512L, 512L), "NCHW", "LAB_AB", -128f, 127f)
        )
    )

    /** Artifacts have pinned provenance, licence, checksum and reviewed tensor contracts. */
    val models: List<ModelDefinition> = listOf(REAL_ESRGAN_X4PLUS, LAMA_INPAINTING, DDCOLOR_TINY)

    fun find(id: String): ModelDefinition? = models.firstOrNull { it.id == id }

    fun file(context: Context): File = file(context, REAL_ESRGAN_X4PLUS)

    fun file(context: Context, model: ModelDefinition): File =
        File(File(context.filesDir, "models"), model.fileName)
}
