package com.nikhil.documents

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var pathText: TextView
    private lateinit var toolbarTitle: TextView
    private lateinit var menuMore: android.view.View
    private lateinit var fileAdapter: FileAdapter
    private val viewModel: MainViewModel by viewModels()

    private var isPathVisible = false
    private var updateDialog: AlertDialog? = null
    private var isManualUpdateCheck = false

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            viewModel.startInitialScan()
        } else {
            Toast.makeText(this, "Permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    private val manageExternalStorageLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) {
                viewModel.startInitialScan()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        
        setContentView(R.layout.activity_main)

        val rootView = findViewById<android.view.View>(android.R.id.content)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        pathText = findViewById(R.id.pathText)
        toolbarTitle = findViewById(R.id.toolbarTitle)
        menuMore = findViewById(R.id.menuMore)
        recyclerView = findViewById(R.id.recyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)

        menuMore.setOnClickListener {
            showMainMenu()
        }
        
        fileAdapter = FileAdapter({ file ->
            if (file.isDirectory) {
                viewModel.onFileClicked(file)
            } else if (file.extension.lowercase() == "pdf") {
                viewModel.markPdfAsOpened(file)
                val currentState = viewModel.uiState.value
                if (currentState is MainUiState.Success) {
                    val pdfFiles = currentState.files.filter { it.extension.lowercase() == "pdf" }
                    val filePaths = ArrayList(pdfFiles.map { it.absolutePath })
                    val initialIndex = pdfFiles.indexOf(file)

                    val intent = Intent(this, PdfViewerActivity::class.java).apply {
                        putStringArrayListExtra("PDF_PATHS", filePaths)
                        putExtra("INITIAL_INDEX", initialIndex)
                    }
                    startActivity(intent)
                }
            }
        }, { file ->
            showOptionsDialog(file)
        })
        recyclerView.adapter = fileAdapter

        setupObservers()
        checkPermissions()
        viewModel.checkForUpdates(isManualCheck = false)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!viewModel.onBackPressed()) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        viewModel.syncHighlightWithPreferences()
    }

    private fun setupObservers() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    when (state) {
                        is MainUiState.Loading -> {
                            pathText.text = "Scanning..."
                        }
                        is MainUiState.Success -> {
                            pathText.text = state.pathLabel
                            val newTitle = if (state.isAtRoot) "Documents" else state.pathLabel.substringAfterLast('/')
                            if (toolbarTitle.text != newTitle) {
                                toolbarTitle.text = newTitle
                            }
                            
                            // Automatically hide path bar when returning to root
                            val targetVisibility = if (state.isAtRoot) {
                                android.view.View.GONE
                            } else if (isPathVisible) {
                                android.view.View.VISIBLE
                            } else {
                                android.view.View.GONE
                            }

                            if (pathText.visibility != targetVisibility) {
                                pathText.visibility = targetVisibility
                            }
                            
                            fileAdapter.updateFiles(state.files, state.highlightedPath, state.folderCounts)
                        }
                    }
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.appUpdateStatus.collect { status ->
                    when (status) {
                        is AppUpdateStatus.Checking -> {
                            if (isManualUpdateCheck) {
                                Toast.makeText(this@MainActivity, "Checking for updates...", Toast.LENGTH_SHORT).show()
                            }
                        }
                        is AppUpdateStatus.UpToDate -> {
                            if (isManualUpdateCheck) {
                                Toast.makeText(
                                    this@MainActivity,
                                    "App is up to date! (v${viewModel.getInstalledVersionName()})",
                                    Toast.LENGTH_SHORT
                                ).show()
                                isManualUpdateCheck = false
                            }
                        }
                        is AppUpdateStatus.Error -> {
                            if (isManualUpdateCheck) {
                                Toast.makeText(
                                    this@MainActivity,
                                    "Update check failed: ${status.message}",
                                    Toast.LENGTH_SHORT
                                ).show()
                                isManualUpdateCheck = false
                            }
                        }
                        is AppUpdateStatus.UpdateAvailable -> {
                            isManualUpdateCheck = false
                            showUpdateDialog(status.info, isForce = false)
                        }
                        is AppUpdateStatus.ForceUpdateRequired -> {
                            isManualUpdateCheck = false
                            showUpdateDialog(status.info, isForce = true)
                        }
                        is AppUpdateStatus.Idle -> {
                            updateDialog?.dismiss()
                            updateDialog = null
                        }
                    }
                }
            }
        }
    }

    private fun checkPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                manageExternalStorageLauncher.launch(intent)
            } else {
                viewModel.startInitialScan()
            }
        } else {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.READ_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
            } else {
                viewModel.startInitialScan()
            }
        }
    }

    private fun showMainMenu() {
        val options = mutableListOf<String>()
        options.add(if (isPathVisible) "Hide Path" else "Show Path")
        options.add(if (viewModel.sortOrder == SortOrder.NAME) "Sort by Date" else "Sort by Alphabet")
        options.add("Check for Updates")

        AlertDialog.Builder(this)
            .setItems(options.toTypedArray()) { _, which ->
                val selectedOption = options[which]
                when {
                    selectedOption == "Hide Path" || selectedOption == "Show Path" -> {
                        isPathVisible = !isPathVisible
                        pathText.visibility = if (isPathVisible) android.view.View.VISIBLE else android.view.View.GONE
                    }
                    selectedOption == "Sort by Date" -> {
                        viewModel.setSortOrder(SortOrder.DATE)
                        Toast.makeText(this, "Sorted by Date", Toast.LENGTH_SHORT).show()
                    }
                    selectedOption == "Sort by Alphabet" -> {
                        viewModel.setSortOrder(SortOrder.NAME)
                        Toast.makeText(this, "Sorted by Alphabet", Toast.LENGTH_SHORT).show()
                    }
                    selectedOption == "Check for Updates" -> {
                        isManualUpdateCheck = true
                        viewModel.checkForUpdates(isManualCheck = true)
                    }
                }
            }
            .show()
    }

    private fun showUpdateDialog(info: AppUpdateInfo, isForce: Boolean) {
        if (updateDialog?.isShowing == true) return

        val context = this
        val layout = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }

        val messageTv = android.widget.TextView(context).apply {
            text = info.updateMessage
            textSize = 15f
        }
        layout.addView(messageTv)

        if (info.releaseNotes.isNotBlank()) {
            val notesTitle = android.widget.TextView(context).apply {
                text = "\nRelease Notes:"
                setTypeface(null, android.graphics.Typeface.BOLD)
                textSize = 14f
            }
            val notesTv = android.widget.TextView(context).apply {
                text = info.releaseNotes
                textSize = 13f
            }
            layout.addView(notesTitle)
            layout.addView(notesTv)
        }

        val progressBar = android.widget.ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            visibility = android.view.View.GONE
            setPadding(0, 24, 0, 8)
        }
        val progressText = android.widget.TextView(context).apply {
            visibility = android.view.View.GONE
            textSize = 13f
        }
        val errorText = android.widget.TextView(context).apply {
            visibility = android.view.View.GONE
            setTextColor(android.graphics.Color.RED)
            textSize = 13f
        }

        layout.addView(progressBar)
        layout.addView(progressText)
        layout.addView(errorText)

        val builder = AlertDialog.Builder(context)
            .setTitle(info.updateTitle)
            .setView(layout)
            .setCancelable(!isForce)

        if (!isForce) {
            builder.setNegativeButton("Later") { dialog, _ ->
                viewModel.dismissOptionalUpdate()
                dialog.dismiss()
            }
        }

        builder.setPositiveButton(
            if (!AppUpdateDownloader.canInstallApks(context)) "Allow Permission" else "Update Now",
            null
        )

        val dialog = builder.create()
        dialog.setCanceledOnTouchOutside(!isForce)
        dialog.show()
        updateDialog = dialog

        val positiveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        positiveBtn.setOnClickListener {
            if (!AppUpdateDownloader.canInstallApks(context)) {
                AppUpdateDownloader.openInstallPermissionSettings(context)
            } else {
                positiveBtn.isEnabled = false
                positiveBtn.text = "Downloading..."
                if (!isForce) {
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = false
                }
                progressBar.visibility = android.view.View.VISIBLE
                progressText.visibility = android.view.View.VISIBLE
                errorText.visibility = android.view.View.GONE
                viewModel.startApkDownload(context, info.apkUrl)
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.downloadProgress.collect { progress ->
                        progressBar.progress = progress
                        progressText.text = "Downloading... $progress%"
                    }
                }
                launch {
                    viewModel.downloadError.collect { err ->
                        if (err != null) {
                            errorText.text = "Error: $err"
                            errorText.visibility = android.view.View.VISIBLE
                            positiveBtn.isEnabled = true
                            positiveBtn.text = "Retry Update"
                            if (!isForce) {
                                dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = true
                            }
                        }
                    }
                }
            }
        }
    }

    private fun showOptionsDialog(file: File) {
        val options = if (file.isDirectory) {
            arrayOf("Rename", "Delete")
        } else {
            arrayOf("Share", "Move", "Rename", "Delete")
        }
        val displayName = if (file.isDirectory) file.name else file.nameWithoutExtension
        AlertDialog.Builder(this)
            .setTitle(displayName)
            .setItems(options) { _, which ->
                if (file.isDirectory) {
                    when (which) {
                        0 -> showRenameDialog(file)
                        1 -> showDeleteDialog(file)
                    }
                } else {
                    when (which) {
                        0 -> shareFile(file)
                        1 -> showMoveDialog(file)
                        2 -> showRenameDialog(file)
                        3 -> showDeleteDialog(file)
                    }
                }
            }
            .show()
    }

    private fun showMoveDialog(file: File) {
        val currentFolder = file.parentFile
        val folders = viewModel.getSortedFolders().filter { folder ->
            // Filter out current folder and if moving a directory, filter out itself
            folder.absolutePath != currentFolder?.absolutePath &&
            folder.absolutePath != file.absolutePath
        }
        val dialogView = layoutInflater.inflate(R.layout.dialog_move, null)
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val rvFolders = dialogView.findViewById<RecyclerView>(R.id.rv_folders)
        val btnCreateFolder = dialogView.findViewById<android.view.View>(R.id.btn_create_folder)
        val btnCancel = dialogView.findViewById<android.view.View>(R.id.btn_cancel)

        rvFolders.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)
        rvFolders.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            inner class FolderViewHolder(view: android.view.View) : RecyclerView.ViewHolder(view) {
                val tvName: android.widget.TextView = view.findViewById(R.id.tv_folder_name)
            }

            override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val view = layoutInflater.inflate(R.layout.item_dialog_folder, parent, false)
                return FolderViewHolder(view)
            }

            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val folder = folders[position]
                val currentState = viewModel.uiState.value as? MainUiState.Success
                val count = currentState?.folderCounts?.get(folder.absolutePath)
                val displayName = if (count != null) "${folder.name} ($count)" else folder.name
                
                (holder as FolderViewHolder).tvName.text = displayName
                holder.itemView.setOnClickListener {
                    viewModel.moveFile(file, folder)
                    dialog.dismiss()
                }
            }

            override fun getItemCount() = folders.size
        }

        btnCreateFolder.setOnClickListener {
            dialog.dismiss()
            showCreateFolderDialog { newFolder ->
                viewModel.moveFile(file, newFolder)
            }
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun showCreateFolderDialog(onFolderCreated: (File) -> Unit) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_new_folder, null)
        val editText = dialogView.findViewById<android.widget.EditText>(R.id.edit_text_name)
        val btnCancel = dialogView.findViewById<TextView>(R.id.btn_cancel)
        val btnCreate = dialogView.findViewById<TextView>(R.id.btn_create)

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        btnCreate.setOnClickListener {
            val folderName = editText.text.toString().trim()
            if (folderName.isNotEmpty()) {
                viewModel.createNewFolder(folderName) { newFolder ->
                    if (newFolder != null) {
                        onFolderCreated(newFolder)
                        dialog.dismiss()
                    } else {
                        Toast.makeText(this, "Failed to create folder", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        dialog.show()
    }

    private fun shareFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share PDF"))
        } catch (e: Exception) {
            Toast.makeText(this, "Sharing failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showRenameDialog(file: File) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_rename, null)
        val editText = dialogView.findViewById<EditText>(R.id.edit_text_name)
        val btnCancel = dialogView.findViewById<TextView>(R.id.btn_cancel)
        val btnRename = dialogView.findViewById<TextView>(R.id.btn_rename)

        val initialName = if (file.isDirectory) file.name else file.nameWithoutExtension
        editText.setText(initialName)

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        btnRename.setOnClickListener {
            val newName = editText.text.toString().trim()
            if (newName.isNotEmpty() && newName != initialName) {
                viewModel.renameFile(file, newName)
                dialog.dismiss()
            }
        }

        dialog.show()
    }

    private fun showDeleteDialog(file: File) {
        val displayName = if (file.isDirectory) file.name else file.nameWithoutExtension
        val dialogView = layoutInflater.inflate(R.layout.dialog_delete, null)
        val textMessage = dialogView.findViewById<TextView>(R.id.text_message)
        val btnCancel = dialogView.findViewById<TextView>(R.id.btn_cancel)
        val btnDelete = dialogView.findViewById<TextView>(R.id.btn_delete)

        textMessage.text = "Are you sure you want to delete $displayName?"

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()
        
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        btnDelete.setOnClickListener {
            viewModel.deleteFile(file)
            dialog.dismiss()
        }

        dialog.show()
    }


}
