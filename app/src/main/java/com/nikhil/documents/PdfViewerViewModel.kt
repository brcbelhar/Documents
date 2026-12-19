package com.nikhil.documents

import android.app.Application
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PdfViewerViewModel(application: Application) : AndroidViewModel(application) {

    private val preferenceManager = PreferenceManager(application)
    private val fileRepository = FileRepository(application)
    private val _uiState = MutableStateFlow<PdfViewerUiState>(PdfViewerUiState.Idle)
    val uiState: StateFlow<PdfViewerUiState> = _uiState

    // Map to keep track of total pages for each file URI string
    private val fileTotalPages = mutableMapOf<String, Int>()

    fun setFiles(files: List<Uri>, initialIndex: Int) {
        val safeIndex = if (initialIndex in files.indices) initialIndex else 0
        val initialUriKey = files.getOrNull(safeIndex)?.toString()
        val initialTotalPages = initialUriKey?.let { fileTotalPages[it] } ?: 0

        _uiState.value = PdfViewerUiState.Success(
            files = files,
            currentFileIndex = safeIndex,
            currentPageIndex = 0,
            totalPages = initialTotalPages
        )
        if (safeIndex < files.size) {
            markPdfAsOpened(files[safeIndex])
        }
    }

    fun onPageChanged(fileIndex: Int, pageIndex: Int, totalPages: Int) {
        val currentState = _uiState.value
        if (currentState is PdfViewerUiState.Success) {
            if (fileIndex in currentState.files.indices) {
                val uriKey = currentState.files[fileIndex].toString()
                if (totalPages > 0) {
                    fileTotalPages[uriKey] = totalPages
                }
                if (currentState.currentFileIndex == fileIndex) {
                    val knownTotal = if (totalPages > 0) totalPages else (fileTotalPages[uriKey] ?: currentState.totalPages)
                    _uiState.value = currentState.copy(
                        currentPageIndex = pageIndex,
                        totalPages = knownTotal
                    )
                }
            }
        }
    }

    fun onFileChanged(fileIndex: Int) {
        val currentState = _uiState.value
        if (currentState is PdfViewerUiState.Success) {
            if (fileIndex in currentState.files.indices) {
                val uriKey = currentState.files[fileIndex].toString()
                val totalPages = fileTotalPages[uriKey] ?: 0
                _uiState.value = currentState.copy(
                    currentFileIndex = fileIndex,
                    currentPageIndex = 0,
                    totalPages = totalPages
                )
                markPdfAsOpened(currentState.files[fileIndex])
            }
        }
    }

    private fun markPdfAsOpened(uri: Uri) {
        if (uri.scheme == "file") {
            uri.path?.let { path ->
                preferenceManager.saveLastOpenedPdf(path)
            }
        }
    }

    fun deleteCurrentFile(onComplete: (Boolean, Int) -> Unit) {
        val currentState = _uiState.value
        if (currentState is PdfViewerUiState.Success) {
            val uri = currentState.files[currentState.currentFileIndex]
            if (uri.scheme == "file") {
                uri.path?.let { path ->
                    viewModelScope.launch {
                        val success = fileRepository.deleteFile(File(path))
                        if (success) {
                            fileTotalPages.remove(uri.toString())
                            val newFiles = currentState.files.toMutableList()
                            val removedIndex = currentState.currentFileIndex
                            newFiles.removeAt(removedIndex)
                            
                            val nextIndex = if (newFiles.isEmpty()) {
                                -1
                            } else if (removedIndex < newFiles.size) {
                                removedIndex
                            } else {
                                newFiles.size - 1
                            }

                            val nextTotalPages = if (nextIndex != -1 && nextIndex < newFiles.size) {
                                fileTotalPages[newFiles[nextIndex].toString()] ?: 0
                            } else 0
                            
                            _uiState.value = currentState.copy(
                                files = newFiles,
                                currentFileIndex = if (nextIndex != -1) nextIndex else 0,
                                currentPageIndex = 0,
                                totalPages = nextTotalPages
                            )
                            onComplete(true, nextIndex)
                        } else {
                            onComplete(false, -1)
                        }
                    }
                }
            } else {
                onComplete(false, -1)
            }
        } else {
            onComplete(false, -1)
        }
    }

    fun renameCurrentFile(newName: String, onComplete: (Boolean, File?) -> Unit) {
        val currentState = _uiState.value
        if (currentState is PdfViewerUiState.Success) {
            val uri = currentState.files[currentState.currentFileIndex]
            if (uri.scheme == "file") {
                uri.path?.let { path ->
                    val file = File(path)
                    viewModelScope.launch {
                        val finalName = FileUtils.sanitizeRename(file, newName)
                        val renamedFile = File(file.parent, finalName)
                        val success = fileRepository.renameFile(file, newName)
                        if (success) {
                            val oldUriKey = uri.toString()
                            val newUri = Uri.fromFile(renamedFile)
                            val newUriKey = newUri.toString()

                            fileTotalPages.remove(oldUriKey)?.let { pages ->
                                fileTotalPages[newUriKey] = pages
                            }

                            val newFiles = currentState.files.toMutableList()
                            newFiles[currentState.currentFileIndex] = newUri
                            _uiState.value = currentState.copy(files = newFiles)
                            markPdfAsOpened(newUri)
                        }
                        onComplete(success, if (success) renamedFile else null)
                    }
                }
            } else {
                onComplete(false, null)
            }
        } else {
            onComplete(false, null)
        }
    }

    fun moveCurrentFile(targetFolder: File, onComplete: (Boolean) -> Unit) {
        val currentState = _uiState.value
        if (currentState is PdfViewerUiState.Success) {
            val uri = currentState.files[currentState.currentFileIndex]
            if (uri.scheme == "file") {
                uri.path?.let { path ->
                    val file = File(path)
                    viewModelScope.launch {
                        val success = fileRepository.moveFile(file, targetFolder)
                        onComplete(success)
                    }
                }
            } else {
                onComplete(false)
            }
        } else {
            onComplete(false)
        }
    }

    fun createNewFolder(name: String, onComplete: (File?) -> Unit) {
        viewModelScope.launch {
            val newFolder = fileRepository.createNewFolder(name)
            onComplete(newFolder)
        }
    }

    suspend fun getFoldersWithPdfs(): List<File> {
        return fileRepository.getFoldersWithPdfs()
    }

    suspend fun savePdfToPublicDocuments(uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        try {
            val context = getApplication<Application>()
            val documentsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            if (!documentsDir.exists()) {
                documentsDir.mkdirs()
            }

            var fileName = "Document_${System.currentTimeMillis()}.pdf"
            if (uri.scheme == "content") {
                try {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (nameIndex != -1) {
                                val name = cursor.getString(nameIndex)
                                if (!name.isNullOrBlank()) {
                                    fileName = name
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    // Fall back to default filename
                }
            } else if (uri.scheme == "file") {
                uri.path?.let { p ->
                    val f = File(p)
                    if (f.name.isNotBlank()) fileName = f.name
                }
            }

            if (!fileName.lowercase().endsWith(".pdf")) {
                fileName = "$fileName.pdf"
            }

            var targetFile = File(documentsDir, fileName)
            var count = 1
            val nameWithoutExt = if (fileName.contains(".")) fileName.substringBeforeLast(".") else fileName
            val ext = if (fileName.contains(".")) fileName.substringAfterLast(".") else "pdf"
            while (targetFile.exists()) {
                targetFile = File(documentsDir, "$nameWithoutExt ($count).$ext")
                count++
            }

            context.contentResolver.openInputStream(uri)?.use { input ->
                targetFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext Result.failure(Exception("Cannot open stream for PDF"))

            Result.success(targetFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

sealed class PdfViewerUiState {
    object Idle : PdfViewerUiState()
    data class Success(
        val files: List<Uri>,
        val currentFileIndex: Int,
        val currentPageIndex: Int,
        val totalPages: Int
    ) : PdfViewerUiState()
    data class Error(val message: String) : PdfViewerUiState()
}
