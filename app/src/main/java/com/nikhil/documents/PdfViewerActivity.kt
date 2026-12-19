package com.nikhil.documents

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import kotlinx.coroutines.launch
import java.io.File

class PdfViewerActivity : AppCompatActivity() {

    private lateinit var fileViewPager: ViewPager2
    private lateinit var pageNumberText: TextView
    private lateinit var menuMore: ImageButton
    private val viewModel: PdfViewerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        
        setContentView(R.layout.activity_pdf_viewer)

        val rootView = findViewById<View>(android.R.id.content)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        fileViewPager = findViewById(R.id.pdfViewPager)
        pageNumberText = findViewById(R.id.pageNumberText)
        menuMore = findViewById(R.id.menuMore)

        menuMore.setOnClickListener {
            showOptionsDialog()
        }

        setupObservers()
        handleIntent()
    }

    private fun handleIntent() {
        val intent = intent
        val action = intent.action

        if (Intent.ACTION_VIEW == action) {
            intent.data?.let { uri ->
                viewModel.setFiles(listOf(uri), 0)
            } ?: run {
                Toast.makeText(this, "No PDF URI provided", Toast.LENGTH_SHORT).show()
                finish()
            }
        } else {
            val filePaths = intent.getStringArrayListExtra("PDF_PATHS")
            val initialIndex = intent.getIntExtra("INITIAL_INDEX", 0)
            
            if (filePaths != null) {
                val uris = filePaths.map { Uri.fromFile(File(it)) }
                viewModel.setFiles(uris, initialIndex)
            } else {
                val singlePath = intent.getStringExtra("PDF_PATH")
                if (singlePath != null) {
                    viewModel.setFiles(listOf(Uri.fromFile(File(singlePath))), 0)
                } else {
                    Toast.makeText(this, "No PDF path provided", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
    }

    private fun setupObservers() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    when (state) {
                        is PdfViewerUiState.Success -> {
                            if (fileViewPager.adapter == null) {
                                val adapter = PdfFileAdapter(state.files) { fileIndex, pageIndex, totalPages ->
                                    viewModel.onPageChanged(fileIndex, pageIndex, totalPages)
                                }
                                
                                fileViewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                                    override fun onPageSelected(position: Int) {
                                        viewModel.onFileChanged(position)
                                    }
                                })
                                
                                fileViewPager.adapter = adapter
                                fileViewPager.setCurrentItem(state.currentFileIndex, false)
                            }
                            updatePageIndicator(state.currentPageIndex + 1, state.totalPages)
                        }
                        is PdfViewerUiState.Error -> {
                            Toast.makeText(this@PdfViewerActivity, state.message, Toast.LENGTH_SHORT).show()
                            finish()
                        }
                        else -> {}
                    }
                }
            }
        }
    }

    private fun updatePageIndicator(currentPage: Int, totalPages: Int) {
        if (totalPages > 0) {
            pageNumberText.text = "$currentPage / $totalPages"
        } else {
            pageNumberText.text = "- / -"
        }
    }

    private fun showOptionsDialog() {
        val state = viewModel.uiState.value
        if (state !is PdfViewerUiState.Success) return

        val uri = state.files[state.currentFileIndex]
        val isExternalSource = (Intent.ACTION_VIEW == intent.action) || (uri.scheme != "file")

        if (isExternalSource) {
            val displayName = getUriDisplayName(uri)
            val options = arrayOf("Share", "Download")

            AlertDialog.Builder(this)
                .setTitle(if (displayName.contains(".")) displayName.substringBeforeLast(".") else displayName)
                .setItems(options) { _, which ->
                    when (which) {
                        0 -> shareUri(uri)
                        1 -> downloadToDocuments(uri)
                    }
                }
                .show()
        } else {
            val file = File(uri.path!!)
            val options = arrayOf("Share", "Download", "Move", "Rename", "Delete")

            AlertDialog.Builder(this)
                .setTitle(file.nameWithoutExtension)
                .setItems(options) { _, which ->
                    when (which) {
                        0 -> shareUri(uri)
                        1 -> downloadToDocuments(uri)
                        2 -> showMoveDialog(file)
                        3 -> showRenameDialog(file)
                        4 -> showDeleteDialog(file)
                    }
                }
                .show()
        }
    }

    private fun getUriDisplayName(uri: Uri): String {
        if (uri.scheme == "file") {
            return uri.path?.let { File(it).name } ?: "Document.pdf"
        }
        var name: String? = null
        if (uri.scheme == "content") {
            try {
                contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (nameIdx != -1) {
                            name = cursor.getString(nameIdx)
                        }
                    }
                }
            } catch (_: Exception) {
                // Ignore
            }
        }
        return name ?: uri.lastPathSegment ?: "Document.pdf"
    }

    private fun shareUri(uri: Uri) {
        try {
            val shareableUri: Uri = if (uri.scheme == "file") {
                FileProvider.getUriForFile(this, "$packageName.fileprovider", File(uri.path!!))
            } else {
                uri
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, shareableUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share PDF"))
        } catch (e: Exception) {
            Toast.makeText(this, "Sharing failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun downloadToDocuments(uri: Uri) {
        lifecycleScope.launch {
            val result = viewModel.savePdfToPublicDocuments(uri)
            if (result.isSuccess) {
                val savedFile = result.getOrNull()
                Toast.makeText(
                    this@PdfViewerActivity,
                    "Downloaded to Documents: ${savedFile?.name}",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                Toast.makeText(
                    this@PdfViewerActivity,
                    "Download failed: ${result.exceptionOrNull()?.message}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun showRenameDialog(file: File) {
        val editText = EditText(this).apply {
            setText(file.nameWithoutExtension)
            setSelection(text.length)
        }
        
        AlertDialog.Builder(this)
            .setTitle("Rename")
            .setView(editText)
            .setPositiveButton("Rename") { _, _ ->
                val newName = editText.text.toString().trim()
                if (newName.isNotEmpty() && newName != file.nameWithoutExtension) {
                    viewModel.renameCurrentFile(newName) { success, _ ->
                        if (success) {
                            val state = viewModel.uiState.value
                            if (state is PdfViewerUiState.Success) {
                                (fileViewPager.adapter as? PdfFileAdapter)?.updateList(state.files)
                            }
                            Toast.makeText(this, "File renamed", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(this, "Failed to rename", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showDeleteDialog(file: File) {
        AlertDialog.Builder(this)
            .setTitle("Delete")
            .setMessage("Are you sure you want to delete ${file.name}?")
            .setPositiveButton("Delete") { _, _ ->
                viewModel.deleteCurrentFile { success, nextIndex ->
                    if (success) {
                        Toast.makeText(this, "File deleted", Toast.LENGTH_SHORT).show()
                        if (nextIndex == -1) {
                            finish()
                        } else {
                            val state = viewModel.uiState.value
                            if (state is PdfViewerUiState.Success) {
                                (fileViewPager.adapter as? PdfFileAdapter)?.updateList(state.files)
                                val oldIndex = fileViewPager.currentItem
                                fileViewPager.setCurrentItem(nextIndex, false)
                                if (oldIndex == nextIndex) {
                                    viewModel.onFileChanged(nextIndex)
                                }
                            }
                        }
                    } else {
                        Toast.makeText(this, "Failed to delete", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showMoveDialog(file: File) {
        lifecycleScope.launch {
            val allFolders = viewModel.getFoldersWithPdfs()
            val folders = allFolders.filter {
                it.absolutePath != file.parentFile?.absolutePath
            }
            if (folders.isEmpty()) {
                Toast.makeText(this@PdfViewerActivity, "No target folders available", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val dialogView = LayoutInflater.from(this@PdfViewerActivity).inflate(R.layout.dialog_move, null)
            val recyclerView = dialogView.findViewById<RecyclerView>(R.id.rv_folders)
            val btnCancel = dialogView.findViewById<View>(R.id.btn_cancel)
            val btnCreateFolder = dialogView.findViewById<View>(R.id.btn_create_folder)

            val alertDialog = AlertDialog.Builder(this@PdfViewerActivity)
                .setView(dialogView)
                .create()

            alertDialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

            btnCancel.setOnClickListener { alertDialog.dismiss() }
            
            btnCreateFolder.setOnClickListener {
                alertDialog.dismiss()
                showCreateFolderDialog { newFolder ->
                    viewModel.moveCurrentFile(newFolder) { success ->
                        if (success) {
                            Toast.makeText(this@PdfViewerActivity, "File moved", Toast.LENGTH_SHORT).show()
                            finish()
                        } else {
                            Toast.makeText(this@PdfViewerActivity, "Failed to move", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            recyclerView.layoutManager = LinearLayoutManager(this@PdfViewerActivity)
            recyclerView.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                inner class FolderViewHolder(view: View) : RecyclerView.ViewHolder(view) {
                    val tvName: TextView = view.findViewById(R.id.tv_folder_name)
                }

                override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                    val v = LayoutInflater.from(parent.context).inflate(R.layout.item_dialog_folder, parent, false)
                    return FolderViewHolder(v)
                }

                override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                    val folder = folders[position]
                    (holder as FolderViewHolder).tvName.text = folder.name
                    holder.itemView.setOnClickListener {
                        viewModel.moveCurrentFile(folder) { success ->
                            if (success) {
                                Toast.makeText(this@PdfViewerActivity, "File moved", Toast.LENGTH_SHORT).show()
                                finish()
                            } else {
                                Toast.makeText(this@PdfViewerActivity, "Failed to move", Toast.LENGTH_SHORT).show()
                            }
                            alertDialog.dismiss()
                        }
                    }
                }

                override fun getItemCount() = folders.size
            }

            alertDialog.show()
        }
    }

    private fun showCreateFolderDialog(onFolderCreated: (File) -> Unit) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_new_folder, null)
        val editText = dialogView.findViewById<EditText>(R.id.edit_text_name)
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
}
