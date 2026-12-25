package com.neurofotorf.model

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Atomically installs a verified download while retaining the previous model on failure. */
internal fun installDownloadedModel(temporary: File, target: File, backup: File) {
    var previousModelMoved = false
    try {
        if (backup.exists()) check(backup.delete()) { "Could not remove a stale model backup" }
        if (target.exists()) {
            check(target.renameTo(backup)) { "Could not preserve the previous model file" }
            previousModelMoved = true
        }
        check(temporary.renameTo(target)) { "Could not finalize model file" }
        if (previousModelMoved) { backup.delete(); previousModelMoved = false }
    } catch (error: Throwable) {
        if (previousModelMoved && !target.exists()) backup.renameTo(target)
        throw error
    }
}
internal fun resolveHttpsRedirect(baseUrl: URL, location: String): URL {
    require(location.isNotBlank()) { "Redirect response did not include a Location header" }
    return URL(baseUrl, location).also { nextUrl ->
        require(nextUrl.protocol.equals("https", ignoreCase = true)) {
            "Model download redirects must remain on HTTPS"
        }
    }
}

/** Explicit checksum-verified download into private filesDir/models. */
class ModelDownloader(
    private val context: Context,
    private val maxBytes: Long = 256L * 1024L * 1024L
) {
    fun download(url: String, fileName: String, expectedSha256: String): Flow<Float> = flow {
        require(url.startsWith("https://", true)) { "Only HTTPS model URLs are allowed" }
        require(fileName.matches(Regex("[A-Za-z0-9._-]+")))
        require(expectedSha256.matches(Regex("[a-fA-F0-9]{64}")))
        require(maxBytes > 0)

        val directory = File(context.filesDir, "models").apply { mkdirs() }
        val target = File(directory, fileName)
        val temporary = File(directory, "$fileName.download")
        val backup = File(directory, "$fileName.previous")
        val coroutineContext = currentCoroutineContext()
        var connection: HttpURLConnection? = null

        try {
            connection = openHttpsConnection(URL(url))
            require(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "Model server returned HTTP ${connection.responseCode}"
            }

            val total = connection.contentLengthLong
            require(total <= maxBytes || total < 0) { "Model file exceeds the download size limit" }
            val digest = MessageDigest.getInstance("SHA-256")
            var copied = 0L

            connection.inputStream.use { input ->
                temporary.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        copied += count
                        require(copied <= maxBytes) { "Model file exceeds the download size limit" }
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        if (total > 0) emit((copied.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }

            require(copied > 0L) { "Downloaded model file is empty" }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            require(actual.equals(expectedSha256, ignoreCase = true)) {
                "Model checksum mismatch"
            }

            installDownloadedModel(temporary, target, backup)
            emit(1f)
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        } finally {
            connection?.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    private fun openHttpsConnection(initialUrl: URL): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS + 1) { redirectCount ->
            require(currentUrl.protocol.equals("https", ignoreCase = true)) {
                "Model download redirects must remain on HTTPS"
            }
            val current = (currentUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                requestMethod = "GET"
                instanceFollowRedirects = false
            }
            // A failed TLS handshake, timeout or malformed response can throw
            // before this connection is returned to the caller. Disconnect it
            // here so failed redirect attempts do not retain sockets.
            val status = try {
                current.responseCode
            } catch (error: Throwable) {
                current.disconnect()
                throw error
            }
            if (status in REDIRECT_CODES) {
                val location = current.getHeaderField("Location")
                current.disconnect()
                require(redirectCount < MAX_REDIRECTS) { "Too many model download redirects" }
                currentUrl = resolveHttpsRedirect(currentUrl, location.orEmpty())
            } else {
                return current
            }
        }
        error("Too many model download redirects")
    }

    private companion object {
        const val MAX_REDIRECTS = 5
        val REDIRECT_CODES = setOf(
            HttpURLConnection.HTTP_MOVED_PERM,
            HttpURLConnection.HTTP_MOVED_TEMP,
            HttpURLConnection.HTTP_SEE_OTHER,
            307,
            308
        )
    }
}
