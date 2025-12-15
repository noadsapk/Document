package com.nikhil.document.tools

import com.nikhil.document.R
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MergeAdapter(
    private val files: MutableList<File>,
    private val scope: CoroutineScope,
    private val onStartDrag: (RecyclerView.ViewHolder) -> Unit,
    private val onItemRemoved: () -> Unit = {}
) : RecyclerView.Adapter<MergeAdapter.Holder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_merge_file, parent, false)
        return Holder(v)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val file = files[position]
        holder.fileName.text = file.name

        // Load thumbnail asynchronously
        scope.launch(Dispatchers.IO) {
            var bitmap: Bitmap? = null
            try {
                if (file.name.lowercase().endsWith(".pdf")) {
                    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    val renderer = PdfRenderer(pfd)
                    if (renderer.pageCount > 0) {
                        val page = renderer.openPage(0)
                        bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                    }
                    renderer.close()
                    pfd.close()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            withContext(Dispatchers.Main) {
                if (bitmap != null) {
                    holder.thumbnail.setImageBitmap(bitmap)
                } else {
                    holder.thumbnail.setImageResource(R.drawable.ic_pdf_icon)
                }
            }
        }

        // Changed from TouchListener to ClickListener for PopupMenu
        holder.dragHandle.setOnClickListener { view ->
            val popup = PopupMenu(view.context, view)
            popup.inflate(R.menu.merge_options_menu)
            popup.setOnMenuItemClickListener { item ->
                val currentPos = holder.bindingAdapterPosition
                if (currentPos == RecyclerView.NO_POSITION) return@setOnMenuItemClickListener false
                
                when (item.itemId) {
                    R.id.action_move_up -> {
                        if (currentPos > 0) {
                            moveItem(currentPos, currentPos - 1)
                        }
                        true
                    }
                    R.id.action_move_down -> {
                        if (currentPos < files.size - 1) {
                            moveItem(currentPos, currentPos + 1)
                        }
                        true
                    }
                    R.id.action_remove -> {
                        removeItem(currentPos)
                        true
                    }
                    else -> false
                }
            }
            popup.show()
        }
        
        // Long press for drag
        holder.dragHandle.setOnLongClickListener {
            onStartDrag(holder)
            true
        }
    }

    override fun getItemCount(): Int = files.size

    fun moveItem(fromPosition: Int, toPosition: Int) {
        val movedItem = files.removeAt(fromPosition)
        files.add(toPosition, movedItem)
        notifyItemMoved(fromPosition, toPosition)
    }
    
    fun removeItem(position: Int) {
        files.removeAt(position)
        notifyItemRemoved(position)
        onItemRemoved()
    }

    class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val thumbnail: ImageView = itemView.findViewById(R.id.ivThumbnail)
        val fileName: TextView = itemView.findViewById(R.id.tvFileName)
        val dragHandle: ImageView = itemView.findViewById(R.id.ivDragHandle)
    }
}
