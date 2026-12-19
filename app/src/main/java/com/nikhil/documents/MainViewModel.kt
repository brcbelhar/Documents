package com.nikhil.documents

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val tag = "MainViewModel"
    private val preferenceManager = PreferenceManager(application)
    private val fileRepository = FileRepository(application)
    private val _uiState = MutableStateFlow<MainUiState>(MainUiState.Loading)
    val uiState: StateFlow<MainUiState> = _uiState

    private val _appUpdateStatus = MutableStateFlow<AppUpdateStatus>(AppUpdateStatus.Idle)
    val appUpdateStatus: StateFlow<AppUpdateStatus> = _appUpdateStatus.asStateFlow()

    private val _downloadProgress = MutableStateFlow(0)
    val downloadProgress: StateFlow<Int> = _downloadProgress.asStateFlow()

    private val _isDownloading = MutableStateFlow(false)
    val isDownloading: StateFlow<Boolean> = _isDownloading.asStateFlow()

    private val _downloadError = MutableStateFlow<String?>(null)
    val downloadError: StateFlow<String?> = _downloadError.asStateFlow()

    private var currentDirectory: File? = null
    var foldersWithPdfs: List<File> = emptyList()
        private set
    
    private var folderCounts: Map<String, Int> = emptyMap()

    private var currentSortOrder = SortOrder.NAME
    val sortOrder: SortOrder get() = currentSortOrder

    private var lastOpenedPdfPath: String? = preferenceManager.getLastOpenedPdf()

    fun startInitialScan() {
        viewModelScope.launch {
            _uiState.value = MainUiState.Loading
            val scanResult = fileRepository.scanForPdfFolders()
            Log.d(tag, "Found ${scanResult.folders.size} folders with PDFs")
            foldersWithPdfs = scanResult.folders
            folderCounts = scanResult.folderCounts
            currentDirectory = null
            showFolderList()
        }
    }

    private fun showFolderList() {
        _uiState.value = MainUiState.Success(
            pathLabel = "Folders containing PDFs",
            files = foldersWithPdfs.sortedBy { it.name.lowercase() },
            isAtRoot = true,
            highlightedPath = lastOpenedPdfPath?.let { File(it).parentFile?.absolutePath },
            folderCounts = folderCounts
        )
    }

    fun onFileClicked(file: File) {
        if (file.isDirectory) {
            currentDirectory = file
            viewModelScope.launch {
                loadFiles()
            }
        }
    }

    private suspend fun loadFiles() {
        val dir = currentDirectory
        if (dir == null) {
            showFolderList()
            return
        }

        val (sortedFiles, isRoot) = withContext(Dispatchers.IO) {
            val allFiles = dir.listFiles()?.toList() ?: emptyList()
            val filteredFiles = allFiles.filter { !it.isDirectory && it.extension.lowercase() == "pdf" }
            sortFiles(filteredFiles) to false
        }

        _uiState.value = MainUiState.Success(
            pathLabel = dir.absolutePath,
            files = sortedFiles,
            isAtRoot = isRoot,
            highlightedPath = lastOpenedPdfPath
        )
    }

    fun setSortOrder(order: SortOrder) {
        currentSortOrder = order
        if (currentDirectory != null) {
            viewModelScope.launch {
                loadFiles()
            }
        }
    }

    fun getSortedFolders(): List<File> {
        return foldersWithPdfs.sortedBy { it.name.lowercase() }
    }

    private fun sortFiles(files: List<File>): List<File> {
        return when (currentSortOrder) {
            SortOrder.NAME -> files.sortedBy { it.name.lowercase() }
            SortOrder.DATE -> files.sortedByDescending { it.lastModified() }
        }
    }

    fun onBackPressed(): Boolean {
        return if (currentDirectory != null) {
            currentDirectory = null
            showFolderList()
            true
        } else {
            false
        }
    }

    fun renameFile(file: File, newName: String) {
        viewModelScope.launch {
            val success = fileRepository.renameFile(file, newName)
            if (success) {
                refreshData()
            }
        }
    }

    fun moveFile(file: File, targetFolder: File) {
        viewModelScope.launch {
            val success = fileRepository.moveFile(file, targetFolder)
            if (success) {
                refreshData()
            }
        }
    }

    fun createNewFolder(name: String, onComplete: (File?) -> Unit) {
        viewModelScope.launch {
            val newFolder = fileRepository.createNewFolder(name)
            if (newFolder != null) {
                refreshData()
            }
            onComplete(newFolder)
        }
    }

    fun deleteFile(file: File) {
        viewModelScope.launch {
            val success = fileRepository.deleteFile(file)
            if (success) {
                refreshData()
            }
        }
    }

    fun refreshData() {
        viewModelScope.launch {
            lastOpenedPdfPath = preferenceManager.getLastOpenedPdf()
            val scanResult = fileRepository.scanForPdfFolders()
            foldersWithPdfs = scanResult.folders
            folderCounts = scanResult.folderCounts

            if (currentDirectory == null) {
                showFolderList()
            } else {
                if (!currentDirectory!!.exists()) {
                    currentDirectory = null
                    showFolderList()
                } else {
                    loadFiles()
                }
            }
        }
    }
    fun markPdfAsOpened(file: File) {
        if (!file.isDirectory && file.extension.lowercase() == "pdf") {
            lastOpenedPdfPath = file.absolutePath
            preferenceManager.saveLastOpenedPdf(file.absolutePath)
            updateHighlightInState()
        }
    }

    fun syncHighlightWithPreferences() {
        val latestPath = preferenceManager.getLastOpenedPdf()
        if (latestPath != lastOpenedPdfPath) {
            lastOpenedPdfPath = latestPath
            updateHighlightInState()
        }
    }

    private fun updateHighlightInState() {
        val currentState = _uiState.value
        if (currentState is MainUiState.Success) {
            val newHighlightedPath = if (currentState.isAtRoot) {
                lastOpenedPdfPath?.let { File(it).parentFile?.absolutePath }
            } else {
                lastOpenedPdfPath
            }
            
            if (currentState.highlightedPath != newHighlightedPath) {
                _uiState.value = currentState.copy(highlightedPath = newHighlightedPath)
            }
        }
    }

    fun getInstalledVersionCode(): Int {
        return try {
            val pInfo = getApplication<Application>().packageManager.getPackageInfo(getApplication<Application>().packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode
            }
        } catch (e: Exception) {
            1
        }
    }

    fun getInstalledVersionName(): String {
        return try {
            val pInfo = getApplication<Application>().packageManager.getPackageInfo(getApplication<Application>().packageName, 0)
            pInfo.versionName ?: "1.0"
        } catch (e: Exception) {
            "1.0"
        }
    }

    fun checkForUpdates(isManualCheck: Boolean = false) {
        viewModelScope.launch {
            if (isManualCheck) {
                _appUpdateStatus.value = AppUpdateStatus.Checking
            }
            val status = withContext(Dispatchers.IO) {
                AppUpdateFetcher.fetchUpdateInfo(getInstalledVersionCode())
            }
            _appUpdateStatus.value = status
        }
    }

    fun startApkDownload(context: Context, apkUrl: String) {
        viewModelScope.launch {
            _isDownloading.value = true
            _downloadProgress.value = 0
            _downloadError.value = null

            val result = AppUpdateDownloader.downloadAndInstallApk(context, apkUrl) { progress ->
                _downloadProgress.value = progress
            }

            _isDownloading.value = false
            if (result.isFailure) {
                _downloadError.value = result.exceptionOrNull()?.message ?: "Download failed"
            }
        }
    }

    fun dismissOptionalUpdate() {
        _appUpdateStatus.value = AppUpdateStatus.Idle
    }
}

enum class SortOrder {
    NAME, DATE
}

sealed class MainUiState {
    object Loading : MainUiState()
    data class Success(
        val pathLabel: String,
        val files: List<File>,
        val isAtRoot: Boolean,
        val highlightedPath: String? = null,
        val folderCounts: Map<String, Int> = emptyMap()
    ) : MainUiState()
}
