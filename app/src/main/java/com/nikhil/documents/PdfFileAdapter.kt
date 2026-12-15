package com.nikhil.documents

import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class PdfFileAdapter(
    private var pdfFiles: List<Uri>,
    private val onPageChanged: (Int, Int, Int) -> Unit // (fileIndex, pageIndex, totalPages)
) : RecyclerView.Adapter<PdfFileAdapter.FileViewHolder>() {

    fun updateList(newList: List<Uri>) {
        pdfFiles = newList
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FileViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_pdf_file, parent, false)
        return FileViewHolder(view)
    }

    override fun onBindViewHolder(holder: FileViewHolder, position: Int) {
        holder.bind(pdfFiles[position], position)
    }

    override fun onViewRecycled(holder: FileViewHolder) {
        holder.closeRenderer()
    }

    override fun getItemCount(): Int = pdfFiles.size

    inner class FileViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val innerViewPager: ViewPager2 = view.findViewById(R.id.innerPageViewPager)
        private var pdfRenderer: PdfRenderer? = null
        private var parcelFileDescriptor: ParcelFileDescriptor? = null
        private var pageChangeCallback: ViewPager2.OnPageChangeCallback? = null

        fun bind(uri: Uri, fileIndex: Int) {
            closeRenderer()

            try {
                parcelFileDescriptor = itemView.context.contentResolver.openFileDescriptor(uri, "r")
                parcelFileDescriptor?.let { pfd ->
                    val renderer = PdfRenderer(pfd)
                    pdfRenderer = renderer
                    val adapter = PdfPageAdapter(renderer, uri.toString())
                    
                    val callback = object : ViewPager2.OnPageChangeCallback() {
                        override fun onPageSelected(pageIndex: Int) {
                            pdfRenderer?.let {
                                onPageChanged(fileIndex, pageIndex, it.pageCount)
                            }
                        }
                    }
                    innerViewPager.registerOnPageChangeCallback(callback)
                    pageChangeCallback = callback
                    
                    innerViewPager.adapter = adapter
                    
                    // Notify about initial page after layout
                    innerViewPager.post {
                        onPageChanged(fileIndex, innerViewPager.currentItem, renderer.pageCount)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        fun closeRenderer() {
            pageChangeCallback?.let {
                innerViewPager.unregisterOnPageChangeCallback(it)
            }
            pageChangeCallback = null

            (innerViewPager.adapter as? PdfPageAdapter)?.clear()
            innerViewPager.adapter = null

            val rendererToClose = pdfRenderer
            val pfdToClose = parcelFileDescriptor

            if ((rendererToClose != null) || (pfdToClose != null)) {
                // Close on dedicated pdfDispatcher thread to strictly serialize with ongoing renders
                CoroutineScope(PdfPageAdapter.pdfDispatcher).launch {
                    try {
                        rendererToClose?.close()
                        pfdToClose?.close()
                    } catch (e: Exception) {
                        Log.e("PdfFileAdapter", "Error closing renderer", e)
                    }
                }
            }

            pdfRenderer = null
            parcelFileDescriptor = null
        }
    }
}
