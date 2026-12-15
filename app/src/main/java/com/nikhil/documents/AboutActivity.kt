package com.nikhil.documents

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.launch

class AboutActivity : AppCompatActivity() {

    private val viewModel: AboutViewModel by viewModels()

    private lateinit var btnBack: ImageView
    private lateinit var tvAppVersion: TextView
    private lateinit var btnCheckForUpdates: MaterialButton
    private lateinit var tvUpdateStatus: TextView
    private lateinit var layoutUpdateDetails: LinearLayout
    private lateinit var tvUpdateTitle: TextView
    private lateinit var tvUpdateMessage: TextView
    private lateinit var tvReleaseNotesTitle: TextView
    private lateinit var tvReleaseNotes: TextView
    private lateinit var progressBarDownload: ProgressBar
    private lateinit var tvDownloadProgress: TextView
    private lateinit var tvDownloadError: TextView
    private lateinit var btnInstallUpdate: MaterialButton

    private var currentUpdateInfo: AppUpdateInfo? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        setContentView(R.layout.activity_about)

        val rootView = findViewById<View>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        initViews()
        setupListeners()
        setupObservers()
        viewModel.checkForUpdates()
    }

    private fun initViews() {
        btnBack = findViewById(R.id.btnBack)
        tvAppVersion = findViewById(R.id.tvAppVersion)
        btnCheckForUpdates = findViewById(R.id.btnCheckForUpdates)
        tvUpdateStatus = findViewById(R.id.tvUpdateStatus)
        layoutUpdateDetails = findViewById(R.id.layoutUpdateDetails)
        tvUpdateTitle = findViewById(R.id.tvUpdateTitle)
        tvUpdateMessage = findViewById(R.id.tvUpdateMessage)
        tvReleaseNotesTitle = findViewById(R.id.tvReleaseNotesTitle)
        tvReleaseNotes = findViewById(R.id.tvReleaseNotes)
        progressBarDownload = findViewById(R.id.progressBarDownload)
        tvDownloadProgress = findViewById(R.id.tvDownloadProgress)
        tvDownloadError = findViewById(R.id.tvDownloadError)
        btnInstallUpdate = findViewById(R.id.btnInstallUpdate)

        tvAppVersion.text = viewModel.getVersionDisplayText()
    }

    private fun setupListeners() {
        btnBack.setOnClickListener {
            finish()
        }

        btnCheckForUpdates.setOnClickListener {
            viewModel.checkForUpdates()
        }

        btnInstallUpdate.setOnClickListener {
            val info = currentUpdateInfo ?: return@setOnClickListener
            if (!AppUpdateDownloader.canInstallApks(this)) {
                AppUpdateDownloader.openInstallPermissionSettings(this)
            } else {
                btnInstallUpdate.isEnabled = false
                btnInstallUpdate.text = "Downloading..."
                viewModel.startApkDownload(this, info.apkUrl)
            }
        }
    }

    private fun setupObservers() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.appUpdateStatus.collect { status ->
                        handleUpdateStatus(status)
                    }
                }
                launch {
                    viewModel.downloadProgress.collect { progress ->
                        progressBarDownload.progress = progress
                        tvDownloadProgress.text = "Downloading... $progress%"
                    }
                }
                launch {
                    viewModel.isDownloading.collect { isDownloading ->
                        progressBarDownload.visibility = if (isDownloading) View.VISIBLE else View.GONE
                        tvDownloadProgress.visibility = if (isDownloading) View.VISIBLE else View.GONE
                    }
                }
                launch {
                    viewModel.downloadError.collect { err ->
                        if (err != null) {
                            tvDownloadError.text = "Error: $err"
                            tvDownloadError.visibility = View.VISIBLE
                            btnInstallUpdate.isEnabled = true
                            btnInstallUpdate.text = "Retry Update"
                        } else {
                            tvDownloadError.visibility = View.GONE
                        }
                    }
                }
            }
        }
    }

    private fun handleUpdateStatus(status: AppUpdateStatus) {
        when (status) {
            is AppUpdateStatus.Idle -> {
                tvUpdateStatus.visibility = View.GONE
                layoutUpdateDetails.visibility = View.GONE
                btnCheckForUpdates.isEnabled = true
            }
            is AppUpdateStatus.Checking -> {
                tvUpdateStatus.text = "Checking for updates..."
                tvUpdateStatus.setTextColor(Color.parseColor("#AAAAAA"))
                tvUpdateStatus.visibility = View.VISIBLE
                layoutUpdateDetails.visibility = View.GONE
                btnCheckForUpdates.isEnabled = false
            }
            is AppUpdateStatus.UpToDate -> {
                tvUpdateStatus.text = "App is up to date! (${viewModel.getVersionDisplayText()})"
                tvUpdateStatus.setTextColor(Color.parseColor("#4CAF50"))
                tvUpdateStatus.visibility = View.VISIBLE
                layoutUpdateDetails.visibility = View.GONE
                btnCheckForUpdates.isEnabled = true
            }
            is AppUpdateStatus.Error -> {
                tvUpdateStatus.text = "Update check failed: ${status.message}"
                tvUpdateStatus.setTextColor(Color.parseColor("#FF6B6B"))
                tvUpdateStatus.visibility = View.VISIBLE
                layoutUpdateDetails.visibility = View.GONE
                btnCheckForUpdates.isEnabled = true
            }
            is AppUpdateStatus.UpdateAvailable -> {
                tvUpdateStatus.text = "New update available!"
                tvUpdateStatus.setTextColor(Color.parseColor("#FFC107"))
                tvUpdateStatus.visibility = View.VISIBLE
                btnCheckForUpdates.isEnabled = true
                showUpdateDetails(status.info)
            }
            is AppUpdateStatus.ForceUpdateRequired -> {
                tvUpdateStatus.text = "Mandatory update required!"
                tvUpdateStatus.setTextColor(Color.parseColor("#FF5252"))
                tvUpdateStatus.visibility = View.VISIBLE
                btnCheckForUpdates.isEnabled = false
                showUpdateDetails(status.info)
            }
        }
    }

    private fun showUpdateDetails(info: AppUpdateInfo) {
        currentUpdateInfo = info
        layoutUpdateDetails.visibility = View.VISIBLE
        tvUpdateTitle.text = info.updateTitle
        tvUpdateMessage.text = info.updateMessage

        if (info.releaseNotes.isNotBlank()) {
            tvReleaseNotesTitle.visibility = View.VISIBLE
            tvReleaseNotes.text = info.releaseNotes
            tvReleaseNotes.visibility = View.VISIBLE
        } else {
            tvReleaseNotesTitle.visibility = View.GONE
            tvReleaseNotes.visibility = View.GONE
        }

        if (!AppUpdateDownloader.canInstallApks(this)) {
            btnInstallUpdate.text = "Allow Install Permission"
        } else {
            btnInstallUpdate.text = "Update Now"
        }
        btnInstallUpdate.isEnabled = true
    }
}
