package com.neurofotorf.model

/**
 * Metadata contract for a single-face RGB restoration ONNX graph.
 *
 * This is intentionally independent of ONNX Runtime so its validation can be
 * unit-tested without native runtime or a redistributable model checkpoint.
 */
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

object FaceRestorationModelContract {
    const val INPUT_NAME = "input"
    const val OUTPUT_NAME = "output"
    const val FACE_SIZE = 512

    /**
     * Validates the explicit GFPGAN-style adapter contract: one float32 RGB
     * NCHW input and one float32 RGB NCHW output, both 512x512.
     * Dynamic batch is accepted only when it can represent batch=1.
     */
    fun validate(metadata: FaceRestorationModelMetadata) {
        require(metadata.inputs.size == 1) { "Face model must have exactly one input" }
        require(metadata.outputs.size == 1) { "Face model must have exactly one output" }
        val input = metadata.inputs.single()
        val output = metadata.outputs.single()
        require(input.name == INPUT_NAME) { "Unexpected face-model input name: ${input.name}" }
        require(output.name == OUTPUT_NAME) { "Unexpected face-model output name: ${output.name}" }
        require(input.elementType == FaceRestorationTensorMetadata.ElementType.FLOAT32 &&
            output.elementType == FaceRestorationTensorMetadata.ElementType.FLOAT32) {
            "Face model input and output must be float32"
        }
        require(input.dimensions == listOf(1L, 3L, FACE_SIZE.toLong(), FACE_SIZE.toLong()) ||
            input.dimensions == listOf(-1L, 3L, FACE_SIZE.toLong(), FACE_SIZE.toLong())) {
            "Face model input must have shape [1,3,512,512] or dynamic batch [-1,3,512,512]"
        }
        require(output.dimensions == listOf(1L, 3L, FACE_SIZE.toLong(), FACE_SIZE.toLong()) ||
            output.dimensions == listOf(-1L, 3L, FACE_SIZE.toLong(), FACE_SIZE.toLong())) {
            "Face model output must have shape [1,3,512,512] or dynamic batch [-1,3,512,512]"
        }
    }
}
