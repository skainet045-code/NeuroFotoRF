package com.neurofotorf.image

/**
 * Lightweight per-job timing collector. Records wall-clock durations for sequential
 * processing stages without adding work to the per-pixel or per-tile hot path.
 */
class ProcessingProfiler {
    private val durations = linkedMapOf<String, Long>()

    fun record(stage: String, durationMs: Long) {
        require(stage.isNotBlank()) { "Stage name must not be blank" }
        require(durationMs >= 0L) { "Duration cannot be negative" }
        durations[stage] = Math.addExact(durations[stage] ?: 0L, durationMs)
    }

    fun snapshot(): Map<String, Long> = durations.toMap()

    fun totalMs(): Long = durations.values.fold(0L, Math::addExact)

    /** Compact, stable diagnostic string suitable for WorkManager output and logs. */
    fun summary(): String = durations.entries.joinToString(";") { (stage, duration) ->
        "$stage=$duration"
    }
}
