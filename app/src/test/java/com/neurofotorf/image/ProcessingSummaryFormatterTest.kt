package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessingSummaryFormatterTest {
    @Test fun formatsKnownStagesAndTotal() {
        val result = ProcessingSummaryFormatter.format("decode=120;model_startup=2500;tiled_processing=8400;jpeg_encode=300")
        assertTrue(result.contains("чтение фото 120 мс"))
        assertTrue(result.contains("запуск модели 2.5 с"))
        assertTrue(result.contains("обработка 8.4 с"))
        assertTrue(result.contains("всего 11.3 с"))
    }
    @Test fun includesSelectedExecutionProvider() {
        val result = ProcessingSummaryFormatter.format("decode=80;tiled_processing=900", "XNNPACK")
        assertTrue(result.contains("движок CPU XNNPACK"))
    }
    @Test fun includesSourceInferenceOutputAndTileCount() {
        val workload = "source_width=4000;source_height=3000;inference_width=1460;inference_height=1095;output_width=5840;output_height=4380;tiles=35"
        val result = ProcessingSummaryFormatter.format("decode=10", workloadSummary = workload)
        assertTrue(result.contains("фото 4000×3000"))
        assertTrue(result.contains("вход обработки 1460×1095"))
        assertTrue(result.contains("выход 5840×4380"))
        assertTrue(result.contains("тайлов 35"))
    }
    @Test fun ignoresIncompleteOrInvalidWorkloadSummary() {
        val result = ProcessingSummaryFormatter.format("decode=10", workloadSummary = "source_width=-2;tiles=0")
        assertEquals("Время этапов: чтение фото 10 мс · всего 10 мс", result)
    }
    @Test fun ignoresUnknownProviderNames() {
        val result = ProcessingSummaryFormatter.format("decode=80", "UNKNOWN")
        assertTrue(!result.contains("движок"))
    }
    @Test fun ignoresUnknownAndMalformedEntries() {
        val result = ProcessingSummaryFormatter.format("decode=50;unknown=90;bad;lama=nope")
        assertEquals("Время этапов: чтение фото 50 мс · всего 50 мс", result)
    }
    @Test fun emptyOrInvalidSummaryProducesNoUiText() {
        assertEquals("", ProcessingSummaryFormatter.format(""))
        assertEquals("", ProcessingSummaryFormatter.format("unknown=5;bad"))
    }
    @Test fun rejectsNegativeDurations() {
        assertEquals("", ProcessingSummaryFormatter.format("decode=-1"))
    }
}
