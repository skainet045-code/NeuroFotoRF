package com.neurofotorf.image

/** Converts the worker's compact stage timings into a short Russian UI summary. */
object ProcessingSummaryFormatter {
    private val labels = linkedMapOf(
        "decode" to "чтение фото",
        "model_startup" to "запуск модели",
        "tiled_processing" to "обработка",
        "jpeg_encode" to "сохранение JPEG",
        "source_archive" to "архив оригинала",
        "lama" to "восстановление"
    )

    fun format(summary: String, executionProvider: String? = null): String {
        if (summary.isBlank()) return ""
        val values = summary.split(';').mapNotNull { item ->
            val separator = item.indexOf('=')
            if (separator <= 0 || separator == item.lastIndex) return@mapNotNull null
            val key = item.substring(0, separator)
            val value = item.substring(separator + 1).toLongOrNull()?.takeIf { it >= 0L }
                ?: return@mapNotNull null
            key to value
        }.toMap()
        if (values.isEmpty()) return ""
        val details = labels.mapNotNull { (key, label) -> values[key]?.let { "$label ${formatDuration(it)}" } }
        if (details.isEmpty()) return ""
        val total = values.filterKeys { it in labels }.values.fold(0L) { acc, value ->
            if (Long.MAX_VALUE - acc < value) Long.MAX_VALUE else acc + value
        }
        val providerLabel = when (executionProvider?.uppercase(java.util.Locale.ROOT)) {
            "NNAPI" -> "ускоритель NNAPI"
            "XNNPACK" -> "CPU XNNPACK"
            "CPU" -> "CPU"
            else -> null
        }
        val providerDetail = providerLabel?.let { " · движок $it" }.orEmpty()
        return "Время этапов: ${details.joinToString(" · ")} · всего ${formatDuration(total)}$providerDetail"
    }

    private fun formatDuration(milliseconds: Long): String =
        if (milliseconds < 1_000L) "$milliseconds мс"
        else String.format(java.util.Locale.ROOT, "%.1f с", milliseconds / 1_000.0)
}
