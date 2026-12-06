package com.flowdrop

/**
 * Pure, framework-free rules used by the drag/drop pipeline. Kept separate from Android types so a
 * plain JVM unit test can cover them without an emulator.
 */
object DropRules {

    /** Hard cap on shelf items, so a low-RAM device never accumulates unbounded work. */
    const val MAX_SHELF_ITEMS = 12

    /** Longest text snippet kept per shelf item. */
    const val MAX_TEXT_LENGTH = 20_000

    /** Longest label rendered on a shelf card. */
    const val MAX_LABEL_LENGTH = 80

    /** Longest sanitized file name used for cached copies. */
    const val MAX_FILE_NAME_LENGTH = 96

    private val WHITESPACE = Regex("\\s+")
    private val UNSAFE = Regex("[^A-Za-z0-9._-]")

    fun isUrl(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
        return trimmed.startsWith("http://") || trimmed.startsWith("https://")
    }

    fun isImage(mimeType: String?): Boolean = mimeType != null && mimeType.startsWith("image/")

    /** Returns cleaned text, or null when there is nothing useful to keep. */
    fun acceptText(text: String?): String? {
        val trimmed = text?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return if (trimmed.length <= MAX_TEXT_LENGTH) trimmed else trimmed.take(MAX_TEXT_LENGTH)
    }

    /** Single-line label with collapsed whitespace, safe for a small card. */
    fun labelFor(text: String, maxLength: Int = MAX_LABEL_LENGTH): String {
        val collapsed = text.trim().replace(WHITESPACE, " ")
        if (collapsed.length <= maxLength) return collapsed
        if (maxLength <= 1) return collapsed.take(maxLength.coerceAtLeast(0))
        return collapsed.take(maxLength - 1) + "\u2026"
    }

    /** Strips directories and unsafe characters so a display name cannot escape the cache dir. */
    fun sanitizeFileName(raw: String?): String? {
        val leaf = raw?.substringAfterLast('/')?.substringAfterLast('\\') ?: return null
        val cleaned = leaf.replace(UNSAFE, "_").trim('.', '_', '-')
        if (cleaned.isEmpty()) return null
        return if (cleaned.length <= MAX_FILE_NAME_LENGTH) cleaned else cleaned.take(MAX_FILE_NAME_LENGTH)
    }
}
