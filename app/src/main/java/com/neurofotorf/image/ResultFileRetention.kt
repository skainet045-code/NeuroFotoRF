package com.neurofotorf.image

import java.io.File

/**
 * Removes only expired JPEG outputs from the app's private results directory.
 * Recent results remain available to the UI and WorkManager after process death.
 */
internal object ResultFileRetention {
    const val DEFAULT_MAX_AGE_MILLIS: Long = 30L * 24L * 60L * 60L * 1000L

    fun prune(
        directory: File,
        nowMillis: Long = System.currentTimeMillis(),
        maxAgeMillis: Long = DEFAULT_MAX_AGE_MILLIS
    ): Int {
        if (!directory.isDirectory || maxAgeMillis < 0L) return 0
        val cutoff = nowMillis - maxAgeMillis
        val canonicalDirectory = runCatching { directory.canonicalFile }.getOrNull() ?: return 0
        var deleted = 0
        directory.listFiles()?.forEach { file ->
            val isDirectChild = runCatching {
                file.canonicalFile.parentFile == canonicalDirectory
            }.getOrDefault(false)
            if (isDirectChild && file.isFile && file.extension.equals("jpg", ignoreCase = true) &&
                file.lastModified() < cutoff && file.delete()
            ) {
                deleted++
            }
        }
        return deleted
    }
}
