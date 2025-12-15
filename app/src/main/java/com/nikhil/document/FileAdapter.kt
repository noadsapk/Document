package com.nikhil.document

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.io.File

class FileAdapter(private val items: List<File>, private val listener: OnFileClickListener)
    : RecyclerView.Adapter<FileAdapter.Holder>() {

    interface OnFileClickListener { 
        fun onFileClick(file: File)
        fun onDelete(file: File)
        fun onRename(file: File)
        fun onMove(file: File)
        fun onShare(file: File)
        fun onShowPath(file: File)
        fun onProperty(file: File)
        fun onSendToMerge(file: File)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_file, parent, false)
        return Holder(v)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val f = items[position]
        // Remove extension for display
        holder.title.text = f.name.substringBeforeLast('.')
        
        // Show file size
        val sizeInBytes = f.length()
        val sizeString = when {
            sizeInBytes < 1024 -> "$sizeInBytes B"
            sizeInBytes < 1024 * 1024 -> "${sizeInBytes / 1024} KB"
            else -> String.format("%.2f MB", sizeInBytes / (1024.0 * 1024.0))
        }
        holder.fileSize.text = sizeString
        
        // Icon
        val lowerName = f.name.lowercase()
        when {
            lowerName.endsWith(".txt") -> {
                holder.icon.setImageResource(R.drawable.ic_txt_icon)
                holder.icon.clearColorFilter()
            }
            lowerName.endsWith(".doc") || lowerName.endsWith(".docx") -> {
                holder.icon.setImageResource(R.drawable.ic_doc_icon)
                holder.icon.clearColorFilter()
            }
            else -> {
                holder.icon.setImageResource(R.drawable.ic_pdf_icon)
                holder.icon.clearColorFilter()
            }
        }
        
        holder.itemView.setOnClickListener { listener.onFileClick(f) }
        
        holder.menu.setOnClickListener { view ->
            val popup = PopupMenu(view.context, view)
            popup.menu.add("Rename")
            popup.menu.add("Delete")
            popup.menu.add("Move")
            popup.menu.add("Share")
            popup.menu.add("Path")
            popup.menu.add("Property")
            popup.menu.add("Send to Merge")
            
            popup.setOnMenuItemClickListener { item ->
                when (item.title) {
                    "Rename" -> listener.onRename(f)
                    "Delete" -> listener.onDelete(f)
                    "Move" -> listener.onMove(f)
                    "Share" -> listener.onShare(f)
                    "Path" -> listener.onShowPath(f)
                    "Property" -> listener.onProperty(f)
                    "Send to Merge" -> listener.onSendToMerge(f)
                }
                true
            }
            popup.show()
        }
    }

    override fun getItemCount(): Int = items.size

    class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val icon: ImageView = itemView.findViewById(R.id.ivFileIcon)
        val title: TextView = itemView.findViewById(R.id.tvFileName)
        val fileSize: TextView = itemView.findViewById(R.id.tvFileSize)
        val menu: ImageView = itemView.findViewById(R.id.btnMore)
    }
}
