package com.neurofotorf.model

data class FaceRestorationTensorMetadata(
    val name: String,
    val elementType: ElementType,
    val dimensions: List<Long>
) {
    enum class ElementType { FLOAT32, FLOAT16, INT8, OTHER }
}

data class FaceRestorationModelMetadata(
    val inputs: List<FaceRestorationTensorMetadata>,
    val outputs: List<FaceRestorationTensorMetadata>
)

data class FaceRestorationIoNames(val input: String, val output: String)

object FaceRestorationModelContract {
    const val FACE_SIZE = 512
    private fun faceShape(shape: List<Long>) =
        shape == listOf(1L, 3L, FACE_SIZE.toLong(), FACE_SIZE.toLong()) ||
        shape == listOf(-1L, 3L, FACE_SIZE.toLong(), FACE_SIZE.toLong())

    /** Resolves a single RGB face output; an explicit name is required for ambiguous graphs. */
    fun validate(
        metadata: FaceRestorationModelMetadata,
        preferredOutputName: String? = null
    ): FaceRestorationIoNames {
        require(metadata.inputs.size == 1) { "Face model must have exactly one input" }
        val input = metadata.inputs.single()
        require(input.name.isNotBlank()) { "Face-model input name is empty" }
        require(input.elementType == FaceRestorationTensorMetadata.ElementType.FLOAT32) {
            "Face-model input must be float32"
        }
        require(faceShape(input.dimensions)) {
            "Face-model input must be [1,3,512,512] or [-1,3,512,512]"
        }
        val candidates = metadata.outputs.filter {
            it.name.isNotBlank() &&
                it.elementType == FaceRestorationTensorMetadata.ElementType.FLOAT32 &&
                faceShape(it.dimensions)
        }
        require(candidates.isNotEmpty()) { "Face model has no float32 RGB [1,3,512,512] output" }
        val selected = if (preferredOutputName == null) {
            require(candidates.size == 1) {
                "Face model has multiple compatible image outputs; explicit output selection is required"
            }
            candidates.single()
        } else {
            candidates.singleOrNull { it.name == preferredOutputName }
                ?: throw IllegalArgumentException(
                    "Selected face output '$preferredOutputName' is missing or has an incompatible tensor contract"
                )
        }
        return FaceRestorationIoNames(input.name, selected.name)
    }
}
