package com.nikhil.documents

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class FileRepository(private val context: Context) {

    private val tag = "FileRepository"

    data class ScanResult(
        val folders: List<File>,
        val folderCounts: Map<String, Int>
    )

    suspend fun scanForPdfFolders(): ScanResult = withContext(Dispatchers.IO) {
        val folders = mutableSetOf<File>()
        val folderFiles = mutableMapOf<String, MutableSet<String>>()

        val commonPaths = arrayOf(
            "${Environment.getExternalStorageDirectory()}/WhatsApp/Media/WhatsApp Documents/Sent",
            "${Environment.getExternalStorageDirectory()}/WhatsApp/Media/WhatsApp Documents/Private",
            "${Environment.getExternalStorageDirectory()}/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/Sent",
            "${Environment.getExternalStorageDirectory()}/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/Private"
        )

        for (path in commonPaths) {
            val dir = File(path)
            if (dir.exists() && dir.isDirectory) {
                val pdfs = dir.listFiles { _, name -> name.lowercase().endsWith(".pdf") }
                if (!pdfs.isNullOrEmpty()) {
                    folders.add(dir)
                    val set = folderFiles.getOrPut(dir.absolutePath) { mutableSetOf() }
                    pdfs.forEach { set.add(it.absolutePath) }
                }
            }
        }

        val projection = arrayOf(
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE
        )

        val selection = "${MediaStore.Files.FileColumns.MIME_TYPE} = ? OR " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ? OR " +
                "${MediaStore.Files.FileColumns.DATA} LIKE ? OR " +
                "${MediaStore.Files.FileColumns.DATA} LIKE ?"

        val selectionArgs = arrayOf(
            "application/pdf",
            "%.pdf",
            "%Sent%",
            "%Private%"
        )
        val sortOrder = "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"

        try {
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val dataIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA)
                val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)

                Log.d(tag, "MediaStore query returned ${cursor.count} results")

                while (cursor.moveToNext()) {
                    val path = cursor.getString(dataIndex) ?: continue
                    val name = cursor.getString(nameIndex) ?: ""

                    if (!name.lowercase().endsWith(".pdf") && !path.lowercase().endsWith(".pdf")) {
                        continue
                    }

                    val file = File(path)
                    val parent = file.parentFile

                    if (parent != null && parent.exists()) {
                        val parentPath = parent.absolutePath

                        val isInternalAndroid = (parentPath.contains("/Android/data", ignoreCase = true) ||
                                parentPath.contains("/Android/obb", ignoreCase = true)) &&
                                !parentPath.contains("com.whatsapp", ignoreCase = true)

                        val isWhitelisted = parentPath.contains("Sent", ignoreCase = true) ||
                                parentPath.contains("Private", ignoreCase = true) ||
                                parentPath.contains("WhatsApp", ignoreCase = true) ||
                                parentPath.contains("com.whatsapp", ignoreCase = true) ||
                                parentPath.contains("Download", ignoreCase = true) ||
                                parentPath.contains("Documents", ignoreCase = true)

                        if (!isInternalAndroid || isWhitelisted) {
                            if (folders.add(parent)) {
                                Log.d(tag, "Successfully added folder: $parentPath (triggered by $name)")
                            }
                            val set = folderFiles.getOrPut(parentPath) { mutableSetOf() }
                            set.add(file.absolutePath)
                        } else {
                            Log.v(tag, "Skipping system folder: $parentPath")
                        }
                    }
                }
            } ?: Log.e(tag, "MediaStore query returned null cursor")
        } catch (e: Exception) {
            Log.e(tag, "Error querying MediaStore", e)
        }

        ScanResult(
            folders = folders.toList(),
            folderCounts = folderFiles.mapValues { it.value.size }
        )
    }

    suspend fun renameFile(file: File, newNameInput: String): Boolean = withContext(Dispatchers.IO) {
        val finalName = FileUtils.sanitizeRename(file, newNameInput)
        val newFile = File(file.parent, finalName)
        file.renameTo(newFile)
    }

    suspend fun moveFile(file: File, targetFolder: File): Boolean = withContext(Dispatchers.IO) {
        if (!targetFolder.exists() || !targetFolder.isDirectory) return@withContext false
        val newFile = File(targetFolder, file.name)
        file.renameTo(newFile)
    }

    suspend fun createNewFolder(name: String): File? = withContext(Dispatchers.IO) {
        val documentsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val folder = File(documentsDir, name)
        if (!folder.exists()) {
            if (folder.mkdirs()) {
                folder
            } else null
        } else if (folder.isDirectory) {
            folder
        } else null
    }

    suspend fun deleteFile(file: File): Boolean = withContext(Dispatchers.IO) {
        if (file.isDirectory) {
            file.deleteRecursively()
        } else {
            file.delete()
        }
    }

    suspend fun getFoldersWithPdfs(): List<File> = withContext(Dispatchers.IO) {
        val folders = mutableSetOf<File>()
        val documentsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

        listOfNotNull(documentsDir, downloadDir).forEach { dir ->
            if (dir.exists() && dir.isDirectory) {
                folders.add(dir)
                dir.listFiles { f -> f.isDirectory }?.forEach { subDir ->
                    folders.add(subDir)
                }
            }
        }

        val commonPaths = arrayOf(
            "${Environment.getExternalStorageDirectory()}/WhatsApp/Media/WhatsApp Documents",
            "${Environment.getExternalStorageDirectory()}/WhatsApp/Media/WhatsApp Documents/Sent",
            "${Environment.getExternalStorageDirectory()}/WhatsApp/Media/WhatsApp Documents/Private",
            "${Environment.getExternalStorageDirectory()}/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents",
            "${Environment.getExternalStorageDirectory()}/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/Sent",
            "${Environment.getExternalStorageDirectory()}/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/Private"
        )

        for (path in commonPaths) {
            val dir = File(path)
            if (dir.exists() && dir.isDirectory) {
                folders.add(dir)
            }
        }

        folders.sortedBy { it.name.lowercase() }
    }
}
