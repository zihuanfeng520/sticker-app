package app.stickerhub.domain

import java.text.Normalizer
import java.util.Locale

object FileNameSanitizer {

    private const val MAX_UTF8_BYTES = 240

    private val ILLEGAL_MAP: Map<Char, Char> = mapOf(
        '\\' to '＼',
        ':' to '：',
        '*' to '＊',
        '?' to '？',
        '"' to '＂',
        '<' to '＜',
        '>' to '＞',
        '|' to '｜'
    )

    fun sanitizeSegment(raw: String): String {
        val nfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val sb = StringBuilder(nfc.length)
        var i = 0
        while (i < nfc.length) {
            val cp = nfc.codePointAt(i)
            val charCount = Character.charCount(cp)
            if (isDisallowedCodePoint(cp)) {
                i += charCount
                continue
            }
            if (charCount == 1) {
                val ch = nfc[i]
                sb.append(ILLEGAL_MAP[ch] ?: ch)
            } else {
                sb.appendCodePoint(cp)
            }
            i += charCount
        }

        // Trim leading/trailing whitespace and trailing dots
        var cleaned = sb.toString().trim()
        while (cleaned.endsWith('.')) {
            cleaned = cleaned.dropLast(1).trimEnd()
        }

        if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") {
            return "_"
        }

        return truncateUtf8PreservingExtension(cleaned, MAX_UTF8_BYTES)
    }

    fun sanitizePath(remotePath: String): List<String> {
        return remotePath
            .split('/')
            .filter { it.isNotEmpty() }
            .map { sanitizeSegment(it) }
    }

    fun resolveCollision(name: String, existingLowercaseNames: Set<String>): String {
        if (name.lowercase(Locale.ROOT) !in existingLowercaseNames) {
            return name
        }
        val (base, ext) = splitNameAndExtension(name)
        var index = 1
        while (true) {
            val suffix = "-$index"
            val extBytes = ext.toByteArray(Charsets.UTF_8).size
            val suffixBytes = suffix.toByteArray(Charsets.UTF_8).size
            val maxBaseBytes = (MAX_UTF8_BYTES - extBytes - suffixBytes).coerceAtLeast(1)
            val truncatedBase = truncateUtf8ByCodePoints(base, maxBaseBytes).ifEmpty { "_" }
            val candidate = "$truncatedBase$suffix$ext"
            if (candidate.lowercase(Locale.ROOT) !in existingLowercaseNames) {
                return candidate
            }
            index++
        }
    }

    private fun isDisallowedCodePoint(cp: Int): Boolean {
        return when {
            cp in 0x0000..0x001F -> true
            cp == 0x007F -> true
            cp in 0x202A..0x202E -> true
            cp in 0x2066..0x2069 -> true
            cp == 0x200B -> true
            cp == 0xFEFF -> true
            // Keep U+200C and U+200D explicitly
            else -> false
        }
    }

    private fun truncateUtf8PreservingExtension(name: String, maxBytes: Int): String {
        if (name.toByteArray(Charsets.UTF_8).size <= maxBytes) return name

        val (base, ext) = splitNameAndExtension(name)
        val extBytes = ext.toByteArray(Charsets.UTF_8).size
        return if (ext.isNotEmpty() && extBytes < maxBytes - 4) {
            val allowedBaseBytes = maxBytes - extBytes
            val trimmedBase = truncateUtf8ByCodePoints(base, allowedBaseBytes).trimEnd().trimEnd('.')
            val safeBase = if (trimmedBase.isEmpty()) "_" else trimmedBase
            safeBase + ext
        } else {
            truncateUtf8ByCodePoints(name, maxBytes).trimEnd().trimEnd('.').ifEmpty { "_" }
        }
    }

    private fun splitNameAndExtension(name: String): Pair<String, String> {
        val lastDot = name.lastIndexOf('.')
        if (lastDot <= 0 || lastDot == name.length - 1) {
            return name to ""
        }
        val ext = name.substring(lastDot)
        // Treat extensions up to 16 chars as valid file extensions
        return if (ext.length <= 16) {
            name.substring(0, lastDot) to ext
        } else {
            name to ""
        }
    }

    private fun truncateUtf8ByCodePoints(text: String, maxBytes: Int): String {
        val out = StringBuilder()
        var usedBytes = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val charCount = Character.charCount(cp)
            val cpBytes = utf8ByteLength(cp)
            if (usedBytes + cpBytes > maxBytes) {
                break
            }
            out.appendCodePoint(cp)
            usedBytes += cpBytes
            i += charCount
        }
        // Avoid trailing zero-width joiner left dangling after truncation
        while (out.isNotEmpty() && out.last() == '\u200D') {
            out.deleteCharAt(out.length - 1)
        }
        return out.toString()
    }

    private fun utf8ByteLength(cp: Int): Int = when {
        cp <= 0x7F -> 1
        cp <= 0x7FF -> 2
        cp <= 0xFFFF -> 3
        else -> 4
    }
}
