package com.nikhil.documents

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class PreferenceManagerTest {

    private val context = mockk<Context>()
    private val sharedPreferences = mockk<SharedPreferences>()
    private val editor = mockk<SharedPreferences.Editor>()
    private lateinit var preferenceManager: PreferenceManager

    @Before
    fun setup() {
        every { context.getSharedPreferences("doc_prefs", Context.MODE_PRIVATE) } returns sharedPreferences
        every { sharedPreferences.edit() } returns editor
        every { editor.putString(any(), any()) } returns editor
        every { editor.apply() } returns Unit

        preferenceManager = PreferenceManager(context)
    }

    @Test
    fun `saveLastOpenedPdf saves path to shared preferences`() {
        val testPath = "/path/to/document.pdf"
        preferenceManager.saveLastOpenedPdf(testPath)

        verify { editor.putString("last_opened_pdf", testPath) }
        verify { editor.apply() }
    }

    @Test
    fun `getLastOpenedPdf retrieves path from shared preferences`() {
        val testPath = "/path/to/document.pdf"
        every { sharedPreferences.getString("last_opened_pdf", null) } returns testPath

        val result = preferenceManager.getLastOpenedPdf()
        assertEquals(testPath, result)
    }
}
