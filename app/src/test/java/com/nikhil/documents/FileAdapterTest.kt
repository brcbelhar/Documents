package com.nikhil.documents

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FileAdapterTest {

    private val diffCallback = FileAdapter.FileDiffCallback()

    @Test
    fun `areItemsTheSame returns true for same path`() {
        val file1 = File("/path/to/pdf.pdf")
        val file2 = File("/path/to/pdf.pdf")
        
        assertTrue(diffCallback.areItemsTheSame(file1, file2))
    }

    @Test
    fun `areItemsTheSame returns false for different path`() {
        val file1 = File("/path/to/pdf1.pdf")
        val file2 = File("/path/to/pdf2.pdf")
        
        assertFalse(diffCallback.areItemsTheSame(file1, file2))
    }

    @Test
    fun `areContentsTheSame returns true for same properties`() {
        // Mocking files is tricky with actual File objects, 
        // but we can test the logic based on what we implemented
        val file1 = File("/path/to/pdf.pdf")
        val file2 = File("/path/to/pdf.pdf")
        
        // Even if they are the same path, they might have same contents
        assertTrue(diffCallback.areContentsTheSame(file1, file2))
    }
}
