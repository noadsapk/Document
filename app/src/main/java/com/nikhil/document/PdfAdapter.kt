package com.nikhil.document

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PdfAdapter(private val renderer: PdfRenderer) : RecyclerView.Adapter<PdfAdapter.PdfViewHolder>() {
    
    private var isContinuous = false
    private var zoomScale = 1.0f
    
    // Callback for item clicks
    private var onItemClickListener: (() -> Unit)? = null
    
    fun setOnItemClickListener(listener: () -> Unit) {
        onItemClickListener = listener
    }
    
    fun updateMode(continuous: Boolean) {
        isContinuous = continuous
        // Reset zoom when switching modes
        zoomScale = 1.0f
        notifyDataSetChanged()
    }

    fun updateZoom(newScale: Float) {
        if (!isContinuous) {
            zoomScale = newScale
            notifyDataSetChanged()
        }
    }

    class PdfViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val imageView: ImageView = view.findViewById(R.id.pdfPageImage)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PdfViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_pdf_page, parent, false)
        return PdfViewHolder(view)
    }

    override fun onBindViewHolder(holder: PdfViewHolder, position: Int) {
        val lp = holder.itemView.layoutParams
        if (isContinuous) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            holder.imageView.scaleX = 1.0f
            holder.imageView.scaleY = 1.0f
        } else {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT
            holder.imageView.scaleX = zoomScale
            holder.imageView.scaleY = zoomScale
        }
        holder.itemView.layoutParams = lp
        
        // Tag the view to handle recycling correctly
        holder.imageView.tag = position
        // Clear previous image and set a background to indicate loading/page area
        holder.imageView.setImageBitmap(null)
        holder.imageView.setBackgroundColor(Color.WHITE)
        
        // Handle clicks on the page to toggle controls
        holder.itemView.setOnClickListener {
            onItemClickListener?.invoke()
        }
        
        renderPage(position, holder.imageView)
    }

    private fun renderPage(index: Int, imageView: ImageView) {
        CoroutineScope(Dispatchers.Default).launch {
            val bmp = try {
                synchronized(renderer) {
                    val page = renderer.openPage(index)
                    try {
                        val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    } finally {
                        page.close()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }

            withContext(Dispatchers.Main) {
                if (bmp != null && imageView.tag == index) {
                    imageView.setImageBitmap(bmp)
                    // Remove background color once bitmap is set (optional, as bitmap covers it)
                    // imageView.setBackgroundColor(Color.TRANSPARENT)
                }
            }
        }
    }

    override fun getItemCount(): Int = renderer.pageCount
}
