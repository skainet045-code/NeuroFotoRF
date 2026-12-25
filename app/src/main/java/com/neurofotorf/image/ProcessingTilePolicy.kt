package com.neurofotorf.image

/** Processing policy tuned conservatively for Android heap classes. */
internal fun tileSizeForMemoryClass(memoryClassMb: Int): Int {
    require(memoryClassMb > 0) { "Memory class must be positive" }
    return when {
        memoryClassMb >= 512 -> 256
        memoryClassMb >= 256 -> 192
        else -> 128
    }
}

/** These modes promise learned restoration/super-resolution, not a CPU filter. */
internal val EnhancementMode.requiresAiModel: Boolean
    get() = this == EnhancementMode.PORTRAIT ||
        this == EnhancementMode.SUPER_SHARP_X2

/** Real-ESRGAN already reconstructs detail; avoid a costly second sharpening pass. */
internal fun shouldApplyCpuPostFilter(mode: EnhancementMode): Boolean =
    mode != EnhancementMode.PORTRAIT &&
        mode != EnhancementMode.SUPER_SHARP_X2
