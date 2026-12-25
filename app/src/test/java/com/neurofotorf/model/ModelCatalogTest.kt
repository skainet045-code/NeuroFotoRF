package com.neurofotorf.model

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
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

    @Test
    fun apkManifestActiveEntryMatchesLegacyRuntimeContract() {
        val candidates = listOf(
            File("src/main/assets/models-manifest.json"),
            File("app/src/main/assets/models-manifest.json"),
            File("../app/src/main/assets/models-manifest.json")
        )
        val manifestFile = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate app/src/main/assets/models-manifest.json from test working directory")
        val manifest = ModelManifestParser.parse(manifestFile.readText())
        val activeDefinitions = manifest.models
            .filter { it.downloadable && it.status == ManifestModelStatus.ACTIVE }
            .map { it.toDownloadDefinition() }

        assertEquals(listOf(ModelCatalog.REAL_ESRGAN_X4PLUS), activeDefinitions)
        assertEquals(1, manifest.models.count { it.downloadable })
        assertTrue(manifest.models.any { it.id == "liveportrait-pipeline" && !it.downloadable })

        val activeEntry = manifest.models.single { it.id == "realesrgan-x4plus" }
        assertEquals("Yandex Object Storage", activeEntry.mirrors.primary?.provider)
        assertNull(activeEntry.mirrors.primary?.url)
        assertTrue(activeEntry.mirrors.primary?.requiresConfiguration == true)
        assertEquals(
            listOf(
                "https://huggingface.co/skillsafe-ai/realesrgan-x4plus/resolve/107475e49b7d46412cc966481efccc3500955801/model.onnx",
                "https://models.skillsafe.ai/realesrgan-x4plus@v0.2.5.0/model.onnx"
            ),
            activeEntry.usableDownloadUrls()
        )
        assertTrue(activeEntry.mirrors.fallbacks.any {
            it.provider == "GitHub Releases" && it.url == null && it.requiresConfiguration
        })
        assertTrue(activeEntry.mirrors.fallbacks.any {
            it.provider == "GitFlic Releases" && it.url == null && it.requiresConfiguration
        })
    }
}
