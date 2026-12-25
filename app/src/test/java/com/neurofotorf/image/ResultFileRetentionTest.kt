package com.neurofotorf.image

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultFileRetentionTest {
    @Test
    fun deletesOnlyExpiredJpegsDirectlyInsideResultsDirectory() {
        val root = Files.createTempDirectory("neurofoto-retention-").toFile()
        try {
            val now = 2_000_000_000_000L
            val expired = File(root, "expired.jpg").apply {
                writeText("old")
                setLastModified(now - 31L * DAY)
            }
            val recent = File(root, "recent.jpg").apply {
                writeText("new")
                setLastModified(now - 2L * DAY)
            }
            val otherFormat = File(root, "expired.png").apply {
                writeText("keep")
                setLastModified(now - 60L * DAY)
            }
            val nestedDirectory = File(root, "nested").apply { mkdirs() }
            val nested = File(nestedDirectory, "expired.jpg").apply {
                writeText("keep")
                setLastModified(now - 60L * DAY)
            }

            val deleted = ResultFileRetention.prune(root, nowMillis = now)

            assertEquals(1, deleted)
            assertFalse(expired.exists())
            assertTrue(recent.exists())
            assertTrue(otherFormat.exists())
            assertTrue(nested.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun doesNothingForMissingDirectoryOrNegativeRetention() {
        val root = createTempDir(prefix = "neurofoto-retention-")
        try {
            assertEquals(0, ResultFileRetention.prune(File(root, "missing")))
            assertEquals(0, ResultFileRetention.prune(root, maxAgeMillis = -1L))
        } finally {
            root.deleteRecursively()
        }
    }

    private companion object {
        const val DAY = 24L * 60L * 60L * 1000L
    }
}
