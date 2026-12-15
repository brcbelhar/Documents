package com.nikhil.documents

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class FileUtilsTest {

    @Test
    fun `sanitizeRename keeps directory name without adding extension`() {
        val virtualDir = object : File("/path/to/WhatsApp Documents") {
            override fun isDirectory(): Boolean = true
        }

        val result = FileUtils.sanitizeRename(virtualDir, "My Documents")
        assertEquals("My Documents", result)
    }

    @Test
    fun `sanitizeRename appends pdf extension when user enters name without extension`() {
        val file = File("/path/to/document.pdf")
        val result = FileUtils.sanitizeRename(file, "new_document")
        assertEquals("new_document.pdf", result)
    }

    @Test
    fun `sanitizeRename prevents double pdf extension when user enters pdf extension`() {
        val file = File("/path/to/document.pdf")
        val result = FileUtils.sanitizeRename(file, "new_document.pdf")
        assertEquals("new_document.pdf", result)
    }

    @Test
    fun `sanitizeRename handles uppercase extension input without duplicate`() {
        val file = File("/path/to/document.PDF")
        val result = FileUtils.sanitizeRename(file, "new_document.pdf")
        assertEquals("new_document.pdf", result)
    }

    @Test
    fun `sanitizeRename returns original name when input is empty or whitespace`() {
        val file = File("/path/to/document.pdf")
        val result = FileUtils.sanitizeRename(file, "   ")
        assertEquals("document.pdf", result)
    }
}
