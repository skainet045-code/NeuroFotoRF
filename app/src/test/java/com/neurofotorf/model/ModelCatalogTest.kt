package com.neurofotorf.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogTest {
    @Test
    fun activeRealEsrganHasPinnedHttpsArtifactAndSha256() {
        val model = ModelCatalog.find("realesrgan-x4plus")

        requireNotNull(model)
        assertEquals(ModelCatalog.FILE_NAME, model.fileName)
        assertEquals("107475e49b7d46412cc966481efccc3500955801", model.revision)
        assertEquals(ModelCatalog.SHA256, model.sha256)
        assertEquals(64, model.sha256.length)
        assertEquals(2, model.downloadUrls.size)
        assertTrue(model.downloadUrls.all { it.startsWith("https://") })
        assertTrue(model.downloadUrls.any { it.startsWith("https://models.skillsafe.ai/") })
        assertEquals("BSD-3-Clause", model.licenseSpdx)
        assertEquals(80L * 1024L * 1024L, model.maxBytes)
        assertEquals("https://github.com/xinntao/Real-ESRGAN/blob/a4abfb2979a7bbff3f69f58f58ae324608821e27/LICENSE", model.licenseUrl)
        assertTrue(model.provenanceUrl.endsWith(model.revision))
    }

    @Test
    fun realEsrganContractUsesRgbFloat32NchwAndScaleFour() {
        val model = ModelCatalog.REAL_ESRGAN_X4PLUS
        val input = model.inputTensors.single()
        val output = model.outputTensors.single()

        assertEquals("input", input.name)
        assertEquals("FLOAT32", input.elementType)
        assertEquals(listOf(1L, 3L, -1L, -1L), input.shape)
        assertEquals("NCHW", input.layout)
        assertEquals("RGB", input.colorOrder)
        assertEquals(0f, input.minimumValue)
        assertEquals(1f, input.maximumValue)

        assertEquals("output", output.name)
        assertEquals("FLOAT32", output.elementType)
        assertEquals(listOf(1L, 3L, -1L, -1L), output.shape)
        assertEquals("NCHW", output.layout)
        assertEquals(4, ModelCatalog.SCALE_FACTOR)
    }

    @Test
    fun onlyRuntimeVerifiedModelIsInActiveCatalog() {
        assertEquals(listOf(ModelCatalog.REAL_ESRGAN_X4PLUS), ModelCatalog.models)
    }
}
