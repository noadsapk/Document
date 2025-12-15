package com.nikhil.document

import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.nikhil.document.tools.MergeFilesActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Date
import java.util.HashSet
import java.util.Locale

class FileListActivity : AppCompatActivity(), FileAdapter.OnFileClickListener {
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: FileAdapter
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private val files = ArrayList<File>()
    private lateinit var tvFolderTitle: TextView
    private var currentFolderPath: String? = null

    // Store cached folders for move operation
    private val allFolders = ArrayList<File>()

    private val supportedExtensions = arrayOf(".pdf", ".txt", ".doc", ".docx", ".ppt", ".pptx")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_file_list)

        tvFolderTitle = findViewById(R.id.tvFolderTitle)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        recyclerView = findViewById(R.id.recyclerFiles)
        recyclerView.layoutManager = LinearLayoutManager(this)
        adapter = FileAdapter(files, this)
        recyclerView.adapter = adapter

        currentFolderPath = intent.getStringExtra("folderPath")
        if (currentFolderPath == null) {
            Toast.makeText(this, "Folder not found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        tvFolderTitle.text = File(currentFolderPath!!).name
        loadFiles(currentFolderPath!!)

        // Preload folders for move operation
        loadAllFolders()

        swipeRefresh.setOnRefreshListener {
            if (currentFolderPath != null) {
                loadFiles(currentFolderPath!!)
                // Refresh folders too
                loadAllFolders()
            } else {
                swipeRefresh.isRefreshing = false
            }
        }
    }

    private fun loadFiles(path: String) {
        files.clear()
        val folder = File(path)
        val list = folder.listFiles()
        if (list != null) {
            val fileList = ArrayList<File>()
            for (f in list) {
                if (f.isFile && isSupportedFile(f)) {
                    fileList.add(f)
                }
            }
            // Sort files alphabetically by name
            fileList.sortBy { it.name.lowercase() }
            files.addAll(fileList)
        }
        adapter.notifyDataSetChanged()
        swipeRefresh.isRefreshing = false
        
        if (files.isEmpty()) {
            Toast.makeText(this, "Folder is empty", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    // Load folders containing supported files AND empty subfolders of the 'Documents' directory
    private fun loadAllFolders() {
        lifecycleScope.launch {
            val foundFolders = withContext(Dispatchers.IO) {
                var root: File? = Environment.getExternalStorageDirectory()
                if (root == null) root = filesDir
                
                val seen = HashSet<String>()
                val results = ArrayList<File>()
                traverseFolders(root, results, seen)
                results
            }
            allFolders.clear()
            allFolders.addAll(foundFolders)
        }
    }

    private fun traverseFolders(dir: File?, foundFolders: MutableList<File>, seen: MutableSet<String>) {
        if (dir == null || !dir.isDirectory) return
        val files = dir.listFiles() ?: return
        
        var hasDoc = false
        val subDirs = ArrayList<File>()
        
        for (f in files) {
            if (f.isFile && isSupportedFile(f)) {
                hasDoc = true
            } else if (f.isDirectory && !f.name.startsWith(".")) {
                subDirs.add(f)
            }
        }

        // Add if contains supported file
        if (hasDoc) {
            if (!seen.contains(dir.absolutePath)) {
                foundFolders.add(dir)
                seen.add(dir.absolutePath)
            }
        }
        
        // Also check if this directory is a sub-directory of "Documents" and add it even if empty or no PDFs
        val documentsPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).absolutePath
        if (dir.absolutePath.startsWith(documentsPath)) {
             if (!seen.contains(dir.absolutePath)) {
                foundFolders.add(dir)
                seen.add(dir.absolutePath)
            }
        }
        
        for (subDir in subDirs) {
            traverseFolders(subDir, foundFolders, seen)
        }
    }
    
    private fun isSupportedFile(file: File): Boolean {
        val name = file.name.lowercase()
        return supportedExtensions.any { name.endsWith(it) }
    }

    override fun onFileClick(file: File) {
        val i = Intent(this, PdfViewerActivity::class.java)
        i.putExtra("pdfPath", file.absolutePath)
        startActivity(i)
    }

    override fun onDelete(file: File) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_title))
            .setMessage(getString(R.string.delete_message, file.name))
            .setPositiveButton(getString(R.string.yes)) { _, _ ->
                if (file.delete()) {
                    Toast.makeText(this, "File deleted", Toast.LENGTH_SHORT).show()
                    loadFiles(currentFolderPath!!)
                } else {
                    Toast.makeText(this, "Failed to delete file", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(getString(R.string.no), null)
            .show()
    }

    override fun onRename(file: File) {
        val input = EditText(this)
        // Try to detect extension
        val name = file.name
        val dotIndex = name.lastIndexOf('.')
        val extension = if (dotIndex != -1) name.substring(dotIndex) else ""
        val nameWithoutExtension = if (dotIndex != -1) name.take(dotIndex) else name
        
        input.setText(nameWithoutExtension)
        
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.rename_title))
            .setView(input)
            .setPositiveButton(getString(R.string.action_save)) { _, _ ->
                var newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    if (extension.isNotEmpty() && !newName.lowercase().endsWith(extension.lowercase())) {
                        newName += extension
                    }
                    val newFile = File(file.parent, newName)
                    if (file.renameTo(newFile)) {
                        Toast.makeText(this, "File renamed", Toast.LENGTH_SHORT).show()
                        loadFiles(currentFolderPath!!)
                    } else {
                        Toast.makeText(this, "Failed to rename", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    override fun onMove(file: File) {
        if (allFolders.isEmpty()) {
            Toast.makeText(this, "Loading folders...", Toast.LENGTH_SHORT).show()
            loadAllFolders()
            return
        }

        // Prepare data for the adapter: "New Folder" + actual folders (sorted alphabetically)
        val folderItems = ArrayList<File?>()
        folderItems.add(null) // Represents "New Folder"
        val sortedFolders = allFolders.sortedBy { it.name.lowercase() }
        folderItems.addAll(sortedFolders)

        val adapter = object : ArrayAdapter<File?>(this, R.layout.item_dialog_move_folder, folderItems) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_dialog_move_folder, parent, false)
                val ivIcon = view.findViewById<ImageView>(R.id.ivIcon)
                val tvName = view.findViewById<TextView>(R.id.tvFolderName)
                
                val item = getItem(position)
                if (item == null) {
                    ivIcon.setImageResource(R.drawable.ic_add_folder)
                    tvName.text = getString(R.string.new_folder)
                } else {
                    ivIcon.setImageResource(R.drawable.ic_folder)
                    tvName.text = item.name
                }
                return view
            }
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Move to Folder")
            .setAdapter(adapter) { _, which ->
                val selectedFolder = folderItems[which]
                
                if (selectedFolder == null) {
                    // "New Folder" clicked
                    showNewFolderDialog(file)
                } else {
                    // Existing folder clicked
                    moveFileTo(file, selectedFolder)
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .create()
            
        dialog.show()
    }
    
    private fun showNewFolderDialog(fileToMove: File) {
        val input = EditText(this)
        input.hint = "Folder Name"
        
        AlertDialog.Builder(this)
            .setTitle("New Folder")
            .setView(input)
            .setPositiveButton("OK") { _, _ ->
                val folderName = input.text.toString().trim()
                if (folderName.isNotEmpty()) {
                    createAndMove(fileToMove, folderName)
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }
    
    private fun createAndMove(file: File, folderName: String) {
        val documentsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val newFolder = File(documentsDir, folderName)
        
        if (!newFolder.exists()) {
            if (newFolder.mkdirs()) {
                 moveFileTo(file, newFolder)
                 // Also refresh our folder list to include this new one
                 loadAllFolders()
            } else {
                Toast.makeText(this, "Failed to create folder", Toast.LENGTH_SHORT).show()
            }
        } else {
             // Folder exists, just move
             moveFileTo(file, newFolder)
        }
    }
    
    private fun moveFileTo(file: File, destDir: File) {
        if (destDir.absolutePath == file.parent) {
            Toast.makeText(this, "File is already in this folder", Toast.LENGTH_SHORT).show()
            return
        }

        val destFile = File(destDir, file.name)
        if (file.renameTo(destFile)) {
            Toast.makeText(this, "File moved", Toast.LENGTH_SHORT).show()
            loadFiles(currentFolderPath!!)
        } else {
            // Fallback copy-delete
             try {
                 FileInputStream(file).use { input ->
                     FileOutputStream(destFile).use { output ->
                         input.copyTo(output)
                     }
                 }
                 if (file.delete()) {
                     Toast.makeText(this, "File moved", Toast.LENGTH_SHORT).show()
                     loadFiles(currentFolderPath!!)
                 } else {
                     Toast.makeText(this, "Copied but failed to delete original", Toast.LENGTH_SHORT).show()
                 }
             } catch (e: Exception) {
                 e.printStackTrace()
                 Toast.makeText(this, "Failed to move file", Toast.LENGTH_SHORT).show()
             }
        }
    }

    override fun onShare(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "${packageName}.provider", file)
            val intent = Intent(Intent.ACTION_SEND)
            
            val name = file.name.lowercase()
            when {
                name.endsWith(".txt") -> intent.type = "text/plain"
                name.endsWith(".pdf") -> intent.type = "application/pdf"
                name.endsWith(".doc") || name.endsWith(".docx") -> intent.type = "application/msword"
                name.endsWith(".ppt") || name.endsWith(".pptx") -> intent.type = "application/vnd.ms-powerpoint"
                else -> intent.type = "*/*"
            }
            
            intent.putExtra(Intent.EXTRA_STREAM, uri)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, "Share File"))
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Failed to share file: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onShowPath(file: File) {
        AlertDialog.Builder(this)
            .setTitle("File Path")
            .setMessage(file.absolutePath)
            .setPositiveButton(getString(R.string.action_ok), null)
            .show()
    }
    
    override fun onProperty(file: File) {
        lifecycleScope.launch(Dispatchers.IO) {
            val name = file.name
            val lowerName = name.lowercase()
            val type = when {
                lowerName.endsWith(".pdf") -> "PDF Document"
                lowerName.endsWith(".txt") -> "Text File"
                lowerName.endsWith(".doc") || lowerName.endsWith(".docx") -> "Word Document"
                lowerName.endsWith(".ppt") || lowerName.endsWith(".pptx") -> "Presentation"
                else -> "File"
            }
            
            val sizeInBytes = file.length()
            val size = when {
                sizeInBytes < 1024 -> "$sizeInBytes B"
                sizeInBytes < 1024 * 1024 -> "${sizeInBytes / 1024} KB"
                else -> String.format(Locale.getDefault(), "%.2f MB", sizeInBytes / (1024.0 * 1024.0))
            }
            
            var width = "N/A"
            var height = "N/A"
            var security = "No Protection"
            
            if (lowerName.endsWith(".pdf")) {
                try {
                    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    val renderer = PdfRenderer(pfd)
                    if (renderer.pageCount > 0) {
                         val page = renderer.openPage(0)
                         width = "${page.width} pt"
                         height = "${page.height} pt"
                         page.close()
                    }
                    renderer.close()
                    pfd.close()
                } catch (_: SecurityException) {
                     security = "Encrypted / Password Protected"
                } catch (e: Exception) {
                     e.printStackTrace()
                }
            }
            
            val details = StringBuilder()
            details.append("Name: ${name.substringBeforeLast('.')}\n")
            details.append("Type: $type\n")
            details.append("Size: $size\n")
            if (lowerName.endsWith(".pdf")) {
                details.append("Page Width: $width\n")
                details.append("Page Height: $height\n")
                details.append("Security: $security\n")
            }
            details.append("Last Modified: ${Date(file.lastModified())}")
            
            withContext(Dispatchers.Main) {
                AlertDialog.Builder(this@FileListActivity)
                    .setTitle("Properties")
                    .setMessage(details.toString())
                    .setPositiveButton("OK", null)
                    .show()
            }
        }
    }

    override fun onSendToMerge(file: File) {
        if (!file.name.lowercase().endsWith(".pdf")) {
            Toast.makeText(this, "Only PDF files can be merged", Toast.LENGTH_SHORT).show()
            return
        }
        
        // Add to pending list
        if (!MergeFilesActivity.pendingFiles.contains(file)) {
            MergeFilesActivity.pendingFiles.add(file)
            Toast.makeText(this, "Added to Merge List", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "File already in Merge List", Toast.LENGTH_SHORT).show()
        }
    }
}