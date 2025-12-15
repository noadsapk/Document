package com.nikhil.document.tools

import com.nikhil.document.R
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.textfield.TextInputEditText
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.math.max

class ResizeFileActivity : AppCompatActivity() {

    private lateinit var ivSelectFile: ImageView
    private lateinit var tvSelectedFile: TextView
    private lateinit var etTargetSize: TextInputEditText
    private lateinit var btnResize: Button
    private lateinit var rvFiles: RecyclerView
    private lateinit var filesAdapter: FilesAdapter

    private var selectedFiles: MutableList<Uri> = mutableListOf()

    private val pickFileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val data = result.data
            val uris = mutableListOf<Uri>()

            if (data?.clipData != null) {
                val count = data.clipData!!.itemCount
                for (i in 0 until count) {
                    uris.add(data.clipData!!.getItemAt(i).uri)
                }
            } else if (data?.data != null) {
                uris.add(data.data!!)
            }

            if (uris.isNotEmpty()) {
                selectedFiles.addAll(uris)
                updateUI()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_resize_file)

        PDFBoxResourceLoader.init(applicationContext)

        ivSelectFile = findViewById(R.id.ivSelectFile)
        tvSelectedFile = findViewById(R.id.tvSelectedFile)
        etTargetSize = findViewById(R.id.etTargetSize)
        btnResize = findViewById(R.id.btnResize)
        rvFiles = findViewById(R.id.rvFiles)

        filesAdapter = FilesAdapter(selectedFiles) { uri, view ->
            showFileOptions(uri, view)
        }
        rvFiles.layoutManager = LinearLayoutManager(this)
        rvFiles.adapter = filesAdapter

        ivSelectFile.setOnClickListener {
            openFilePicker()
        }

        btnResize.setOnClickListener {
            resizeFiles()
        }
    }

    private fun updateUI() {
        if (selectedFiles.isNotEmpty()) {
            rvFiles.visibility = View.VISIBLE
            tvSelectedFile.visibility = View.GONE // Hide the simple text view
            filesAdapter.notifyDataSetChanged()
        } else {
            rvFiles.visibility = View.GONE
            tvSelectedFile.visibility = View.GONE
        }
    }

    private fun showFileOptions(uri: Uri, view: View) {
        val popup = PopupMenu(this, view)
        popup.menu.add("Remove")
        popup.setOnMenuItemClickListener { item ->
            if (item.title == "Remove") {
                val index = selectedFiles.indexOf(uri)
                if (index != -1) {
                    selectedFiles.removeAt(index)
                    filesAdapter.notifyItemRemoved(index)
                    if (selectedFiles.isEmpty()) {
                        updateUI()
                    }
                }
            }
            true
        }
        popup.show()
    }

    private fun openFilePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        pickFileLauncher.launch(intent)
    }

    private fun getFileName(uri: Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) {
                        result = cursor.getString(index)
                    }
                }
            }
        }
        if (result == null) {
            uri.path?.let { path ->
                val cut = path.lastIndexOf('/')
                result = if (cut != -1) {
                    path.substring(cut + 1)
                } else {
                    path
                }
            }
        }
        return result ?: getString(R.string.default_filename)
    }
    
    private fun getFileSize(uri: Uri): String {
        var size: Long = 0
        val cursor = contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                val sizeIndex = it.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex != -1) {
                    size = it.getLong(sizeIndex)
                }
            }
        }
        val kb = size / 1024
        return if (kb > 1024) {
            String.format(Locale.getDefault(), "%.2f MB", kb / 1024.0)
        } else {
            "$kb KB"
        }
    }

    private fun resizeFiles() {
        if (selectedFiles.isEmpty()) {
            Toast.makeText(this, getString(R.string.msg_select_file_first), Toast.LENGTH_SHORT).show()
            return
        }

        val targetSizeStr = etTargetSize.text.toString()
        if (targetSizeStr.isEmpty()) {
            Toast.makeText(this, getString(R.string.msg_enter_target_size), Toast.LENGTH_SHORT).show()
            return
        }

        val targetSizeKB = targetSizeStr.toLongOrNull()
        if (targetSizeKB == null || targetSizeKB <= 0) {
            Toast.makeText(this, getString(R.string.msg_invalid_target_size), Toast.LENGTH_SHORT).show()
            return
        }

        btnResize.isEnabled = false
        btnResize.text = getString(R.string.resizing)

        lifecycleScope.launch(Dispatchers.IO) {
            var successCount = 0
            val totalFiles = selectedFiles.size

            for ((index, uri) in selectedFiles.withIndex()) {
                withContext(Dispatchers.Main) {
                    val progressText = "Resizing ${index + 1}/$totalFiles..."
                    btnResize.text = progressText
                }

                try {
                    processSingleFile(uri, targetSizeKB)
                    successCount++
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            withContext(Dispatchers.Main) {
                btnResize.isEnabled = true
                btnResize.text = getString(R.string.resize)
                Toast.makeText(this@ResizeFileActivity, "Processed $successCount/$totalFiles files", Toast.LENGTH_LONG).show()
                if (successCount > 0) {
                    finish()
                }
            }
        }
    }

    private fun processSingleFile(uri: Uri, targetSizeKB: Long) {
        val fileName = getFileName(uri)
        val inputStream = contentResolver.openInputStream(uri) ?: return
        
        val sourceDoc = PDDocument.load(inputStream)
        val renderer = PDFRenderer(sourceDoc)
        
        val newDoc = PDDocument()
        val pageCount = sourceDoc.numberOfPages
        
        // Calculate budget per page in bytes
        val totalBudgetBytes = targetSizeKB * 1024L
        
        // Estimate overhead for PDF structure.
        // 3KB fixed + 500 bytes per page approx overhead
        val estimatedStructureOverhead = 3072L + (500L * pageCount)
        val totalImageBudgetBytes = totalBudgetBytes - estimatedStructureOverhead
        
        // Track remaining budget for dynamic allocation
        var remainingImageBudget = totalImageBudgetBytes

        for (i in 0 until pageCount) {
            val pagesLeft = pageCount - i
            val budgetForThisPage = if (remainingImageBudget > 0) {
                remainingImageBudget / pagesLeft
            } else {
                0L
            }

            // Absolute minimum to avoid empty files
            val effectivePageBudget = max(budgetForThisPage, 4096L) // 4KB min

            // Start DPI: Be more optimistic to avoid low res
            var currentDpi = when {
                effectivePageBudget > 100 * 1024 -> 200f
                effectivePageBudget > 50 * 1024 -> 150f
                effectivePageBudget > 20 * 1024 -> 120f
                else -> 96f
            }
            
            var bitmap = renderer.renderImageWithDPI(i, currentDpi, ImageType.RGB)
            
            val stream = ByteArrayOutputStream()
            var quality = 80
            
            // If budget is extremely tight, start lower
            if (effectivePageBudget < 20 * 1024) quality = 70
            
            while (true) {
                stream.reset()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
                val size = stream.size()
                
                if (size <= effectivePageBudget) {
                    break 
                }
                
                // Break if quality is too low
                if (quality <= 10 && currentDpi < 20f) {
                    break
                }
                
                if (quality > 35) {
                    quality -= 5 // Finer steps
                } else {
                    // Quality is low, reduce DPI
                    val newDpi = currentDpi * 0.85f // Gentler scaling
                    if (newDpi < 10f) break
                    
                    bitmap.recycle()
                    currentDpi = newDpi
                    bitmap = renderer.renderImageWithDPI(i, currentDpi, ImageType.RGB)
                    quality = 80 // Reset quality for new DPI
                }
            }
            
            // Update remaining budget
            remainingImageBudget -= stream.size()

            // Add to new PDF
            val originalPage = sourceDoc.getPage(i)
            val mediaBox = originalPage.mediaBox ?: PDRectangle.A4
            
            val newPage = PDPage(mediaBox)
            newDoc.addPage(newPage)
            
            val contentStream = PDPageContentStream(newDoc, newPage)
            
            // Pass ".jpg" in the name to hint JPEG format to PDFBox
            val pdImage = PDImageXObject.createFromByteArray(newDoc, stream.toByteArray(), "page_$i.jpg")
            
            contentStream.drawImage(pdImage, 0f, 0f, mediaBox.width, mediaBox.height)
            contentStream.close()
            
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
        
        sourceDoc.close()
        inputStream.close()
        
        val documentsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val resizedFolder = File(documentsDir, "Resized Files")
        if (!resizedFolder.exists()) {
            resizedFolder.mkdirs()
        }
        
        val timeStamp = System.currentTimeMillis()
        // Use original filename prefix but make sure it's unique
        val nameWithoutExt = if (fileName.lowercase().endsWith(".pdf")) {
            fileName.dropLast(4)
        } else {
            fileName
        }
        
        val outputFile = File(resizedFolder, "Resized_${nameWithoutExt}_$timeStamp.pdf")
        
        newDoc.save(outputFile)
        newDoc.close()
    }

    inner class FilesAdapter(
        private val files: List<Uri>,
        private val onMoreClick: (Uri, View) -> Unit
    ) : RecyclerView.Adapter<FilesAdapter.FileViewHolder>() {

        inner class FileViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val tvFileName: TextView = itemView.findViewById(R.id.tvFileName)
            val tvFileSize: TextView = itemView.findViewById(R.id.tvFileSize)
            val btnMore: ImageView = itemView.findViewById(R.id.btnMore)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FileViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_file, parent, false)
            return FileViewHolder(view)
        }

        override fun onBindViewHolder(holder: FileViewHolder, position: Int) {
            val uri = files[position]
            val fileName = getFileName(uri)
            val fileSize = getFileSize(uri)

            holder.tvFileName.text = fileName
            holder.tvFileSize.text = fileSize

            holder.btnMore.setOnClickListener {
                onMoreClick(uri, it)
            }
        }

        override fun getItemCount(): Int = files.size
    }
}
