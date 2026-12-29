package app.stickerhub.domain

import java.text.Normalizer
import java.util.Locale

object SearchNormalizer {

    private val MULTI_WHITESPACE = Regex("\\s+")

    /**
     * Normalizes text identically for indexing and querying:
     * NFKC -> lowercase(Locale.ROOT) -> katakana to hiragana -> collapse whitespace & trim.
     * Preserves diacritics so Japanese dakuten/handakuten remain distinct.
     */
    fun normalize(text: String): String {
        if (text.isEmpty()) return ""
        val nfkc = Normalizer.normalize(text, Normalizer.Form.NFKC)
        val lowered = nfkc.lowercase(Locale.ROOT)
        val sb = StringBuilder(lowered.length)
        for (ch in lowered) {
            // Standard Katakana (U+30A1..U+30F6) -> Hiragana (U+3041..U+3096)
            val mapped = if (ch in '\u30A1'..'\u30F6') {
                (ch.code - 0x60).toChar()
            } else {
                ch
            }
            sb.append(mapped)
        }
        return MULTI_WHITESPACE.replace(sb.toString(), " ").trim()
    }

    fun tokenize(query: String): List<String> {
        val norm = normalize(query)
        if (norm.isEmpty()) return emptyList()
        return norm.split(' ').filter { it.isNotEmpty() }
    }

    fun escapeLike(token: String): String {
        val sb = StringBuilder(token.length + 4)
        for (ch in token) {
            when (ch) {
                '\\', '%', '_' -> {
                    sb.append('\\')
                    sb.append(ch)
                }
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
