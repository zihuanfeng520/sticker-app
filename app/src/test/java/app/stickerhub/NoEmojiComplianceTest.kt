package app.stickerhub

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guardrail test required by Spec Section 8.1.G:
 * Scans all production Kotlin sources and XML resources for Unicode emojis or pictographs.
 */
class NoEmojiComplianceTest {

    @Test
    fun productionSourcesAndResourcesContainNoEmoji() {
        val projectRoot = locateAppMainDir()
        val violations = mutableListOf<String>()

        projectRoot.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .forEach { file ->
                file.readLines(Charsets.UTF_8).forEachIndexed { index, line ->
                    var i = 0
                    while (i < line.length) {
                        val cp = line.codePointAt(i)
                        if (isForbiddenEmojiCodePoint(cp)) {
                            violations += "${file.relativeTo(projectRoot)}:${index + 1} contains U+${cp.toString(16).uppercase()}"
                        }
                        i += Character.charCount(cp)
                    }
                }
            }

        assertTrue(
            "Found forbidden emoji code points in production code/resources:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    private fun locateAppMainDir(): File {
        val candidates = listOf(
            File("src/main"),
            File("app/src/main")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src/main directory from ${File(".").absolutePath}")
    }

    private fun isForbiddenEmojiCodePoint(cp: Int): Boolean {
        return cp in 0x1F300..0x1FAFF ||
            cp in 0x2600..0x27BF ||
            cp == 0xFE0F ||
            cp in 0x1F1E6..0x1F1FF
    }
}
