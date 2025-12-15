package com.nikhil.document

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.io.File

class FolderAdapter(private val items: List<File>, private val listener: OnFolderClickListener)
    : RecyclerView.Adapter<FolderAdapter.Holder>() {

    interface OnFolderClickListener { 
        fun onFolderClick(folder: File) 
        fun onDelete(folder: File)
        fun onRename(folder: File)
        fun onShowPath(folder: File)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_folder, parent, false)
        return Holder(v)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val f = items[position]
        holder.title.text = f.name
        holder.itemView.setOnClickListener { listener.onFolderClick(f) }
        
        holder.menu.setOnClickListener { view ->
            val popup = PopupMenu(view.context, view)
            popup.menu.add("Path")
            popup.menu.add("Rename")
            popup.menu.add("Delete")
            
            popup.setOnMenuItemClickListener { item ->
                when (item.title) {
                    "Path" -> listener.onShowPath(f)
                    "Rename" -> listener.onRename(f)
                    "Delete" -> listener.onDelete(f)
                }
                true
            }
            popup.show()
        }
    }

    override fun getItemCount(): Int = items.size

    class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val title: TextView = itemView.findViewById(R.id.folderName)
        val menu: ImageView = itemView.findViewById(R.id.ivMenu)
    }
}
