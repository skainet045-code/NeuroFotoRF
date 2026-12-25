package com.neurofotorf.model

import java.net.URI
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.Serializable

@Serializable
data class ModelManifest(
    val schemaVersion: Int,
    val catalogVersion: String,
    val models: List<ModelManifestEntry>
)

@Serializable
data class ModelManifestEntry(
    val id: String,
    val displayName: String,
    val modelVersion: String,
    val revision: String,
    val fileName: String,
    val task: ManifestModelTask,
    val status: ManifestModelStatus,
    val downloadable: Boolean,
    val sizeLabel: String,
    val expectedSizeBytes: Long? = null,
    val maxBytes: Long,
    val sha256: String? = null,
    val mirrors: ModelMirrorSet = ModelMirrorSet(),
    val license: ModelLicense,
    val provenanceUrl: String,
    val tensors: ModelTensorContract? = null,
    val tensorContractNote: String? = null,
    val activationBlocker: String? = null
) {
    fun usableDownloadUrls(): List<String> = buildList {
        mirrors.primary?.url?.let(::add)
        mirrors.fallbacks.mapNotNullTo(this) { it.url }
    }

    /** Converts only an explicitly active, verified catalogue entry to the downloader contract. */
    fun toDownloadDefinition(): ModelDefinition {
        require(status == ManifestModelStatus.ACTIVE && downloadable) {
            "Model '$id' is a candidate or is not approved for download"
        }
        val tensorContract = requireNotNull(tensors) {
            "Downloadable model '$id' has no tensor contract"
        }
        return ModelDefinition(
            id = id,
            displayName = displayName,
            fileName = fileName,
            revision = revision,
            downloadUrls = usableDownloadUrls(),
            sha256 = requireNotNull(sha256),
            maxBytes = maxBytes,
            expectedSizeBytes = expectedSizeBytes,
            task = task.toModelTask(),
            licenseSpdx = license.spdx,
            licenseUrl = license.url,
            provenanceUrl = provenanceUrl,
            inputTensors = tensorContract.inputs.map { it.toModelTensorSpec() },
            outputTensors = tensorContract.outputs.map { it.toModelTensorSpec() }
        )
    }
}

@Serializable
data class ModelMirrorSet(
    val primary: ModelMirror? = null,
    val fallbacks: List<ModelMirror> = emptyList()
)

@Serializable
data class ModelMirror(
    val provider: String,
    val url: String? = null,
    val requiresConfiguration: Boolean = false
)

@Serializable
data class ModelLicense(
    val spdx: String,
    val url: String,
    val note: String? = null
)

@Serializable
data class ModelTensorContract(
    val inputs: List<ManifestTensorSpec>,
    val outputs: List<ManifestTensorSpec>
)

@Serializable
data class ManifestTensorSpec(
    val name: String,
    val elementType: String,
    val shape: List<Long>,
    val layout: String,
    val colorOrder: String,
    val minimumValue: Float,
    val maximumValue: Float
) {
    fun toModelTensorSpec() = ModelTensorSpec(
        name = name,
        elementType = elementType,
        shape = shape,
        layout = layout,
        colorOrder = colorOrder,
        minimumValue = minimumValue,
        maximumValue = maximumValue
    )
}

@Serializable
enum class ManifestModelStatus {
    ACTIVE,
    CANDIDATE
}

@Serializable
enum class ManifestModelTask {
    SUPER_RESOLUTION,
    INPAINTING,
    COLORIZATION,
    FACE_RESTORATION,
    FACE_ANIMATION;

    fun toModelTask(): ModelTask = when (this) {
        SUPER_RESOLUTION -> ModelTask.SUPER_RESOLUTION
        INPAINTING -> ModelTask.INPAINTING
        COLORIZATION -> ModelTask.COLORIZATION
        FACE_RESTORATION -> ModelTask.FACE_RESTORATION
        FACE_ANIMATION -> ModelTask.FACE_ANIMATION
    }
}

/**
 * Parses the APK-pinned model catalogue. Network responses never supply this document.
 * Unknown keys, lenient JSON syntax and unsupported schema revisions are rejected.
 */
object ModelManifestParser {
    const val SUPPORTED_SCHEMA_VERSION = 1

    private val json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        coerceInputValues = false
        allowSpecialFloatingPointValues = false
    }

    fun parse(source: String): ModelManifest {
        require(source.isNotBlank()) { "Model manifest is empty" }
        val manifest = try {
            json.decodeFromString<ModelManifest>(source)
        } catch (error: SerializationException) {
            throw IllegalArgumentException("Invalid model manifest JSON: ${error.message}", error)
        }
        validate(manifest)
        return manifest
    }

    private fun validate(manifest: ModelManifest) {
        require(manifest.schemaVersion == SUPPORTED_SCHEMA_VERSION) {
            "Unsupported model manifest schema version: ${manifest.schemaVersion}"
        }
        require(manifest.catalogVersion.isNotBlank()) { "Catalog version must not be blank" }
        require(manifest.models.isNotEmpty()) { "Model manifest must contain at least one entry" }
        require(manifest.models.map { it.id }.distinct().size == manifest.models.size) {
            "Model IDs must be unique"
        }

        manifest.models.forEach(::validateEntry)
    }

    private fun validateEntry(entry: ModelManifestEntry) {
        require(entry.id.matches(Regex("[a-z0-9][a-z0-9-]*"))) { "Invalid model ID: ${entry.id}" }
        require(entry.displayName.isNotBlank()) { "Model display name must not be blank" }
        require(entry.modelVersion.isNotBlank()) { "Model version must not be blank" }
        require(entry.revision.isNotBlank()) { "Model revision must be pinned" }
        require(entry.fileName.matches(Regex("[A-Za-z0-9._-]+")) &&
            entry.fileName != "." && entry.fileName != "..") {
            "Invalid model filename: ${entry.fileName}"
        }
        require(entry.sizeLabel.isNotBlank()) { "Model size label must not be blank" }
        require(entry.maxBytes > 0L) { "Model maximum size must be positive" }
        require(entry.expectedSizeBytes == null ||
            (entry.expectedSizeBytes > 0L && entry.expectedSizeBytes <= entry.maxBytes)) {
            "Expected model size must fit the configured maximum"
        }

        entry.sha256?.let { digest ->
            require(digest.matches(Regex("[a-fA-F0-9]{64}"))) { "Invalid SHA-256 for ${entry.id}" }
        }
        validateHttps(entry.license.url, "license URL")
        validateHttps(entry.provenanceUrl, "provenance URL")
        require(entry.license.spdx.isNotBlank()) { "Model SPDX licence must not be blank" }

        entry.mirrors.primary?.let(::validateMirror)
        entry.mirrors.fallbacks.forEach(::validateMirror)
        val urls = entry.usableDownloadUrls()
        require(urls.distinct().size == urls.size) { "Duplicate mirror URL for ${entry.id}" }

        if (entry.downloadable) {
            require(entry.status == ManifestModelStatus.ACTIVE) {
                "Candidate model '${entry.id}' cannot be downloadable"
            }
            require(entry.sha256 != null) { "Downloadable model '${entry.id}' requires SHA-256" }
            require(urls.isNotEmpty()) { "Downloadable model '${entry.id}' has no usable HTTPS mirror" }
            require(entry.tensors != null) { "Downloadable model '${entry.id}' requires an explicit tensor contract" }
            require(entry.activationBlocker.isNullOrBlank()) {
                "Downloadable model '${entry.id}' cannot have an activation blocker"
            }
        } else if (entry.status == ManifestModelStatus.CANDIDATE) {
            require(!entry.activationBlocker.isNullOrBlank()) {
                "Candidate model '${entry.id}' must explain why it is not activated"
            }
        }

        entry.tensors?.let(::validateTensorContract)
    }

    private fun validateMirror(mirror: ModelMirror) {
        require(mirror.provider.isNotBlank()) { "Mirror provider must not be blank" }
        if (mirror.url == null) {
            require(mirror.requiresConfiguration) {
                "Mirror without a URL must be marked as requiring configuration"
            }
        } else {
            require(!mirror.requiresConfiguration) {
                "Configured mirror must not be marked as requiring configuration"
            }
            validateHttps(mirror.url, "model mirror URL")
        }
    }

    private fun validateTensorContract(contract: ModelTensorContract) {
        require(contract.inputs.isNotEmpty() && contract.outputs.isNotEmpty()) {
            "Tensor contract must have at least one input and one output"
        }
        validateTensorSpecs(contract.inputs, "input")
        validateTensorSpecs(contract.outputs, "output")
    }

    private fun validateTensorSpecs(specs: List<ManifestTensorSpec>, role: String) {
        require(specs.map { it.name }.distinct().size == specs.size) {
            "Tensor $role names must be unique"
        }
        specs.forEach { tensor ->
            require(tensor.name.isNotBlank() && tensor.elementType.isNotBlank()) {
                "Tensor name and element type must not be blank"
            }
            require(tensor.shape.isNotEmpty() && tensor.shape.all { it == -1L || it > 0L }) {
                "Tensor shape must use positive dimensions or -1 for a dynamic dimension"
            }
            require(tensor.layout.isNotBlank() && tensor.colorOrder.isNotBlank()) {
                "Tensor layout and colour order must not be blank"
            }
            require(tensor.minimumValue.isFinite() && tensor.maximumValue.isFinite() &&
                tensor.minimumValue <= tensor.maximumValue) {
                "Tensor numeric range is invalid"
            }
        }
    }

    private fun validateHttps(value: String, description: String) {
        val uri = runCatching { URI(value) }.getOrElse {
            throw IllegalArgumentException("Malformed $description", it)
        }
        require(uri.scheme.equals("https", ignoreCase = true) &&
            !uri.host.isNullOrBlank() && uri.userInfo == null) {
            "$description must be an absolute HTTPS URL without embedded credentials"
        }
    }
}
