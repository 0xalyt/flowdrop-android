package com.flowdrop

import java.io.File

/**
 * Storage limits and process-start cleanup for the temporary shelf cache.
 * Imported content is local-only and is deliberately not restored after a process restart.
 */
object ShelfCache {
    const val MAX_TOTAL_BYTES = 64L * 1024L * 1024L

    /** Removes orphaned imported files left by a process that ended before normal item cleanup. */
    fun clearStaleCache(cacheDir: File) {
        val shelfDir = File(cacheDir, "shelf")
        if (!shelfDir.isDirectory) return
        shelfDir.listFiles()?.forEach { child ->
            if (child.isDirectory) child.deleteRecursively() else child.delete()
        }
        shelfDir.delete()
    }

    /** Saturating byte count for the app-owned shelf directory. */
    fun cachedBytes(shelfDir: File): Long {
        if (!shelfDir.isDirectory) return 0L
        var total = 0L
        for (file in shelfDir.walkTopDown().filter { it.isFile }) {
            val length = file.length()
            if (length > MAX_TOTAL_BYTES - total) return MAX_TOTAL_BYTES
            total += length
        }
        return total
    }

    /** Overflow-safe check used before and during bounded imports. */
    fun canFit(currentBytes: Long, incomingBytes: Long, maxBytes: Long = MAX_TOTAL_BYTES): Boolean {
        if (currentBytes < 0L || incomingBytes < 0L || maxBytes < 0L || incomingBytes > maxBytes) return false
        return currentBytes <= maxBytes - incomingBytes
    }
}
