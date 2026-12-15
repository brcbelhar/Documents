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
import org.json.JSONObject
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
                fetchUpdateInfo()
            }
            _appUpdateStatus.value = status
        }
    }

    private fun fetchUpdateInfo(): AppUpdateStatus {
        val urls = listOf(
            "https://raw.githubusercontent.com/brcbelhar/Documents/main/update/version.json",
            "https://raw.githubusercontent.com/brcbelhar/Documents/master/update/version.json"
        )

        var jsonString: String? = null
        var lastException: Exception? = null

        for (urlString in urls) {
            try {
                val url = URL(urlString)
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 15000
                conn.instanceFollowRedirects = true

                if (conn.responseCode in 200..299) {
                    jsonString = conn.inputStream.bufferedReader().use { it.readText() }
                    conn.disconnect()
                    break
                } else {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                lastException = e
            }
        }

        if (jsonString.isNullOrBlank()) {
            return AppUpdateStatus.Error(lastException?.message ?: "Unable to fetch update information")
        }

        return try {
            val json = JSONObject(jsonString)
            val latestVersionCode = when {
                json.has("latest_version_code") -> json.getInt("latest_version_code")
                json.has("versionCode") -> json.getInt("versionCode")
                else -> 1
            }
            val latestVersionName = when {
                json.has("latest_version_name") -> json.getString("latest_version_name")
                json.has("versionName") -> json.getString("versionName")
                else -> "1.0"
            }
            val minVersionCode = when {
                json.has("min_version_code") -> json.getInt("min_version_code")
                json.has("minVersionCode") -> json.getInt("minVersionCode")
                else -> 1
            }
            val forceUpdate = when {
                json.has("force_update") -> json.getBoolean("force_update")
                json.has("forceUpdate") -> json.getBoolean("forceUpdate")
                else -> false
            }
            val apkUrl = when {
                json.has("apk_url") -> json.getString("apk_url")
                json.has("downloadUrl") -> json.getString("downloadUrl")
                else -> ""
            }
            val updateTitle = json.optString("update_title", "App Update Available")
            val updateMessage = json.optString(
                "update_message",
                "A new update (v$latestVersionName) for Documents App is available."
            )
            val releaseNotes = when {
                json.has("release_notes") -> json.getString("release_notes")
                json.has("releaseNotes") -> json.getString("releaseNotes")
                else -> ""
            }

            val info = AppUpdateInfo(
                latestVersionCode = latestVersionCode,
                latestVersionName = latestVersionName,
                minRequiredVersionCode = minVersionCode,
                forceUpdate = forceUpdate,
                apkUrl = apkUrl,
                updateTitle = updateTitle,
                updateMessage = updateMessage,
                releaseNotes = releaseNotes
            )

            val currentCode = getInstalledVersionCode()
            if (currentCode < minVersionCode || (currentCode < latestVersionCode && forceUpdate)) {
                AppUpdateStatus.ForceUpdateRequired(info)
            } else if (currentCode < latestVersionCode) {
                AppUpdateStatus.UpdateAvailable(info)
            } else {
                AppUpdateStatus.UpToDate
            }
        } catch (e: Exception) {
            AppUpdateStatus.Error("Failed to parse update info: ${e.message}")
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
