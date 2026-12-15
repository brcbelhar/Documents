package com.nikhil.documents

import java.io.File

object FileUtils {
    /**
     * Returns a clean destination filename when renaming a file or directory.
     * Prevents duplicate extensions like 'doc.pdf.pdf' when renaming files.
     */
    fun sanitizeRename(originalFile: File, newNameInput: String): String {
        val trimmed = newNameInput.trim()
        if (trimmed.isEmpty()) return originalFile.name

        if (originalFile.isDirectory) {
            return trimmed
        }

        val ext = originalFile.extension
        if (ext.isEmpty()) {
            return trimmed
        }

        return if (trimmed.endsWith(".$ext", ignoreCase = true)) {
            trimmed
        } else {
            "$trimmed.$ext"
        }
    }
}
