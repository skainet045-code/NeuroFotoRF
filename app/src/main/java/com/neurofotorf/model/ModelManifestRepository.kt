package com.neurofotorf.model

import android.content.Context
import java.io.IOException

/** Loads the reviewed model catalogue shipped inside the APK. */
object ModelManifestRepository {
    const val ASSET_NAME = "models-manifest.json"

    @Throws(IOException::class, IllegalArgumentException::class)
    fun load(context: Context): ModelManifest {
        val source = context.applicationContext.assets.open(ASSET_NAME)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        return ModelManifestParser.parse(source)
    }

    /** Returns reviewed metadata even when an artifact remains a non-downloadable candidate. */
    fun findEntry(context: Context, modelId: String): ModelManifestEntry? {
        require(modelId.isNotBlank()) { "Model ID must not be blank" }
        return load(context).models.singleOrNull { it.id == modelId }
    }

    /**
     * Returns only a model explicitly allowed for download by the APK manifest.
     * Unknown IDs and research-only candidates return null before network access.
     */
    fun findDownloadable(context: Context, modelId: String): ModelDefinition? {
        require(modelId.isNotBlank()) { "Model ID must not be blank" }
        val entry = load(context).models.singleOrNull { it.id == modelId } ?: return null
        if (!entry.downloadable || entry.status != ManifestModelStatus.ACTIVE) return null
        return entry.toDownloadDefinition()
    }
}
