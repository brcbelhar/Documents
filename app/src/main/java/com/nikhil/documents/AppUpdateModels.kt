package com.nikhil.documents

data class AppUpdateInfo(
    val latestVersionCode: Int = 1,
    val latestVersionName: String = "1.0",
    val minRequiredVersionCode: Int = 1,
    val forceUpdate: Boolean = false,
    val apkUrl: String = "",
    val updateTitle: String = "App Update Available",
    val updateMessage: String = "A new version of Documents app is available. Please update to continue using the latest features.",
    val releaseNotes: String = ""
)

sealed interface AppUpdateStatus {
    object Idle : AppUpdateStatus
    object Checking : AppUpdateStatus
    object UpToDate : AppUpdateStatus
    data class UpdateAvailable(val info: AppUpdateInfo) : AppUpdateStatus
    data class ForceUpdateRequired(val info: AppUpdateInfo) : AppUpdateStatus
    data class Error(val message: String) : AppUpdateStatus
}
