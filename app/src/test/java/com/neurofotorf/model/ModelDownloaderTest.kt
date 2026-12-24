package com.neurofotorf.model

import java.net.URL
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
}
