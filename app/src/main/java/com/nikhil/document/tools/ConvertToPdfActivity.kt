package com.nikhil.document.tools

import com.nikhil.document.R
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.poi.xwpf.usermodel.XWPFDocument
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

class ConvertToPdfActivity : AppCompatActivity() {

    private lateinit var btnAddFile: FloatingActionButton
    private lateinit var btnConvert: Button
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: ConvertAdapter
    private lateinit var progressBar: ProgressBar
    
    // We can allow multiple files.
    private val selectedFiles = ArrayList<Uri>()

    private val pickFileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val clipData = result.data?.clipData
            if (clipData != null) {
                // Multiple items selected
                for (i in 0 until clipData.itemCount) {
                    val uri = clipData.getItemAt(i).uri
                    addUriIfValid(uri)
                }
            } else {
                // Single item selected
                result.data?.data?.let { uri ->
                    addUriIfValid(uri)
                }
            }
            adapter.notifyDataSetChanged()
            updateUI()
        }
    }
    
    private fun addUriIfValid(uri: Uri) {
        val mimeType = contentResolver.getType(uri)
        val name = getFileName(uri)
        
        // Simple check
        if (mimeType?.startsWith("image/") == true || 
            mimeType?.startsWith("text/") == true || 
            name.endsWith(".txt") || 
            name.lowercase().endsWith(".jpg") || 
            name.lowercase().endsWith(".png") ||
            name.lowercase().endsWith(".docx")) {
            
            selectedFiles.add(uri)
        } else {
            Toast.makeText(this, "Skipping unsupported file: $name", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_convert_to_pdf)

        PDFBoxResourceLoader.init(applicationContext)

        btnAddFile = findViewById(R.id.btnAddFile)
        btnConvert = findViewById(R.id.btnConvert)
        recyclerView = findViewById(R.id.recyclerViewFiles)
        progressBar = findViewById(R.id.progressBar)
        
        recyclerView.layoutManager = LinearLayoutManager(this)
        adapter = ConvertAdapter(selectedFiles) {
            updateUI()
        }
        recyclerView.adapter = adapter

        btnAddFile.setOnClickListener {
            openFilePicker()
        }

        btnConvert.setOnClickListener {
            convertFiles()
        }
        
        updateUI()
    }
    
    private fun updateUI() {
        btnConvert.isEnabled = selectedFiles.isNotEmpty()
    }

    private fun openFilePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                "image/*", 
                "text/plain",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            ))
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        pickFileLauncher.launch(intent)
    }

    private fun getFileName(uri: Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            val cursor = contentResolver.query(uri, null, null, null, null)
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

    private fun convertFiles() {
        if (selectedFiles.isEmpty()) {
            Toast.makeText(this, "Please select files first", Toast.LENGTH_SHORT).show()
            return
        }
        
        progressBar.visibility = View.VISIBLE
        btnConvert.isEnabled = false

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val document = PDDocument()
                val documentsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                val convertedFolder = File(documentsDir, "Converted Files")
                if (!convertedFolder.exists()) {
                    convertedFolder.mkdirs()
                }
                
                // Name based on timestamp
                val timeStamp = System.currentTimeMillis()
                val outputFileName = "Converted_$timeStamp.pdf"
                val outputFile = File(convertedFolder, outputFileName)

                for (uri in selectedFiles) {
                    val mimeType = contentResolver.getType(uri)
                    val name = getFileName(uri)
                    
                    if (mimeType?.startsWith("image/") == true || name.lowercase().endsWith(".jpg") || name.lowercase().endsWith(".png")) {
                        // Image conversion
                        try {
                            val inputStream = contentResolver.openInputStream(uri)
                            val bitmap = BitmapFactory.decodeStream(inputStream)
                            inputStream?.close()

                            if (bitmap != null) {
                                val page = PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle(bitmap.width.toFloat(), bitmap.height.toFloat()))
                                document.addPage(page)
                                
                                val contentStream = PDPageContentStream(document, page)
                                val pdImage = LosslessFactory.createFromImage(document, bitmap)
                                contentStream.drawImage(pdImage, 0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
                                contentStream.close()
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    } else if (mimeType?.startsWith("text/") == true || name.endsWith(".txt")) {
                         // Text conversion
                        try {
                            val inputStream = contentResolver.openInputStream(uri)
                            val reader = BufferedReader(InputStreamReader(inputStream))
                            
                            // Start new page for text file
                            var page = PDPage()
                            document.addPage(page)
                            var contentStream = PDPageContentStream(document, page)
                            
                            val font = PDType1Font.HELVETICA
                            val fontSize = 12f
                            val leading = 1.5f * fontSize
                            val margin = 50f
                            val startX = page.mediaBox.lowerLeftX + margin
                            val startY = page.mediaBox.upperRightY - margin
                            var y = startY
                            
                            contentStream.beginText()
                            contentStream.setFont(font, fontSize)
                            contentStream.newLineAtOffset(startX, startY)

                            var line = reader.readLine()
                            while (line != null) {
                                if (y < margin) {
                                    contentStream.endText()
                                    contentStream.close()
                                    
                                    page = PDPage()
                                    document.addPage(page)
                                    contentStream = PDPageContentStream(document, page)
                                    contentStream.beginText()
                                    contentStream.setFont(font, fontSize)
                                    contentStream.newLineAtOffset(startX, startY)
                                    y = startY
                                }
                                
                                try {
                                    // Replace characters not supported by standard PDF fonts
                                    val safeLine = line.replace("[^\\x00-\\x7F]".toRegex(), "?")
                                    contentStream.showText(safeLine)
                                } catch (e: Exception) {
                                    // Ignore bad chars
                                }
                                contentStream.newLineAtOffset(0f, -leading)
                                y -= leading
                                
                                line = reader.readLine()
                            }
                            contentStream.endText()
                            contentStream.close()
                            reader.close()
                            inputStream?.close()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    } else if (name.lowercase().endsWith(".docx")) {
                        // DOCX conversion
                        try {
                            val inputStream = contentResolver.openInputStream(uri)
                            val xwpfDocument = XWPFDocument(inputStream)
                            
                            var page = PDPage()
                            document.addPage(page)
                            var contentStream = PDPageContentStream(document, page)
                            
                            val font = PDType1Font.HELVETICA
                            val fontSize = 12f
                            val leading = 1.5f * fontSize
                            val margin = 50f
                            val startX = page.mediaBox.lowerLeftX + margin
                            val startY = page.mediaBox.upperRightY - margin
                            var y = startY
                            
                            contentStream.beginText()
                            contentStream.setFont(font, fontSize)
                            contentStream.newLineAtOffset(startX, startY)
                            
                            for (paragraph in xwpfDocument.paragraphs) {
                                val text = paragraph.text
                                if (text != null && text.isNotEmpty()) {
                                    if (y < margin) {
                                        contentStream.endText()
                                        contentStream.close()
                                        
                                        page = PDPage()
                                        document.addPage(page)
                                        contentStream = PDPageContentStream(document, page)
                                        contentStream.beginText()
                                        contentStream.setFont(font, fontSize)
                                        contentStream.newLineAtOffset(startX, startY)
                                        y = startY
                                    }
                                    
                                    try {
                                        val safeText = text.replace("[^\\x00-\\x7F]".toRegex(), "?")
                                        contentStream.showText(safeText)
                                    } catch (e: Exception) {
                                        // Ignore bad chars
                                    }
                                    contentStream.newLineAtOffset(0f, -leading)
                                    y -= leading
                                }
                            }
                            
                            contentStream.endText()
                            contentStream.close()
                            xwpfDocument.close()
                            inputStream?.close()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }

                document.save(outputFile)
                document.close()
                
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    btnConvert.isEnabled = true
                    Toast.makeText(this@ConvertToPdfActivity, "File saved to ${outputFile.absolutePath}", Toast.LENGTH_LONG).show()
                    finish()
                }

            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    btnConvert.isEnabled = true
                    Toast.makeText(this@ConvertToPdfActivity, "Error converting file: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
