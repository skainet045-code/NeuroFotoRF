package com.neurofotorf.model

import org.junit.Assert.assertThrows
import org.junit.Test

class FaceRestorationModelContractTest {
    private fun metadata(
        inputName: String = "input",
        outputName: String = "output",
        inputType: FaceRestorationTensorMetadata.ElementType = FaceRestorationTensorMetadata.ElementType.FLOAT32,
        outputType: FaceRestorationTensorMetadata.ElementType = FaceRestorationTensorMetadata.ElementType.FLOAT32,
        inputShape: List<Long> = listOf(1, 3, 512, 512),
        outputShape: List<Long> = listOf(1, 3, 512, 512),
        inputCount: Int = 1,
        outputCount: Int = 1
    ) = FaceRestorationModelMetadata(
        inputs = List(inputCount) { FaceRestorationTensorMetadata(inputName, inputType, inputShape) },
        outputs = List(outputCount) { FaceRestorationTensorMetadata(outputName, outputType, outputShape) }
    )

    @Test fun acceptsStaticSingleImageContract() {
        FaceRestorationModelContract.validate(metadata())
    }

    @Test fun acceptsDynamicBatchWhenSingleImageIsSupported() {
        FaceRestorationModelContract.validate(
            metadata(inputShape = listOf(-1, 3, 512, 512), outputShape = listOf(-1, 3, 512, 512))
        )
    }

    @Test fun rejectsUnexpectedNames() {
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(metadata(inputName = "images"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(metadata(outputName = "restored"))
        }
    }

    @Test fun rejectsWrongTensorTypesAndShapes() {
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(
                metadata(inputType = FaceRestorationTensorMetadata.ElementType.FLOAT16)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(metadata(inputShape = listOf(1, 3, 256, 256)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(metadata(outputShape = listOf(1, 3, 512, 256)))
        }
    }

    @Test fun rejectsMultipleInputsOrOutputs() {
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(metadata(inputCount = 2))
        }
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(metadata(outputCount = 2))
        }
    }
}
