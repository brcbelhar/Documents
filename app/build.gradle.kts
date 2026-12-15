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
        versionCode = 4
        versionName = "1.4"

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
        release {
            optimization {
                enable = false
            }
            val releaseSigning = signingConfigs.findByName("release")
            if (releaseSigning != null && releaseSigning.storeFile?.exists() == true) {
                signingConfig = releaseSigning
            } else {
                signingConfig = signingConfigs.getByName("debug")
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
    description = "Automatically updates update/version.json, copies app-release.apk, and pushes to GitHub."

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

        if (releaseApk != null && releaseApk.exists()) {
            val targetApk = File(updateDir, "app-release.apk")
            releaseApk.copyTo(targetApk, overwrite = true)
            println("✅ Copied ${releaseApk.name} to ${targetApk.absolutePath}")
        } else {
            println("⚠️ Release APK not found in ${apkOutputDir.absolutePath}")
        }

        val vCode = android.defaultConfig.versionCode ?: 4
        val vName = android.defaultConfig.versionName ?: "1.4"

        val versionJson = File(updateDir, "version.json")
        val jsonContent = """
        {
          "latest_version_code": $vCode,
          "latest_version_name": "$vName",
          "min_version_code": $vCode,
          "force_update": false,
          "apk_url": "https://raw.githubusercontent.com/brcbelhar/Documents/main/update/app-release.apk",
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
                println("🚀 Successfully pushed update v$vName to GitHub!")
            } else {
                println("⚠️ Git push exited with code ${pushResult.exitValue}")
            }
        } catch (e: Exception) {
            println("⚠️ Git auto-push result: ${e.message}")
        }
    }
}
