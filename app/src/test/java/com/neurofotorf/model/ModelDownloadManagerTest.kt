package com.neurofotorf.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ModelDownloadManagerTest {
    @Test
    fun parsesContentRangeForResumedDownload() {
        val range = parseContentRange("bytes 65536-131071/1048576")

        assertEquals(65_536L, range.start)
        assertEquals(131_071L, range.endInclusive)
        assertEquals(1_048_576L, range.totalBytes)
    }

    @Test
    fun appendsOnlyWhenServerConfirmsExactRequestedOffset() {
        assertEquals(
            DownloadResponseMode.APPEND,
            resolveDownloadResponseMode(
                statusCode = 206,
                requestedOffset = 65_536L,
                contentRangeHeader = "bytes 65536-131071/1048576"
            )
        )
    }

    @Test
    fun restartsWhenServerIgnoresRangeAndReturnsWholeFile() {
        assertEquals(
            DownloadResponseMode.RESTART,
            resolveDownloadResponseMode(
                statusCode = 200,
                requestedOffset = 65_536L,
                contentRangeHeader = null
            )
        )
    }

    @Test
    fun rejectsPartialResponseStartingAtWrongOffset() {
        assertThrows(IllegalArgumentException::class.java) {
            resolveDownloadResponseMode(
                statusCode = 206,
                requestedOffset = 65_536L,
                contentRangeHeader = "bytes 32768-65535/1048576"
            )
        }
    }

    @Test
    fun rejectsMalformedContentRange() {
        assertThrows(IllegalArgumentException::class.java) {
            parseContentRange("bytes nope")
        }
    }
}
