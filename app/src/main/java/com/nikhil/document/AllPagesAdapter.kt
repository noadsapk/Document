package com.nikhil.document

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AllPagesAdapter(
    private val renderer: PdfRenderer,
    private val onPageClick: (Int) -> Unit,
    private val onSelectionChange: (Int) -> Unit
) : RecyclerView.Adapter<AllPagesAdapter.PageViewHolder>() {

    private var isSelectionMode = false
    private val selectedPages = mutableSetOf<Int>()

    fun setSelectionMode(enabled: Boolean) {
        isSelectionMode = enabled
        if (!enabled) {
            selectedPages.clear()
        }
        notifyDataSetChanged()
    }

    fun toggleSelection(position: Int) {
        if (selectedPages.contains(position)) {
            selectedPages.remove(position)
        } else {
            selectedPages.add(position)
        }
        notifyItemChanged(position)
        onSelectionChange(selectedPages.size)
    }

    fun getSelectedPages(): Set<Int> = selectedPages

    class PageViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivThumbnail: ImageView = view.findViewById(R.id.ivThumbnail)
        val tvPageNumber: TextView = view.findViewById(R.id.tvPageNumber)
        val overlaySelection: View = view.findViewById(R.id.overlaySelection)
        val cbSelect: CheckBox = view.findViewById(R.id.cbSelect)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_thumbnail_page, parent, false)
        return PageViewHolder(view)
    }

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
        holder.tvPageNumber.text = "${position + 1}"
        
        if (isSelectionMode) {
            holder.cbSelect.visibility = View.VISIBLE
            holder.cbSelect.isChecked = selectedPages.contains(position)
            holder.overlaySelection.visibility = if (selectedPages.contains(position)) View.VISIBLE else View.GONE
        } else {
            holder.cbSelect.visibility = View.GONE
            holder.overlaySelection.visibility = View.GONE
        }
        
        holder.itemView.setOnClickListener {
            if (isSelectionMode) {
                toggleSelection(position)
            } else {
                onPageClick(position)
            }
        }
        
        holder.itemView.setOnLongClickListener {
            if (!isSelectionMode) {
                setSelectionMode(true)
                toggleSelection(position)
                true
            } else {
                false
            }
        }
        
        renderThumbnail(position, holder.ivThumbnail)
    }

    private fun renderThumbnail(index: Int, imageView: ImageView) {
        imageView.setImageBitmap(null)
        CoroutineScope(Dispatchers.Default).launch {
            val bmp = synchronized(renderer) {
                try {
                    val page = renderer.openPage(index)
                    // Smaller scale for thumbnail
                    val width = page.width / 4
                    val height = page.height / 4
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    bitmap
                } catch (e: Exception) {
                    null
                }
            }
            withContext(Dispatchers.Main) {
                imageView.setImageBitmap(bmp)
            }
        }
    }

    override fun getItemCount(): Int = renderer.pageCount
}
