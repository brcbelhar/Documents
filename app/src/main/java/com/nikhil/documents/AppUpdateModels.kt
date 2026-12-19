package com.nikhil.documents

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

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

object AppUpdateFetcher {

    fun fetchUpdateInfo(installedVersionCode: Int): AppUpdateStatus {
        val gitHubStatus = fetchFromGitHubReleases(installedVersionCode)
        if (gitHubStatus is AppUpdateStatus.UpdateAvailable ||
            gitHubStatus is AppUpdateStatus.ForceUpdateRequired ||
            gitHubStatus is AppUpdateStatus.UpToDate
        ) {
            return gitHubStatus
        }

        return fetchFromVersionJson(installedVersionCode)
    }

    private fun fetchFromGitHubReleases(installedVersionCode: Int): AppUpdateStatus {
        try {
            val url = URL("https://api.github.com/repos/brcbelhar/Documents/releases/latest")
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.setRequestProperty("Accept", "application/vnd.github.v3+json")
            conn.setRequestProperty("User-Agent", "Documents-App")

            if (conn.responseCode in 200..299) {
                val jsonString = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val json = JSONObject(jsonString)
                val tagName = json.optString("tag_name", "")
                val releaseName = json.optString("name", tagName)
                val body = json.optString("body", "")

                val latestVersionName = tagName.removePrefix("v").trim().ifEmpty { "1.0" }

                val versionCodeRegex = Regex("""(?:build|versionCode|code)[:\s]*(\d+)""", RegexOption.IGNORE_CASE)
                val match = versionCodeRegex.find("$releaseName $body $tagName")
                val latestVersionCode = match?.groupValues?.get(1)?.toIntOrNull()
                    ?: latestVersionName.replace(".", "").toIntOrNull()
                    ?: 1

                var apkUrl = ""
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url", "")
                            break
                        }
                    }
                }

                if (apkUrl.isBlank()) {
                    return AppUpdateStatus.Error("GitHub release found, but APK asset is missing.")
                }

                val info = AppUpdateInfo(
                    latestVersionCode = latestVersionCode,
                    latestVersionName = latestVersionName,
                    minRequiredVersionCode = 1,
                    forceUpdate = false,
                    apkUrl = apkUrl,
                    updateTitle = "App Update Available",
                    updateMessage = "A new update (v$latestVersionName) for Documents App is available.",
                    releaseNotes = body
                )

                return if (installedVersionCode < latestVersionCode) {
                    AppUpdateStatus.UpdateAvailable(info)
                } else {
                    AppUpdateStatus.UpToDate
                }
            } else {
                conn.disconnect()
            }
        } catch (e: Exception) {
            // Fall back to version.json
        }
        return AppUpdateStatus.Error("GitHub API fetch skipped")
    }

    private fun fetchFromVersionJson(installedVersionCode: Int): AppUpdateStatus {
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

            if (installedVersionCode < minVersionCode) {
                AppUpdateStatus.ForceUpdateRequired(info)
            } else if (installedVersionCode < latestVersionCode) {
                AppUpdateStatus.UpdateAvailable(info)
            } else {
                AppUpdateStatus.UpToDate
            }
        } catch (e: Exception) {
            AppUpdateStatus.Error("Failed to parse update info: ${e.message}")
        }
    }
}

