package com.nikhil.document

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView

class BookmarkAdapter(
    private val onBookmarkClick: (Bookmark) -> Unit,
    private val onEditClick: (Bookmark, Int) -> Unit,
    private val onDeleteClick: (Bookmark, Int) -> Unit,
    private val onAddOutlineClick: (Bookmark, Int) -> Unit,
    private val onMoveUpClick: (Bookmark, Int) -> Unit,
    private val onMoveDownClick: (Bookmark, Int) -> Unit
) : ListAdapter<Bookmark, BookmarkAdapter.BookmarkViewHolder>(BookmarkDiffCallback()) {
    
    var isEditMode: Boolean = false
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    class BookmarkDiffCallback : DiffUtil.ItemCallback<Bookmark>() {
        override fun areItemsTheSame(oldItem: Bookmark, newItem: Bookmark): Boolean {
            // Since we don't have unique IDs, we use the combination of properties.
            // In a real app, adding a UUID to Bookmark would be better for DiffUtil.
            return oldItem.title == newItem.title && 
                   oldItem.pageIndex == newItem.pageIndex && 
                   oldItem.level == newItem.level
        }

        override fun areContentsTheSame(oldItem: Bookmark, newItem: Bookmark): Boolean {
            return oldItem == newItem
        }
    }

    class BookmarkViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTitle: TextView = view.findViewById(R.id.tvBookmarkTitle)
        val tvPage: TextView = view.findViewById(R.id.tvBookmarkPage)
        val btnMoveUp: ImageButton = view.findViewById(R.id.btnMoveUp)
        val btnMoveDown: ImageButton = view.findViewById(R.id.btnMoveDown)
        val btnMore: ImageButton = view.findViewById(R.id.btnMoreOptions)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BookmarkViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_bookmark, parent, false)
        return BookmarkViewHolder(view)
    }

    override fun onBindViewHolder(holder: BookmarkViewHolder, position: Int) {
        val bookmark = getItem(position)
        holder.tvTitle.text = bookmark.title
        holder.tvPage.text = holder.itemView.context.getString(R.string.page_number_format, bookmark.pageIndex + 1)
        
        val density = holder.itemView.resources.displayMetrics.density
        val defaultPadding = (16 * density).toInt()
        val indent = (bookmark.level * 24 * density).toInt()
        
        holder.itemView.setPadding(defaultPadding + indent, defaultPadding, defaultPadding, defaultPadding)
        
        holder.itemView.setOnClickListener {
            if (!isEditMode) {
                onBookmarkClick(bookmark)
            }
        }

        val editVisibility = if (isEditMode) View.VISIBLE else View.GONE
        holder.btnMoveUp.visibility = editVisibility
        holder.btnMoveDown.visibility = editVisibility
        holder.btnMore.visibility = editVisibility

        holder.btnMoveUp.setOnClickListener { onMoveUpClick(bookmark, holder.bindingAdapterPosition) }
        holder.btnMoveDown.setOnClickListener { onMoveDownClick(bookmark, holder.bindingAdapterPosition) }

        holder.btnMore.setOnClickListener {
            val popup = PopupMenu(holder.itemView.context, holder.btnMore)
            popup.menu.add("Rename")
            popup.menu.add("Delete")
            popup.menu.add("Add Sub-Outline")

            popup.setOnMenuItemClickListener { item ->
                val currentPos = holder.bindingAdapterPosition
                if (currentPos != RecyclerView.NO_POSITION) {
                    when (item.title) {
                        "Rename" -> onEditClick(bookmark, currentPos)
                        "Delete" -> onDeleteClick(bookmark, currentPos)
                        "Add Sub-Outline" -> onAddOutlineClick(bookmark, currentPos)
                    }
                }
                true
            }
            popup.show()
        }
    }
}
