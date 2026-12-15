package com.nikhil.documents

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import java.io.File

class FileAdapter(
    private val onItemClick: (File) -> Unit,
    private val onItemLongClick: (File) -> Unit
) : ListAdapter<File, FileAdapter.FileViewHolder>(FileDiffCallback()) {

    private var highlightedPath: String? = null
    private var folderCounts: Map<String, Int> = emptyMap()

    fun updateFiles(
        newFiles: List<File>,
        highlightedPath: String? = null,
        folderCounts: Map<String, Int> = emptyMap()
    ) {
        val oldHighlightedPath = this.highlightedPath
        val oldFolderCounts = this.folderCounts
        
        this.highlightedPath = highlightedPath
        this.folderCounts = folderCounts
        
        val metaChanged = oldHighlightedPath != highlightedPath || oldFolderCounts != folderCounts
        
        submitList(newFiles) {
            if (metaChanged) {
                notifyDataSetChanged()
            }
        }
        if (metaChanged && newFiles == currentList) {
            notifyDataSetChanged()
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FileViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_file, parent, false)
        return FileViewHolder(view)
    }

    override fun onBindViewHolder(holder: FileViewHolder, position: Int) {
        val file = getItem(position)
        val isHighlighted = file.absolutePath == highlightedPath
        val count = folderCounts[file.absolutePath]
        holder.bind(file, isHighlighted, count)
        holder.itemView.setOnClickListener { onItemClick(file) }
        holder.itemView.setOnLongClickListener {
            onItemLongClick(file)
            true
        }
    }

    override fun onBindViewHolder(holder: FileViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) {
            super.onBindViewHolder(holder, position, payloads)
        } else {
            val file = getItem(position)
            for (payload in payloads) {
                if (payload is Bundle) {
                    if (payload.containsKey("isHighlighted")) {
                        holder.updateHighlight(payload.getBoolean("isHighlighted"))
                    }
                    if (payload.containsKey("count")) {
                        holder.updateCount(file, payload.getInt("count"))
                    }
                }
            }
        }
    }

    class FileViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val nameText: TextView = view.findViewById(R.id.name)
        private val iconImage: ImageView = view.findViewById(R.id.icon)

        fun bind(file: File, isHighlighted: Boolean, count: Int? = null) {
            updateName(file, count)
            updateIcon(file)
            updateHighlight(isHighlighted)
        }

        private fun updateName(file: File, count: Int?) {
            val displayName = if (file.isDirectory) file.name else file.nameWithoutExtension
            nameText.text = if (file.isDirectory && count != null) {
                "$displayName ($count)"
            } else {
                displayName
            }
        }

        private fun updateIcon(file: File) {
            if (file.isDirectory) {
                iconImage.setImageResource(R.drawable.ic_folder)
            } else {
                iconImage.setImageResource(R.drawable.ic_pdf)
            }
        }

        fun updateHighlight(isHighlighted: Boolean) {
            if (isHighlighted) {
                itemView.setBackgroundColor(0x33BB86FC.toInt()) // Semi-transparent purple
            } else {
                val outValue = android.util.TypedValue()
                itemView.context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                itemView.setBackgroundResource(outValue.resourceId)
            }
        }

        fun updateCount(file: File, count: Int?) {
            updateName(file, count)
        }
    }

    class FileDiffCallback : DiffUtil.ItemCallback<File>() {
        override fun areItemsTheSame(oldItem: File, newItem: File): Boolean {
            return oldItem.absolutePath == newItem.absolutePath
        }

        override fun areContentsTheSame(oldItem: File, newItem: File): Boolean {
            return oldItem.name == newItem.name && 
                   oldItem.lastModified() == newItem.lastModified() &&
                   oldItem.length() == newItem.length()
        }

        override fun getChangePayload(oldItem: File, newItem: File): Any? {
            // This method is called when areItemsTheSame returns true but areContentsTheSame returns false.
            // In our case, we also handle highlight and count changes via the adapter's updateFiles method
            // which doesn't necessarily trigger DiffUtil if the list itself is same.
            return super.getChangePayload(oldItem, newItem)
        }
    }
}
