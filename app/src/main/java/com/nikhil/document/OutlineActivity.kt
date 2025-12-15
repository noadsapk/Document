package com.nikhil.document

import android.content.Intent
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.shockwave.pdfium.PdfDocument
import com.shockwave.pdfium.PdfiumCore
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitWidthDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import java.io.File
import java.io.IOException

class OutlineActivity : AppCompatActivity() {

    private lateinit var rvOutline: RecyclerView
    private lateinit var adapter: BookmarkAdapter
    private lateinit var btnAddBookmark: Button
    private lateinit var btnEditOutline: Button
    private lateinit var tvEmptyOutline: TextView
    private val bookmarks = mutableListOf<Bookmark>()
    private var pdfPath: String = ""
    private var isModified = false
    private var pdDocument: PDDocument? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_outline)
        
        PDFBoxResourceLoader.init(applicationContext)

        rvOutline = findViewById(R.id.rvOutline)
        btnAddBookmark = findViewById(R.id.btnAddBookmark)
        btnEditOutline = findViewById(R.id.btnEditOutline)
        tvEmptyOutline = findViewById(R.id.tvEmptyOutline)

        pdfPath = intent.getStringExtra("pdfPath") ?: ""
        
        adapter = BookmarkAdapter(
            onBookmarkClick = { bookmark ->
                if (!adapter.isEditMode) {
                    val resultIntent = Intent()
                    resultIntent.putExtra("targetPage", bookmark.pageIndex)
                    setResult(RESULT_OK, resultIntent)
                    finish()
                }
            },
            onEditClick = { bookmark, position ->
                showEditDialog(bookmark, position)
            },
            onDeleteClick = { bookmark, position ->
                showDeleteConfirmation(bookmark, position)
            },
            onAddOutlineClick = { bookmark, _ ->
                showAddSubBookmarkDialog(bookmark)
            },
            onMoveUpClick = { bookmark, _ ->
                lifecycleScope.launch(Dispatchers.IO) {
                    if (movePdfBookmarkUpInMemo(bookmark.title)) {
                        withContext(Dispatchers.Main) {
                            refreshListFromMemory()
                            Toast.makeText(this@OutlineActivity, getString(R.string.msg_moved_up), Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@OutlineActivity, getString(R.string.error_move_up), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
            onMoveDownClick = { bookmark, _ ->
                lifecycleScope.launch(Dispatchers.IO) {
                    if (movePdfBookmarkDownInMemo(bookmark.title)) {
                        withContext(Dispatchers.Main) {
                            refreshListFromMemory()
                            Toast.makeText(this@OutlineActivity, getString(R.string.msg_moved_down), Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@OutlineActivity, getString(R.string.error_move_down), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        )
        rvOutline.layoutManager = LinearLayoutManager(this)
        rvOutline.adapter = adapter

        btnAddBookmark.setOnClickListener {
            showAddBookmarkDialog()
        }

        btnEditOutline.setOnClickListener {
            if (!adapter.isEditMode) {
                // Enter Edit Mode
                startEditing()
            } else {
                // Exit Edit Mode (Save)
                finishEditing()
            }
        }

        loadTableOfContents()
    }
    
    private fun updateEmptyState() {
        if (bookmarks.isEmpty()) {
            tvEmptyOutline.visibility = View.VISIBLE
            rvOutline.visibility = View.GONE
        } else {
            tvEmptyOutline.visibility = View.GONE
            rvOutline.visibility = View.VISIBLE
        }
    }

    private fun startEditing() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Load the document into memory for editing
                val file = File(pdfPath)
                pdDocument = PDDocument.load(file)
                isModified = false
                
                withContext(Dispatchers.Main) {
                    adapter.isEditMode = true
                    btnEditOutline.text = getString(R.string.action_done)
                    btnAddBookmark.visibility = View.VISIBLE
                    adapter.notifyDataSetChanged()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@OutlineActivity, getString(R.string.error_prepare_edit), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun finishEditing() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                if (pdDocument != null && isModified) {
                    pdDocument?.save(File(pdfPath))
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@OutlineActivity, getString(R.string.msg_changes_saved), Toast.LENGTH_SHORT).show()
                    }
                }
                pdDocument?.close()
                pdDocument = null
                
                withContext(Dispatchers.Main) {
                    adapter.isEditMode = false
                    btnEditOutline.text = getString(R.string.action_edit)
                    btnAddBookmark.visibility = View.GONE
                    adapter.notifyDataSetChanged()
                    
                    // Reload from disk to ensure consistency
                    loadTableOfContents()
                }
                
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@OutlineActivity, getString(R.string.error_save_changes), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    
    override fun onBackPressed() {
        if (adapter.isEditMode) {
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.title_discard_changes))
                .setMessage(getString(R.string.msg_discard_changes))
                .setPositiveButton(getString(R.string.action_discard)) { _, _ ->
                    lifecycleScope.launch(Dispatchers.IO) {
                        try {
                            pdDocument?.close()
                            pdDocument = null
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                        withContext(Dispatchers.Main) {
                            super.onBackPressed()
                        }
                    }
                }
                .setNegativeButton(getString(R.string.action_cancel), null)
                .show()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                pdDocument?.close()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun loadTableOfContents() {
        if (pdfPath.isEmpty()) return

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Use Pdfium for reading the initial TOC as it was before
                val pdfiumCore = PdfiumCore(this@OutlineActivity)
                val fileDescriptor = ParcelFileDescriptor.open(File(pdfPath), ParcelFileDescriptor.MODE_READ_ONLY)
                val pdfDocument = pdfiumCore.newDocument(fileDescriptor)
                
                val tableOfContents = pdfiumCore.getTableOfContents(pdfDocument)
                
                withContext(Dispatchers.Main) {
                    bookmarks.clear()
                    if (tableOfContents.isNotEmpty()) {
                         flattenBookmarks(tableOfContents, 0)
                    }
                    adapter.submitList(ArrayList(bookmarks))
                    updateEmptyState()
                }
                
                // Clean up
                pdfiumCore.closeDocument(pdfDocument)
                fileDescriptor.close()
                
            } catch (e: IOException) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@OutlineActivity, getString(R.string.error_load_outline), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    
    // Helper to refresh list from the in-memory PDDocument
    private fun refreshListFromMemory() {
        if (pdDocument == null) return
        
        val newBookmarks = mutableListOf<Bookmark>()
        val outline = pdDocument!!.documentCatalog.documentOutline
        if (outline != null) {
            flattenPDOutlineToList(outline, 0, newBookmarks)
        }
        
        lifecycleScope.launch(Dispatchers.Main) {
            bookmarks.clear()
            bookmarks.addAll(newBookmarks)
            adapter.submitList(ArrayList(bookmarks))
            updateEmptyState()
        }
    }

    private fun flattenPDOutlineToList(node: PDOutlineNode, level: Int, list: MutableList<Bookmark>) {
        var current: PDOutlineItem? = node.firstChild
        while (current != null) {
            // Calculate page index if possible
            var pageIndex = -1
            try {
                // Destination might be null or page might be null
                val dest = current.destination
                if (dest is com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination) {
                     val page = dest.page
                     if (page != null) {
                         pageIndex = pdDocument!!.pages.indexOf(page)
                     }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            
            list.add(Bookmark(current.title, pageIndex, level))
            flattenPDOutlineToList(current, level + 1, list)
            current = current.nextSibling
        }
    }
    
    private fun flattenBookmarks(list: List<PdfDocument.Bookmark>, level: Int) {
        for (item in list) {
            bookmarks.add(Bookmark(item.title, item.pageIdx.toInt(), level))
            if (item.hasChildren()) {
                flattenBookmarks(item.children, level + 1)
            }
        }
    }

    private fun showAddBookmarkDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_bookmark, null)
        val etTitle = view.findViewById<EditText>(R.id.etBookmarkTitle)
        val etPage = view.findViewById<EditText>(R.id.etBookmarkPage)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.title_add_bookmark))
            .setView(view)
            .setPositiveButton(getString(R.string.action_add)) { _, _ ->
                val title = etTitle.text.toString()
                val pageStr = etPage.text.toString()

                if (title.isNotEmpty() && pageStr.isNotEmpty()) {
                    val pageIndex = pageStr.toIntOrNull()?.minus(1)
                    if (pageIndex != null && pageIndex >= 0) {
                        lifecycleScope.launch(Dispatchers.IO) {
                            if (addPdfBookmarkInMemo(title, pageIndex)) {
                                refreshListFromMemory()
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(this@OutlineActivity, getString(R.string.msg_bookmark_added), Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(this@OutlineActivity, getString(R.string.error_add_bookmark), Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    } else {
                         Toast.makeText(this, getString(R.string.error_invalid_page), Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }
    
    private fun showAddSubBookmarkDialog(parentBookmark: Bookmark) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_bookmark, null)
        val etTitle = view.findViewById<EditText>(R.id.etBookmarkTitle)
        val etPage = view.findViewById<EditText>(R.id.etBookmarkPage)
        
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.title_add_sub_bookmark, parentBookmark.title))
            .setView(view)
            .setPositiveButton(getString(R.string.action_add)) { _, _ ->
                val title = etTitle.text.toString()
                val pageStr = etPage.text.toString()

                if (title.isNotEmpty() && pageStr.isNotEmpty()) {
                    val pageIndex = pageStr.toIntOrNull()?.minus(1)
                    if (pageIndex != null && pageIndex >= 0) {
                        lifecycleScope.launch(Dispatchers.IO) {
                            if (addPdfSubBookmarkInMemo(parentBookmark.title, title, pageIndex)) {
                                refreshListFromMemory()
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(this@OutlineActivity, getString(R.string.msg_sub_bookmark_added), Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(this@OutlineActivity, getString(R.string.error_add_sub_bookmark), Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    } else {
                         Toast.makeText(this, getString(R.string.error_invalid_page), Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun addPdfBookmarkInMemo(title: String, pageIndex: Int): Boolean {
        if (pdDocument == null) return false
        return try {
            val document = pdDocument!!
            var outline = document.documentCatalog.documentOutline
            if (outline == null) {
                outline = PDDocumentOutline()
                document.documentCatalog.documentOutline = outline
            }

            val pages = document.pages
            if (pageIndex < pages.count) {
                val pageDestination = PDPageFitWidthDestination()
                pageDestination.page = pages[pageIndex]

                val bookmarkItem = PDOutlineItem()
                bookmarkItem.destination = pageDestination
                bookmarkItem.title = title
                
                outline.addLast(bookmarkItem)
                isModified = true
                true
            } else {
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
    
    private fun addPdfSubBookmarkInMemo(parentTitle: String, title: String, pageIndex: Int): Boolean {
        if (pdDocument == null) return false
        return try {
            val document = pdDocument!!
            val outline = document.documentCatalog.documentOutline
            
            if (outline != null) {
                val parentNode = findBookmark(outline, parentTitle)
                if (parentNode != null) {
                    val pages = document.pages
                    if (pageIndex < pages.count) {
                        val pageDestination = PDPageFitWidthDestination()
                        pageDestination.page = pages[pageIndex]

                        val bookmarkItem = PDOutlineItem()
                        bookmarkItem.destination = pageDestination
                        bookmarkItem.title = title
                        
                        parentNode.addLast(bookmarkItem)
                        isModified = true
                        true
                    } else {
                        false
                    }
                } else {
                    false
                }
            } else {
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun showEditDialog(bookmark: Bookmark, position: Int) {
        val input = EditText(this)
        input.setText(bookmark.title)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.title_edit_bookmark))
            .setView(input)
            .setPositiveButton(getString(R.string.action_save)) { _, _ ->
                val newTitle = input.text.toString()
                if (newTitle.isNotEmpty()) {
                    lifecycleScope.launch(Dispatchers.IO) {
                        if (updatePdfBookmarkInMemo(bookmark.title, newTitle)) {
                             refreshListFromMemory()
                             withContext(Dispatchers.Main) {
                                 Toast.makeText(this@OutlineActivity, getString(R.string.msg_bookmark_updated), Toast.LENGTH_SHORT).show()
                             }
                        } else {
                             withContext(Dispatchers.Main) {
                                 Toast.makeText(this@OutlineActivity, getString(R.string.error_update_bookmark), Toast.LENGTH_SHORT).show()
                             }
                        }
                    }
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun updatePdfBookmarkInMemo(oldTitle: String, newTitle: String): Boolean {
        if (pdDocument == null) return false
        return try {
            val document = pdDocument!!
            val outline = document.documentCatalog.documentOutline
            
            if (outline != null) {
                if (findAndRenameBookmark(outline, oldTitle, newTitle)) {
                    isModified = true
                    true
                } else {
                    false
                }
            } else {
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun showDeleteConfirmation(bookmark: Bookmark, position: Int) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.title_delete_bookmark))
            .setMessage(getString(R.string.msg_delete_bookmark, bookmark.title))
            .setPositiveButton(getString(R.string.action_delete)) { _, _ ->
                lifecycleScope.launch(Dispatchers.IO) {
                    if (deletePdfBookmarkInMemo(bookmark.title)) {
                        refreshListFromMemory()
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@OutlineActivity, getString(R.string.msg_bookmark_deleted), Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@OutlineActivity, getString(R.string.error_delete_bookmark), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun deletePdfBookmarkInMemo(title: String): Boolean {
        if (pdDocument == null) return false
        return try {
            val document = pdDocument!!
            val outline = document.documentCatalog.documentOutline
            
            if (outline != null) {
                if (findAndDeleteBookmark(outline, title)) {
                    isModified = true
                    true
                } else {
                    false
                }
            } else {
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
    
    private fun movePdfBookmarkUpInMemo(title: String): Boolean {
        if (pdDocument == null) return false
        return try {
            val document = pdDocument!!
            val outline = document.documentCatalog.documentOutline
            
            if (outline != null) {
                if (findAndMoveUp(outline, title)) {
                    isModified = true
                    true
                } else {
                    false
                }
            } else {
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun movePdfBookmarkDownInMemo(title: String): Boolean {
        if (pdDocument == null) return false
        return try {
            val document = pdDocument!!
            val outline = document.documentCatalog.documentOutline
            
            if (outline != null) {
                if (findAndMoveDown(outline, title)) {
                    isModified = true
                    true
                } else {
                    false
                }
            } else {
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    // Reuse existing finder methods as they work on nodes
    private fun findBookmark(node: PDOutlineNode, title: String): PDOutlineItem? {
        var current: PDOutlineItem? = node.firstChild
        while (current != null) {
            if (current.title == title) {
                return current
            }
            val found = findBookmark(current, title)
            if (found != null) return found
            
            current = current.nextSibling
        }
        return null
    }

    private fun findAndRenameBookmark(node: PDOutlineNode, oldTitle: String, newTitle: String): Boolean {
        var current: PDOutlineItem? = node.firstChild
        while (current != null) {
            if (current.title == oldTitle) {
                current.title = newTitle
                return true
            }
            if (findAndRenameBookmark(current, oldTitle, newTitle)) {
                return true
            }
            current = current.nextSibling
        }
        return false
    }

    private fun findAndDeleteBookmark(node: PDOutlineNode, title: String): Boolean {
        if (OutlineHelper.removeChild(node, title)) {
            return true
        }
        
        var current: PDOutlineItem? = node.firstChild
        while (current != null) {
            if (findAndDeleteBookmark(current, title)) {
                return true
            }
            current = current.nextSibling
        }
        return false
    }

    private fun findAndMoveUp(node: PDOutlineNode, title: String): Boolean {
        if (OutlineHelper.moveUp(node, title)) {
            return true
        }
        
        var current: PDOutlineItem? = node.firstChild
        while (current != null) {
            if (findAndMoveUp(current, title)) {
                return true
            }
            current = current.nextSibling
        }
        return false
    }

    private fun findAndMoveDown(node: PDOutlineNode, title: String): Boolean {
        if (OutlineHelper.moveDown(node, title)) {
            return true
        }
        
        var current: PDOutlineItem? = node.firstChild
        while (current != null) {
            if (findAndMoveDown(current, title)) {
                return true
            }
            current = current.nextSibling
        }
        return false
    }
}
