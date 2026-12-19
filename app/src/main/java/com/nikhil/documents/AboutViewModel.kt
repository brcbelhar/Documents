package com.nikhil.documents

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class AboutViewModel(application: Application) : AndroidViewModel(application) {

    private val _appUpdateStatus = MutableStateFlow<AppUpdateStatus>(AppUpdateStatus.Idle)
    val appUpdateStatus: StateFlow<AppUpdateStatus> = _appUpdateStatus.asStateFlow()

    private val _downloadProgress = MutableStateFlow(0)
    val downloadProgress: StateFlow<Int> = _downloadProgress.asStateFlow()

    private val _isDownloading = MutableStateFlow(false)
    val isDownloading: StateFlow<Boolean> = _isDownloading.asStateFlow()

    private val _downloadError = MutableStateFlow<String?>(null)
    val downloadError: StateFlow<String?> = _downloadError.asStateFlow()

    fun getInstalledVersionCode(): Int {
        return try {
            val pInfo = getApplication<Application>().packageManager.getPackageInfo(
                getApplication<Application>().packageName, 0
            )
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
            val pInfo = getApplication<Application>().packageManager.getPackageInfo(
                getApplication<Application>().packageName, 0
            )
            pInfo.versionName ?: "1.0"
        } catch (e: Exception) {
            "1.0"
        }
    }

    fun getVersionDisplayText(): String {
        return "Version ${getInstalledVersionName()} (${getInstalledVersionCode()})"
    }

    fun checkForUpdates() {
        viewModelScope.launch {
            _appUpdateStatus.value = AppUpdateStatus.Checking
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
