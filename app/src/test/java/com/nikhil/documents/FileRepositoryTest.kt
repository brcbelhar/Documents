package com.nikhil.documents

import android.content.Context
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var repository: FileRepository

    @Before
    fun setup() {
        val mockContext = mockk<Context>(relaxed = true)
        repository = FileRepository(mockContext)
    }

    @Test
    fun `renameFile renames file with sanitized extension`() = runBlocking {
        val originalFile = tempFolder.newFile("sample.pdf")
        assertTrue(originalFile.exists())

        val success = repository.renameFile(originalFile, "renamed_sample")
        assertTrue(success)

        val renamedFile = File(originalFile.parent, "renamed_sample.pdf")
        assertTrue(renamedFile.exists())
        assertFalse(originalFile.exists())
    }

    @Test
    fun `moveFile moves file to target folder successfully`() = runBlocking {
        val fileToMove = tempFolder.newFile("move_me.pdf")
        val targetDir = tempFolder.newFolder("TargetDirectory")

        val success = repository.moveFile(fileToMove, targetDir)
        assertTrue(success)

        val movedFile = File(targetDir, "move_me.pdf")
        assertTrue(movedFile.exists())
        assertFalse(fileToMove.exists())
    }

    @Test
    fun `deleteFile deletes single file`() = runBlocking {
        val fileToDelete = tempFolder.newFile("delete_me.pdf")
        assertTrue(fileToDelete.exists())

        val success = repository.deleteFile(fileToDelete)
        assertTrue(success)
        assertFalse(fileToDelete.exists())
    }

    @Test
    fun `deleteFile recursively deletes directory`() = runBlocking {
        val dirToDelete = tempFolder.newFolder("FolderToDelete")
        File(dirToDelete, "child.pdf").createNewFile()
        assertTrue(dirToDelete.exists())

        val success = repository.deleteFile(dirToDelete)
        assertTrue(success)
        assertFalse(dirToDelete.exists())
    }
}
