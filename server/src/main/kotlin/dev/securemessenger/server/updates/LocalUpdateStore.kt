package dev.securemessenger.server.updates

import java.nio.file.Files
import java.nio.file.Path

class LocalUpdateStore(private val root: Path) {
    fun manifest(variant: String): Path? = path(variant, "json")?.takeIf { Files.isRegularFile(it) && Files.size(it) <= 16 * 1024 }

    fun apk(variant: String): Path? = path(variant, "apk")?.takeIf { Files.isRegularFile(it) }

    private fun path(variant: String, extension: String): Path? {
        if (variant !in setOf("a", "b", "testa", "testb")) return null
        return root.resolve("$variant.$extension").normalize().takeIf { it.parent == root }
    }
}
