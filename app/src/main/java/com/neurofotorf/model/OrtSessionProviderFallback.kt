package com.neurofotorf.model

internal enum class OrtExecutionProvider {
    NNAPI,
    XNNPACK,
    CPU
}

/** Opens and validates candidate sessions one at a time, closing each rejected session first. */
internal object OrtSessionProviderFallback {
    fun <T : AutoCloseable> open(
        providers: List<OrtExecutionProvider>,
        openSession: (OrtExecutionProvider) -> T,
        validateSession: (T) -> Unit,
        onSelected: (OrtExecutionProvider) -> Unit = {}
    ): T {
        require(providers.isNotEmpty()) { "At least one ONNX execution provider is required" }
        var lastError: Exception? = null

        for (provider in providers) {
            val candidate = try {
                openSession(provider)
            } catch (error: Exception) {
                lastError = error
                continue
            }

            try {
                validateSession(candidate)
                onSelected(provider)
                return candidate
            } catch (error: Throwable) {
                runCatching { candidate.close() }
                    .exceptionOrNull()
                    ?.let(error::addSuppressed)
                when (error) {
                    is VirtualMachineError, is ThreadDeath -> throw error
                    is Exception -> lastError = error
                    else -> throw error
                }
            }
        }

        throw IllegalStateException(
            "No configured ONNX execution provider could run this model",
            lastError
        )
    }
}