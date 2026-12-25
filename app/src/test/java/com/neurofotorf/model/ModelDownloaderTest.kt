package com.neurofotorf.model

import java.io.File
import java.net.URL
import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelDownloaderTest {
    @Test
    fun acceptsAbsoluteHttpsRedirect() {
        val result = resolveHttpsRedirect(
            URL("https://huggingface.co/model/file"),
            "https://cdn-lfs.huggingface.co/signed/model.onnx"
        )

        assertEquals("https", result.protocol)
        assertEquals("cdn-lfs.huggingface.co", result.host)
        assertEquals("/signed/model.onnx", result.path)
    }

    @Test
    fun acceptsRelativeHttpsRedirect() {
        val result = resolveHttpsRedirect(
            URL("https://example.com/models/current"),
            "../releases/model.onnx"
        )

        assertEquals("https://example.com/releases/model.onnx", result.toString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsHttpRedirect() {
        resolveHttpsRedirect(
            URL("https://huggingface.co/model/file"),
            "http://insecure.example/model.onnx"
        )
    }

    @Test
    fun protocolRelativeRedirectInheritsHttpsScheme() {
        val result = resolveHttpsRedirect(
            URL("https://huggingface.co/model/file"),
            "//cdn.example/model.onnx"
        )
        assertEquals("https", result.protocol)
        assertEquals("cdn.example", result.host)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyRedirectLocation() {
        resolveHttpsRedirect(URL("https://example.com/model"), " ")
    }

    @Test
    fun successfulInstallReplacesPreviousModel() {
        val directory = Files.createTempDirectory("model-install").toFile()
        try {
            val temporary = File(directory, "model.download").apply { writeText("new-model") }
            val target = File(directory, "model.onnx").apply { writeText("old-model") }
            val backup = File(directory, "model.previous")

            installDownloadedModel(temporary, target, backup)

            assertEquals("new-model", target.readText())
            assertFalse(temporary.exists())
            assertFalse(backup.exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun failedInstallRestoresPreviousModel() {
        val directory = Files.createTempDirectory("model-rollback").toFile()
        try {
            val temporary = File(directory, "missing.download")
            val target = File(directory, "model.onnx").apply { writeText("old-model") }
            val backup = File(directory, "model.previous")

            try {
                installDownloadedModel(temporary, target, backup)
                throw AssertionError("Expected installation to fail")
            } catch (_: IllegalStateException) {
                // A missing verified download must not remove the installed model.
            }

            assertTrue(target.exists())
            assertEquals("old-model", target.readText())
            assertFalse(backup.exists())
        } finally {
            directory.deleteRecursively()
        }
    }

}
