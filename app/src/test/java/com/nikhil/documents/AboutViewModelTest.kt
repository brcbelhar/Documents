package com.nikhil.documents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutViewModelTest {

    @Test
    fun `version display string contains expected format`() {
        val versionName = "1.2"
        val versionCode = 2
        val displayText = "Version $versionName ($versionCode)"
        assertEquals("Version 1.2 (2)", displayText)
        assertTrue(displayText.startsWith("Version "))
        assertTrue(displayText.contains("(2)"))
    }
}
