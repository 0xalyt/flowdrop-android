package com.flowdrop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ShelfCacheTest {

    @Test
    fun cacheBudgetRejectsOverflowAndAcceptsExactLimit() {
        val limit = ShelfCache.MAX_TOTAL_BYTES
        assertTrue(ShelfCache.canFit(0L, limit))
        assertTrue(ShelfCache.canFit(limit - 1L, 1L))
        assertFalse(ShelfCache.canFit(limit, 1L))
        assertFalse(ShelfCache.canFit(Long.MAX_VALUE, 1L))
        assertFalse(ShelfCache.canFit(-1L, 1L))
        assertFalse(ShelfCache.canFit(0L, -1L))
    }

    @Test
    fun byteCountIncludesOnlyFilesUnderTheShelfDirectory() {
        val root = Files.createTempDirectory("flowdrop-cache-test").toFile()
        try {
            val shelf = File(root, "shelf").apply { mkdirs() }
            File(shelf, "one.bin").writeBytes(ByteArray(7))
            File(shelf, "two.bin").writeBytes(ByteArray(11))
            File(root, "unrelated.bin").writeBytes(ByteArray(101))
            assertEquals(18L, ShelfCache.cachedBytes(shelf))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun startupCleanupRemovesOnlyOrphanedShelfCache() {
        val root = Files.createTempDirectory("flowdrop-cache-cleanup-test").toFile()
        try {
            val shelf = File(root, "shelf").apply { mkdirs() }
            File(shelf, "orphan.bin").writeText("temporary imported content")
            val unrelated = File(root, "unrelated.bin").apply { writeText("keep") }

            ShelfCache.clearStaleCache(root)

            assertFalse(shelf.exists())
            assertTrue(unrelated.isFile)
            assertEquals("keep", unrelated.readText())
        } finally {
            root.deleteRecursively()
        }
    }
}
