package com.nikhil.document.tools

import com.nikhil.document.R
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class MergeFilesActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var btnMerge: Button
    private lateinit var btnAddFile: FloatingActionButton
    private lateinit var tvEmptyMessage: TextView
    private lateinit var adapter: MergeAdapter
    private val filesToMerge = ArrayList<File>()

    companion object {
        val pendingFiles = ArrayList<File>()
    }

    private val addFileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                val file = copyContentUriToCache(uri)
                if (file != null) {
                    filesToMerge.add(file)
                    adapter.notifyItemInserted(filesToMerge.size - 1)
                    updateEmptyState()
                    Toast.makeText(this, "File Added", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Failed to load file", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_merge_files)

        // Initialize PDFBox
        PDFBoxResourceLoader.init(applicationContext)

        // Load pending files
        filesToMerge.clear()
        filesToMerge.addAll(pendingFiles)

        recyclerView = findViewById(R.id.recyclerViewMerge)
        btnMerge = findViewById(R.id.btnMerge)
        btnAddFile = findViewById(R.id.btnAddFile)
        tvEmptyMessage = findViewById(R.id.tvEmptyMessage)
        
        updateEmptyState()

        // Setup Drag and Drop and Swipe to Remove
        val itemTouchHelperCallback = object : ItemTouchHelper.Callback() {
            override fun getMovementFlags(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ): Int {
                val dragFlags = ItemTouchHelper.UP or ItemTouchHelper.DOWN
                val swipeFlags = ItemTouchHelper.START or ItemTouchHelper.END
                return makeMovementFlags(dragFlags, swipeFlags)
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val fromPos = viewHolder.bindingAdapterPosition
                val toPos = target.bindingAdapterPosition
                adapter.moveItem(fromPos, toPos)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val position = viewHolder.bindingAdapterPosition
                adapter.removeItem(position)
                updateEmptyState()
                Toast.makeText(this@MergeFilesActivity, "File removed from merge list", Toast.LENGTH_SHORT).show()
            }
            
            override fun isLongPressDragEnabled(): Boolean {
                return false
            }
        }
        
        val itemTouchHelper = ItemTouchHelper(itemTouchHelperCallback)
        itemTouchHelper.attachToRecyclerView(recyclerView)

        adapter = MergeAdapter(filesToMerge, lifecycleScope,
            onStartDrag = { viewHolder ->
                itemTouchHelper.startDrag(viewHolder)
            },
            onItemRemoved = {
                updateEmptyState()
            }
        )
        
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        btnMerge.setOnClickListener {
            mergeFiles()
        }
        
        btnAddFile.setOnClickListener {
            openFilePicker()
        }
    }
    
    private fun openFilePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
        }
        addFileLauncher.launch(intent)
    }
    
    private fun copyContentUriToCache(uri: Uri): File? {
        try {
            val contentResolver = applicationContext.contentResolver
            val fileName = getFileName(uri)
            
            val cacheFile = File(cacheDir, fileName)
            val inputStream = contentResolver.openInputStream(uri) ?: return null
            val outputStream = FileOutputStream(cacheFile)
            
            inputStream.copyTo(outputStream)
            
            inputStream.close()
            outputStream.close()
            
            return cacheFile
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }
    
    private fun getFileName(uri: Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            val cursor = contentResolver.query(uri, null, null, null, null)
            cursor.use {
                if (it != null && it.moveToFirst()) {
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
        return result ?: "document.pdf"
    }
    
    private fun updateEmptyState() {
        if (filesToMerge.isEmpty()) {
            tvEmptyMessage.visibility = View.VISIBLE
            recyclerView.visibility = View.GONE
            btnMerge.isEnabled = false
        } else {
            tvEmptyMessage.visibility = View.GONE
            recyclerView.visibility = View.VISIBLE
            btnMerge.isEnabled = true
        }
    }
    
    override fun onPause() {
        super.onPause()
        // Sync changes back to pendingFiles so they persist if user comes back
        pendingFiles.clear()
        pendingFiles.addAll(filesToMerge)
    }

    private fun mergeFiles() {
        if (filesToMerge.size < 2) {
            Toast.makeText(this, "Need at least 2 files to merge", Toast.LENGTH_SHORT).show()
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val merger = PDFMergerUtility()
                
                // Destination folder "Merged File" in Documents
                val documentsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                val mergedFolder = File(documentsDir, "Merged File")
                if (!mergedFolder.exists()) {
                    if (!mergedFolder.mkdirs()) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@MergeFilesActivity, "Could not create folder", Toast.LENGTH_SHORT).show()
                        }
                        return@launch
                    }
                }

                // Output file
                val timeStamp = System.currentTimeMillis()
                val destFile = File(mergedFolder, "Merged_$timeStamp.pdf")
                merger.destinationFileName = destFile.absolutePath

                for (file in filesToMerge) {
                    merger.addSource(file)
                }

                merger.mergeDocuments(null)

                // Clear the pending list after successful merge
                pendingFiles.clear()

                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MergeFilesActivity, "Files Merged Successfully!", Toast.LENGTH_SHORT).show()
                    finish()
                }

            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MergeFilesActivity, "Merge Failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
