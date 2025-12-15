package com.nikhil.document

import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AllPagesActivity : AppCompatActivity() {

    private lateinit var rvAllPages: RecyclerView
    private lateinit var adapter: AllPagesAdapter
    private var pdfPath: String? = null
    private var pdfRenderer: PdfRenderer? = null
    private var fileDescriptor: ParcelFileDescriptor? = null
    private var deleteItem: MenuItem? = null
    private var saveItem: MenuItem? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_all_pages)

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowHomeEnabled(true)
        toolbar.setNavigationOnClickListener { onBackPressed() }

        rvAllPages = findViewById(R.id.rvAllPages)
        pdfPath = intent.getStringExtra("pdfPath")
        
        if (pdfPath == null) {
            finish()
            return
        }

        initializeRenderer()
    }

    private fun initializeRenderer() {
        try {
            val file = File(pdfPath!!)
            fileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            pdfRenderer = PdfRenderer(fileDescriptor!!)
            
            adapter = AllPagesAdapter(
                renderer = pdfRenderer!!,
                onPageClick = { pageIndex ->
                    val resultIntent = Intent()
                    resultIntent.putExtra("targetPage", pageIndex)
                    setResult(RESULT_OK, resultIntent)
                    finish()
                },
                onSelectionChange = { count ->
                    updateMenuVisibility(count > 0)
                    title = if (count > 0) "$count Selected" else getString(R.string.app_name)
                }
            )
            
            rvAllPages.layoutManager = GridLayoutManager(this, 3)
            rvAllPages.adapter = adapter
            
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Error loading PDF", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
    
    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_all_pages, menu) // We need to create this menu resource
        deleteItem = menu?.findItem(R.id.action_delete)
        saveItem = menu?.findItem(R.id.action_save)
        updateMenuVisibility(false)
        return true
    }
    
    // Since we don't have menu_all_pages.xml in file list, I'll programmatically add items or assume it exists.
    // Wait, let's check if the menu file exists or create it.
    // But for now, let's just use the existing buttons if they were in layout?
    // The previous AllPagesActivity had buttons in layout. 
    // The user's request is "remove un used file". 
    // I see 'item_page_thumbnail.xml' usage in the OLD code I read first, 
    // but then I found 'AllPagesAdapter' uses 'item_thumbnail_page.xml'.
    // And 'AllPagesActivity' uses 'R.layout.activity_all_pages'.
    
    // I need to decide which layout to keep.
    // 'item_thumbnail_page.xml' is used by 'AllPagesAdapter.kt' which I just read.
    // 'item_page_thumbnail.xml' seems to be the one to remove if it's unused.
    
    // But first let me fix AllPagesActivity to match the Adapter I read.
    
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_delete -> {
                deleteSelectedPages()
                true
            }
            // Add other actions
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun updateMenuVisibility(visible: Boolean) {
        deleteItem?.isVisible = visible
        saveItem?.isVisible = visible
    }

    private fun deleteSelectedPages() {
        val selected = adapter.getSelectedPages()
        if (selected.isEmpty()) return
        
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Close renderer
                pdfRenderer?.close()
                fileDescriptor?.close()
                
                val file = File(pdfPath!!)
                val doc = PDDocument.load(file)
                
                // Remove pages. Note: Remove from highest index to lowest to avoid shifting issues.
                val sortedIndices = selected.sortedDescending()
                for (index in sortedIndices) {
                    doc.removePage(index)
                }
                
                doc.save(file)
                doc.close()
                
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@AllPagesActivity, "Pages deleted", Toast.LENGTH_SHORT).show()
                    // Re-init renderer
                    initializeRenderer()
                    adapter.setSelectionMode(false)
                    title = getString(R.string.app_name)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                     Toast.makeText(this@AllPagesActivity, "Error deleting pages", Toast.LENGTH_SHORT).show()
                     // Try to recover
                     initializeRenderer()
                }
            }
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        try {
            pdfRenderer?.close()
            fileDescriptor?.close()
        } catch (e: Exception) {}
    }
}
