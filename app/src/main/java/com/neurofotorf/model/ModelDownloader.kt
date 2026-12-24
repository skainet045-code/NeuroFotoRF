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

/** Explicit, checksum-verified download into private filesDir/models. Never accepts non-HTTPS URLs. */
class ModelDownloader(private val context:Context) {
    fun download(url:String,fileName:String,expectedSha256:String):Flow<Float> = flow {
        require(url.startsWith("https://",ignoreCase=true)) { "Only HTTPS model URLs are allowed" }
        require(fileName.matches(Regex("[A-Za-z0-9._-]+"))) { "Invalid model file name" }
        require(expectedSha256.matches(Regex("[a-fA-F0-9]{64}"))) { "A SHA-256 checksum is required" }
        val dir=File(context.filesDir,"models").apply { mkdirs() }
        val target=File(dir,fileName); val temp=File(dir,"$fileName.download")
        val connection=(URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout=15000; readTimeout=30000; requestMethod="GET"; instanceFollowRedirects=false
        }
        try {
            connection.connect()
            require(connection.responseCode in 200..299) { "Model server returned HTTP ${connection.responseCode}" }
            val total=connection.contentLengthLong
            val digest=MessageDigest.getInstance("SHA-256")
            var copied=0L
            connection.inputStream.use { input -> temp.outputStream().buffered().use { output ->
                val buffer=ByteArray(64*1024)
                while(true) {
                    currentCoroutineContext().ensureActive()
                    val count=input.read(buffer); if(count<0) break
                    output.write(buffer,0,count); digest.update(buffer,0,count); copied+=count
                    if(total>0) emit((copied.toFloat()/total).coerceIn(0f,1f))
                }
            } }
            val actual=digest.digest().joinToString("") { "%02x".format(it) }
            require(actual.equals(expectedSha256,ignoreCase=true)) { "Model checksum mismatch" }
            if(target.exists()) target.delete()
            check(temp.renameTo(target)) { "Could not finalize model file" }
            emit(1f)
        } catch(t:Throwable) { temp.delete(); throw t }
        finally { connection.disconnect() }
    }.flowOn(Dispatchers.IO)
}
