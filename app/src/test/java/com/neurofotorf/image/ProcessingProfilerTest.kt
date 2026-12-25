package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProcessingProfilerTest {
    @Test
    fun accumulatesRepeatedStageMeasurementsAndKeepsInsertionOrder() {
        val profiler = ProcessingProfiler()
        profiler.record("decode", 12L)
        profiler.record("inference", 80L)
        profiler.record("inference", 20L)

        assertEquals(112L, profiler.totalMs())
        assertEquals("decode=12;inference=100", profiler.summary())
    }

    @Test
    fun snapshotIsAnImmutableCopyOfRecordedValues() {
        val profiler = ProcessingProfiler()
        profiler.record("decode", 5L)

        val snapshot = profiler.snapshot()
        profiler.record("decode", 7L)

        assertEquals(mapOf("decode" to 5L), snapshot)
        assertEquals(mapOf("decode" to 12L), profiler.snapshot())
    }

    @Test
    fun rejectsInvalidMeasurements() {
        val profiler = ProcessingProfiler()
        assertThrows(IllegalArgumentException::class.java) {
            profiler.record("", 1L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            profiler.record("decode", -1L)
        }
    }
}
