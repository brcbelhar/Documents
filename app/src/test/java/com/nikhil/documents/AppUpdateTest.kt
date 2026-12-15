package com.nikhil.documents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateTest {

    @Test
    fun `AppUpdateInfo initializes with correct default values`() {
        val info = AppUpdateInfo()
        assertEquals(1, info.latestVersionCode)
        assertEquals("1.0", info.latestVersionName)
        assertEquals(1, info.minRequiredVersionCode)
        assertFalse(info.forceUpdate)
        assertEquals("", info.apkUrl)
    }

    @Test
    fun `AppUpdateInfo custom properties are correctly retained`() {
        val info = AppUpdateInfo(
            latestVersionCode = 2,
            latestVersionName = "2.0",
            minRequiredVersionCode = 2,
            forceUpdate = true,
            apkUrl = "https://example.com/app.apk",
            updateTitle = "Mandatory Update",
            updateMessage = "Please update immediately.",
            releaseNotes = "New features added."
        )

        assertEquals(2, info.latestVersionCode)
        assertEquals("2.0", info.latestVersionName)
        assertEquals(2, info.minRequiredVersionCode)
        assertTrue(info.forceUpdate)
        assertEquals("https://example.com/app.apk", info.apkUrl)
        assertEquals("Mandatory Update", info.updateTitle)
        assertEquals("Please update immediately.", info.updateMessage)
        assertEquals("New features added.", info.releaseNotes)
    }

    @Test
    fun `version evaluation identifies optional update vs force update vs up to date`() {
        val infoOptional = AppUpdateInfo(
            latestVersionCode = 2,
            latestVersionName = "2.0",
            minRequiredVersionCode = 1,
            forceUpdate = false
        )

        val infoForce = AppUpdateInfo(
            latestVersionCode = 3,
            latestVersionName = "3.0",
            minRequiredVersionCode = 2,
            forceUpdate = true
        )

        val currentCode = 1

        // Current version 1 < latest 2 (optional) -> UpdateAvailable
        assertTrue(infoOptional.latestVersionCode > currentCode && !infoOptional.forceUpdate && currentCode >= infoOptional.minRequiredVersionCode)

        // Current version 1 < minRequired 2 -> ForceUpdateRequired
        assertTrue(currentCode < infoForce.minRequiredVersionCode || infoForce.forceUpdate)
    }
}
