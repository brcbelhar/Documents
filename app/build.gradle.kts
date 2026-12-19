import java.io.File

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.nikhil.documents"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.nikhil.documents"
        minSdk = 26
        targetSdk = 37
        versionCode = 6
        versionName = "1.6"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val keyFile = File("D:/Keys/Documents.jks")
            if (keyFile.exists()) {
                storeFile = keyFile
                storePassword = (project.findProperty("KEYSTORE_PASSWORD") as String?) ?: "Munger@123"
                keyAlias = (project.findProperty("KEY_ALIAS") as String?) ?: "key0"
                keyPassword = (project.findProperty("KEY_PASSWORD") as String?) ?: "Munger@123"
            }
        }
    }

    buildTypes {
        debug {
            isDebuggable = false
            val releaseSigning = signingConfigs.findByName("release")
            if (releaseSigning?.storeFile?.exists() == true) {
                signingConfig = releaseSigning
            }
        }
        release {
            isMinifyEnabled = false
            optimization {
                enable = false
            }
            val releaseSigning = signingConfigs.findByName("release")
            signingConfig = if (releaseSigning?.storeFile?.exists() == true) {
                releaseSigning
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.material)
    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}

tasks.register("publishUpdate") {
    group = "publishing"
    description = "Automatically updates version.json, creates git tag/GitHub Release, and uploads app-release.apk asset."

    dependsOn("assembleRelease")
    notCompatibleWithConfigurationCache("Custom git publishing task uses script references during execution.")

    doLast {
        val rootDirFile = rootProject.rootDir
        val outputDir = layout.buildDirectory.dir("outputs/apk/release")
        val updateDir = File(rootDirFile, "update")
        if (!updateDir.exists()) {
            updateDir.mkdirs()
        }

        val apkOutputDir = outputDir.get().asFile
        val releaseApk = apkOutputDir.listFiles()?.firstOrNull { it.name.endsWith(".apk") }

        val targetApk = File(updateDir, "app-release.apk")
        if ((releaseApk != null) && releaseApk.exists()) {
            releaseApk.copyTo(targetApk, overwrite = true)
            println("✅ Copied ${releaseApk.name} to ${targetApk.absolutePath}")
        } else {
            println("⚠️ Release APK not found in ${apkOutputDir.absolutePath}")
        }

        val vCode = android.defaultConfig.versionCode ?: 1
        val vName = android.defaultConfig.versionName ?: "1.0"
        val tagName = "v$vName"

        val releaseApkUrl = "https://raw.githubusercontent.com/brcbelhar/Documents/main/update/app-release.apk"

        val versionJson = File(updateDir, "version.json")
        val jsonContent = """
        {
          "latest_version_code": $vCode,
          "latest_version_name": "$vName",
          "min_version_code": $vCode,
          "force_update": false,
          "apk_url": "$releaseApkUrl",
          "update_title": "App Update Available",
          "update_message": "A new update (v$vName) for Documents App is available. Please update to get the latest features.",
          "release_notes": "• Performance and stability improvements\n• Bug fixes"
        }
        """.trimIndent()

        versionJson.writeText(jsonContent)
        println("✅ Updated version.json (versionCode = $vCode, versionName = $vName)")

        try {
            providers.exec {
                commandLine("git", "add", ".")
                workingDir(rootDirFile)
            }.result.get()

            providers.exec {
                commandLine("git", "commit", "-m", "Auto update v$vName (build $vCode)")
                workingDir(rootDirFile)
                isIgnoreExitValue = true
            }.result.get()

            val pushResult = providers.exec {
                commandLine("git", "push", "origin", "main")
                workingDir(rootDirFile)
                isIgnoreExitValue = true
            }.result.get()

            if (pushResult.exitValue == 0) {
                println("🚀 Successfully pushed commit v$vName to GitHub main branch!")
            }

            providers.exec {
                commandLine("git", "tag", "-a", tagName, "-m", "Release $tagName (build $vCode)")
                workingDir(rootDirFile)
                isIgnoreExitValue = true
            }.result.get()

            providers.exec {
                commandLine("git", "push", "origin", tagName)
                workingDir(rootDirFile)
                isIgnoreExitValue = true
            }.result.get()

            if (targetApk.exists()) {
                val ghResult = providers.exec {
                    commandLine("gh", "release", "create", tagName, targetApk.absolutePath, "--title", "$tagName (build $vCode)", "--notes", "Release $tagName (build $vCode)", "--clobber")
                    workingDir(rootDirFile)
                    isIgnoreExitValue = true
                }.result.get()

                if (ghResult.exitValue == 0) {
                    println("🎉 Successfully published GitHub Release $tagName with asset!")
                } else {
                    println("ℹ️ GitHub CLI release created or skipped (push tag $tagName used as backup).")
                }
            }
        } catch (e: Exception) {
            println("⚠️ Git auto-push result: ${e.message}")
        }
    }
}
