package com.nikhil.document.tools

import com.nikhil.document.R
import android.net.Uri
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class ConvertAdapter(
    private val files: MutableList<Uri>,
    private val onItemRemoved: () -> Unit
) : RecyclerView.Adapter<ConvertAdapter.Holder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_convert_file, parent, false)
        return Holder(v)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val uri = files[position]
        val fileName = getFileName(holder.itemView.context, uri)
        holder.fileName.text = fileName
        
        // Basic icon setting
        val mimeType = holder.itemView.context.contentResolver.getType(uri)
        val lowerName = fileName.lowercase()
        
        when {
            mimeType?.startsWith("image/") == true || lowerName.endsWith(".jpg") || lowerName.endsWith(".png") -> {
                holder.icon.setImageResource(R.drawable.ic_menu_gallery)
            }
            lowerName.endsWith(".doc") || lowerName.endsWith(".docx") -> {
                holder.icon.setImageResource(R.drawable.ic_doc_icon)
            }
            lowerName.endsWith(".txt") -> {
                holder.icon.setImageResource(R.drawable.ic_txt_icon)
            }
            else -> {
                holder.icon.setImageResource(R.drawable.ic_txt_icon)
            }
        }

        holder.removeBtn.setOnClickListener {
            val currentPos = holder.bindingAdapterPosition
            if (currentPos != RecyclerView.NO_POSITION) {
                files.removeAt(currentPos)
                notifyItemRemoved(currentPos)
                onItemRemoved()
            }
        }
    }

    override fun getItemCount(): Int = files.size
    
    private fun getFileName(context: android.content.Context, uri: Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) {
                        result = it.getString(index)
                    }
                }
            }
        }
        if (result == null) {
            result = uri.path
            val cut = result?.lastIndexOf('/')
            if (cut != null && cut != -1) {
                result = result?.substring(cut + 1)
            }
        }
        return result ?: "unknown"
    }

    class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val icon: ImageView = itemView.findViewById(R.id.ivIcon)
        val fileName: TextView = itemView.findViewById(R.id.tvFileName)
        val removeBtn: ImageView = itemView.findViewById(R.id.ivRemove)
    }
}
