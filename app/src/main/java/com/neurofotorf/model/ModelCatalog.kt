package com.neurofotorf.model

import android.content.Context
import java.io.File

enum class ModelTask {
    SUPER_RESOLUTION,
    INPAINTING,
    COLORIZATION,
    FACE_RESTORATION,
    FACE_ANIMATION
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
 * Compatibility facade for the model currently wired to the inference UI.
 *
 * Download authorization and model metadata are resolved from the APK-pinned
 * JSON manifest by ModelManifestRepository. These constants remain here because
 * the existing image processor and UI use the stable Real-ESRGAN contract.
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
        // The published artifact is ~63.95 MB; leave headroom without permitting a 256 MB response.
        maxBytes = 96L * 1024L * 1024L,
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

    /** Only artifacts that passed provenance, licence and runtime review belong here. */
    val models: List<ModelDefinition> = listOf(REAL_ESRGAN_X4PLUS)

    fun find(id: String): ModelDefinition? = models.firstOrNull { it.id == id }

    fun file(context: Context): File = file(context, REAL_ESRGAN_X4PLUS)

    fun file(context: Context, model: ModelDefinition): File =
        File(File(context.filesDir, "models"), model.fileName)
}
