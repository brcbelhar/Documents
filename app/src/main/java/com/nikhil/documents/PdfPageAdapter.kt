package com.nikhil.documents

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.util.Log
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

class PdfPageAdapter(
    private val pdfRenderer: PdfRenderer,
    private val fileUri: String
) : RecyclerView.Adapter<PdfPageAdapter.PageViewHolder>() {

    companion object {
        // Shared cache for all instances of PdfPageAdapter
        private val maxMemory = (Runtime.getRuntime().maxMemory() / 1024).toInt()
        private val cacheSize = maxMemory / 4 // Use 1/4 of available memory for cache
        
        private val bitmapCache = object : LruCache<String, Bitmap>(cacheSize) {
            override fun sizeOf(key: String, value: Bitmap): Int {
                return value.byteCount / 1024
            }
        }

        // Dedicated single-threaded dispatcher for PdfRenderer operations
        internal val pdfDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    }

    private val scope = CoroutineScope(Dispatchers.Main + Job())

    fun clear() {
        scope.cancel()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_pdf_page, parent, false)
        return PageViewHolder(view)
    }

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
        holder.bind(position)
    }

    override fun getItemCount(): Int {
        return try {
            pdfRenderer.pageCount
        } catch (e: Exception) {
            0
        }
    }

    inner class PageViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val pageImageView: ZoomableImageView = view.findViewById(R.id.pdfPageView)
        private var renderJob: Job? = null

        fun bind(position: Int) {
            renderJob?.cancel()
            
            val cacheKey = "${fileUri}_$position"
            val cachedBitmap = bitmapCache.get(cacheKey)
            
            if (cachedBitmap != null) {
                pageImageView.setImageBitmap(cachedBitmap)
                return
            }

            pageImageView.setImageBitmap(null) // Clear previous image

            renderJob = scope.launch {
                val bitmap = withContext(pdfDispatcher) {
                    if (!isActive) return@withContext null
                    renderPage(position, cacheKey)
                }
                if (bitmap != null) {
                    pageImageView.setImageBitmap(bitmap)
                }
            }
        }

        private fun renderPage(position: Int, cacheKey: String): Bitmap? {
            val page = try {
                pdfRenderer.openPage(position)
            } catch (e: Throwable) {
                Log.e("PdfPageAdapter", "Error opening page $position", e)
                return null
            }
            
            return try {
                var scale = 2.0f
                val maxPixels = 8_000_000 // Reduced slightly for better stability
                val currentPixels = (page.width * scale) * (page.height * scale)
                
                if (currentPixels > maxPixels) {
                    scale = kotlin.math.sqrt((maxPixels.toDouble() / (page.width * page.height))).toFloat()
                }

                val width = (page.width * scale).toInt().coerceAtLeast(1)
                val height = (page.height * scale).toInt().coerceAtLeast(1)

                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)

                val matrix = Matrix()
                matrix.setScale(scale, scale)
                page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                
                bitmapCache.put(cacheKey, bitmap)
                bitmap
            } catch (e: Exception) {
                Log.e("PdfPageAdapter", "Error rendering page $position", e)
                null
            } catch (e: OutOfMemoryError) {
                Log.w("PdfPageAdapter", "OOM rendering page $position, trying fallback: ${e.message}")
                renderFallback(page, cacheKey)
            } finally {
                try {
                    page.close()
                } catch (e: Exception) {
                    Log.e("PdfPageAdapter", "Error closing page $position", e)
                }
            }
        }

        private fun renderFallback(page: PdfRenderer.Page, cacheKey: String): Bitmap? {
            return try {
                // MUST use ARGB_8888 for PdfRenderer even in fallback
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                
                bitmapCache.put(cacheKey, bitmap)
                bitmap
            } catch (e: Throwable) {
                Log.e("PdfPageAdapter", "Error in renderFallback", e)
                null
            }
        }
    }
}
