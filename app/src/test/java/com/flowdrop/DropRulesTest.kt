package com.flowdrop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure drop rules. No emulator or device involved. */
class DropRulesTest {

    @Test
    fun httpUrlIsTreatedAsLink() {
        assertTrue(DropRules.isUrl("https://x.com/malonso/status/1439999537133678593"))
        assertTrue(DropRules.isUrl("http://example.com"))
    }

    @Test
    fun sentenceWithSpaceIsNotLink() {
        assertFalse(DropRules.isUrl("https://x.com and some words"))
        assertFalse(DropRules.isUrl("plain text"))
    }

    @Test
    fun blankTextIsRejected() {
        assertNull(DropRules.acceptText("   "))
        assertNull(DropRules.acceptText(null))
        assertNull(DropRules.acceptText("\n\t"))
    }

    @Test
    fun textIsTrimmedAndCapped() {
        assertEquals("hello", DropRules.acceptText("  hello  "))
        val long = "a".repeat(DropRules.MAX_TEXT_LENGTH + 500)
        assertEquals(DropRules.MAX_TEXT_LENGTH, DropRules.acceptText(long)!!.length)
    }

    @Test
    fun labelCollapsesWhitespace() {
        assertEquals("one two three", DropRules.labelFor("one   two\n three"))
        assertEquals(DropRules.MAX_LABEL_LENGTH, DropRules.labelFor("x".repeat(200)).length)
    }

    @Test
    fun fileNameCannotEscapeCacheDirectory() {
        assertEquals("my_photo.jpg", DropRules.sanitizeFileName("../../my photo.jpg"))
        assertEquals("passwd", DropRules.sanitizeFileName("/etc/passwd"))
        assertNull(DropRules.sanitizeFileName("../"))
        assertNull(DropRules.sanitizeFileName(null))
    }

    @Test
    fun longFileNameIsCapped() {
        val capped = DropRules.sanitizeFileName("a".repeat(400) + ".png")!!
        assertEquals(DropRules.MAX_FILE_NAME_LENGTH, capped.length)
    }

    @Test
    fun imageMimeIsDetected() {
        assertTrue(DropRules.isImage("image/png"))
        assertFalse(DropRules.isImage("application/pdf"))
        assertFalse(DropRules.isImage(null))
    }
}
