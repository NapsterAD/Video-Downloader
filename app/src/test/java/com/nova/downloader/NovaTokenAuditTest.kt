package com.nova.downloader

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Phase 2 token guard: Compose colour literals live in `core/designsystem` only.
 * Feature code reads semantic tokens; a raw `Color(0x...)` outside the token
 * files is a regression even when the rendered value happens to match. This
 * keeps Light and AMOLED parity in one place instead of per-screen hex codes.
 */
class NovaTokenAuditTest {

    @Test
    fun compose_colour_literals_live_only_in_the_design_system() {
        val root = sequenceOf(File("src/main/java"), File("app/src/main/java"))
            .firstOrNull { it.isDirectory }
            ?: error("Kotlin source root not found")
        val literal = Regex("""Color\(0x[0-9A-Fa-f]{6,8}\)""")
        val offenders = mutableListOf<String>()

        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filterNot { it.invariantSeparatorsPath.contains("/core/designsystem/") }
            .forEach { file ->
                val text = file.readText()
                literal.findAll(text).forEach { match ->
                    val line = text.substring(0, match.range.first).count { it == '\n' } + 1
                    offenders += "${file.path}:$line: ${match.value}"
                }
            }

        assertTrue(
            "Raw Compose colours outside core/designsystem:\n" +
                offenders.joinToString(separator = "\n"),
            offenders.isEmpty()
        )
    }
}
