package com.mikael.autonomousai

import java.io.File
import java.io.IOException

/** Selects a writable HOME for native dependencies that call dirs::home_dir(). */
internal object NativeHomeDirectory {
    /**
     * Preserve HOME only when it is already a writable directory within this app's
     * private data directory. Otherwise choose filesDir, never an arbitrary external
     * HOME that could redirect Cache::default() writes outside app-private storage.
     */
    fun select(existingHome: String?, filesDir: File, appDataDir: File): File {
        val privateRoot = appDataDir.canonicalFile
        val fallback = filesDir.canonicalFile
        require(fallback.isWithin(privateRoot)) {
            "A pasta HOME de fallback precisa estar dentro dos dados privados do app."
        }
        ensureWritableDirectory(fallback)

        val candidate = existingHome
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { File(it).canonicalFile }.getOrNull() }
            ?.takeIf { it.isWithin(privateRoot) && it.isDirectory && isWritableDirectory(it) }

        return candidate ?: fallback
    }

    private fun File.isWithin(parent: File): Boolean =
        toPath().normalize().startsWith(parent.toPath().normalize())

    private fun ensureWritableDirectory(directory: File) {
        if (!directory.exists() && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("Não foi possível criar HOME privado: ${directory.absolutePath}")
        }
        if (!directory.isDirectory || !isWritableDirectory(directory)) {
            throw IOException("HOME privado indisponível para escrita: ${directory.absolutePath}")
        }
    }

    private fun isWritableDirectory(directory: File): Boolean {
        if (!directory.isDirectory) return false
        val probe = try {
            File.createTempFile(".home-write-check-", ".tmp", directory)
        } catch (_: IOException) {
            return false
        } catch (_: SecurityException) {
            return false
        }
        return probe.delete()
    }
}
