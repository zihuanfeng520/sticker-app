package app.stickerhub.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileNameSanitizerTest {

    @Test
    fun replacesIllegalCharactersWithFullWidth() {
        val raw = "a\\b:c*d?e\"f<g>h|i.png"
        val expected = "a＼b：c＊d？e＂f＜g＞h｜i.png"
        assertEquals(expected, FileNameSanitizer.sanitizeSegment(raw))
    }

    @Test
    fun removesControlAndBidiCharsButKeepsZwjAndZwnj() {
        val zwjSequence = "a\u200Db\u200Cc"
        val dirty = "\u0000\u001F\u202E\u200B\uFEFF$zwjSequence\u007F"
        assertEquals(zwjSequence, FileNameSanitizer.sanitizeSegment(dirty))
    }

    @Test
    fun handlesEmptyDotsAndTrailingWhitespace() {
        assertEquals("_", FileNameSanitizer.sanitizeSegment("   "))
        assertEquals("_", FileNameSanitizer.sanitizeSegment("."))
        assertEquals("_", FileNameSanitizer.sanitizeSegment(".."))
        assertEquals("sticker", FileNameSanitizer.sanitizeSegment("  sticker...  "))
    }

    @Test
    fun truncatesUtf8BytesTo240PreservingExtensionAndCodePoints() {
        val longName = "貼".repeat(100) + ".png" // 300 bytes + 4 bytes
        val sanitized = FileNameSanitizer.sanitizeSegment(longName)
        assertTrue(sanitized.endsWith(".png"))
        assertTrue(sanitized.toByteArray(Charsets.UTF_8).size <= 240)
    }

    @Test
    fun resolvesCaseInsensitiveCollision() {
        val existing = setOf("cat.png", "cat-1.png")
        assertEquals("Cat-2.png", FileNameSanitizer.resolveCollision("Cat.png", existing))
        assertEquals("dog.png", FileNameSanitizer.resolveCollision("dog.png", existing))
    }
}
