package com.nikhil.document

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.github.barteksc.pdfviewer.PDFView
import com.shockwave.pdfium.PdfDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.poi.hwpf.HWPFDocument
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.apache.poi.hslf.usermodel.HSLFSlideShow
import org.apache.poi.xslf.usermodel.XMLSlideShow
import org.apache.poi.sl.usermodel.TextShape
import java.io.File
import java.io.FileInputStream
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.FileOutputStream

class PdfViewerActivity : AppCompatActivity() {

    private lateinit var pdfView: PDFView
    private lateinit var tvTextContent: TextView
    private lateinit var textScrollView: View
    private lateinit var progressBar: ProgressBar
    
    // New views for Office files
    private lateinit var officeLayout: LinearLayout
    private lateinit var tvOfficeFileName: TextView
    private lateinit var btnOpenExternal: Button
    
    private lateinit var btnOutline: Button
    private lateinit var btnAllPages: Button
    private lateinit var btnToggleMode: Button
    private lateinit var controlsContainer: LinearLayout
    private lateinit var seekBarPage: SeekBar
    private lateinit var tvCurrentPage: TextView
    private lateinit var tvTotalPages: TextView
    
    private var tableOfContents: List<PdfDocument.Bookmark> = ArrayList()
    private var pdfPath: String? = null
    private var isPdf = true
    private var storageKey: String = ""
    
    // Default to continuous scroll mode (false means vertical scrolling)
    private var isOnePageMode = false

    private var areControlsVisible = true
    private val hideHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable { hideControls() }

    private val startOutlineForResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val targetPage = result.data?.getIntExtra("targetPage", -1)
            if (targetPage != null && targetPage >= 0) {
                loadPdf(targetPage)
                return@registerForActivityResult
            }
        }
        // Reload PDF to reflect changes
        if (isPdf) loadPdf()
    }
    
    private val startAllPagesForResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val targetPage = result.data?.getIntExtra("targetPage", -1)
            if (targetPage != null && targetPage >= 0) {
                loadPdf(targetPage)
                return@registerForActivityResult
            }
            // If just finished (e.g. after save), reload
            if (isPdf) loadPdf()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pdf_viewer)

        pdfView = findViewById(R.id.pdfView)
        tvTextContent = findViewById(R.id.tvTextContent)
        textScrollView = findViewById(R.id.textScrollView)
        progressBar = findViewById(R.id.progressBar)
        
        officeLayout = findViewById(R.id.officeLayout)
        tvOfficeFileName = findViewById(R.id.tvOfficeFileName)
        btnOpenExternal = findViewById(R.id.btnOpenExternal)
        
        btnOutline = findViewById(R.id.btnOutline)
        btnAllPages = findViewById(R.id.btnAllPages)
        btnToggleMode = findViewById(R.id.btnToggleMode)
        controlsContainer = findViewById(R.id.controlsContainer)
        seekBarPage = findViewById(R.id.seekBarPage)
        tvCurrentPage = findViewById(R.id.tvCurrentPage)
        tvTotalPages = findViewById(R.id.tvTotalPages)

        // Handle intent from external apps or internal navigation
        if (intent.action == Intent.ACTION_VIEW && intent.data != null) {
            val uri = intent.data!!
            storageKey = uri.toString()
            pdfPath = getPathFromUri(uri)
            // If we couldn't get a file path (e.g. content uri from another app),
            // we might need to copy it to a temp file to use with our current logic
            if (pdfPath == null) {
                pdfPath = copyContentUriToTempFile(uri)
            }
        } else {
            pdfPath = intent.getStringExtra("pdfPath")
            storageKey = pdfPath ?: ""
        }

        if (pdfPath == null || storageKey.isEmpty()) {
            Toast.makeText(this, getString(R.string.error_no_file_path), Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        
        // Determine file type
        val lowerPath = pdfPath!!.lowercase()
        if (lowerPath.endsWith(".txt")) {
            setupTextViewMode()
            loadText()
        } else if (lowerPath.endsWith(".docx")) {
            setupTextViewMode()
            loadDocxText()
        } else if (lowerPath.endsWith(".doc")) {
            setupTextViewMode()
            loadDocText()
        } else if (lowerPath.endsWith(".ppt")) {
            setupTextViewMode()
            loadPptText()
        } else if (lowerPath.endsWith(".pptx")) {
            setupTextViewMode()
            loadPptxText()
        } else {
            isPdf = true
            pdfView.visibility = View.VISIBLE
            textScrollView.visibility = View.GONE
            officeLayout.visibility = View.GONE
            
            // Restore last page
            val savedPage = getSharedPreferences("PdfPrefs", Context.MODE_PRIVATE)
                .getInt(storageKey, 0)
            loadPdf(savedPage)
        }

        btnOutline.setOnClickListener {
            showControls()
            val intent = Intent(this, OutlineActivity::class.java)
            intent.putExtra("pdfPath", pdfPath)
            startOutlineForResult.launch(intent)
        }
        
        btnAllPages.setOnClickListener {
            showControls()
            val intent = Intent(this, AllPagesActivity::class.java)
            intent.putExtra("pdfPath", pdfPath)
            startAllPagesForResult.launch(intent)
        }
        
        btnToggleMode.setOnClickListener {
            showControls()
            isOnePageMode = !isOnePageMode
            updateToggleBtnText()
            // Reload PDF with new settings
            loadPdf() 
        }
        
        // Slider listener
        seekBarPage.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val page = progress
                    tvCurrentPage.text = (page + 1).toString()
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                hideHandler.removeCallbacks(hideRunnable)
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (seekBar != null) {
                    pdfView.jumpTo(seekBar.progress)
                }
                showControls() // Restart timer
            }
        })
        
        btnOpenExternal.setOnClickListener {
            val file = File(pdfPath!!)
            if (file.exists()) {
                openFileExternally(file)
            }
        }
        
        updateToggleBtnText()
        
        // Initial show if PDF or Text (Office defaults to hidden controls)
        if (pdfView.visibility == View.VISIBLE || textScrollView.visibility == View.VISIBLE) {
            showControls()
        }
        
        if (!isPdf && officeLayout.visibility != View.VISIBLE) {
            // For text file, tapping on text view toggles controls
            tvTextContent.setOnClickListener {
                toggleControls()
            }
            textScrollView.setOnClickListener {
                toggleControls()
            }
        }
    }
    
    override fun onPause() {
        super.onPause()
        if (!isPdf && ::textScrollView.isInitialized && pdfPath != null) {
             val scrollY = textScrollView.scrollY
             getSharedPreferences("PdfPrefs", Context.MODE_PRIVATE)
                 .edit()
                 .putInt(storageKey + "_scroll", scrollY)
                 .apply()
        }
    }
    
    private fun setupTextViewMode() {
        isPdf = false
        pdfView.visibility = View.GONE
        textScrollView.visibility = View.VISIBLE
        officeLayout.visibility = View.GONE
        
        // Hide PDF specific controls or disable them
        btnOutline.visibility = View.GONE
        btnAllPages.visibility = View.GONE
        btnToggleMode.visibility = View.GONE
        seekBarPage.visibility = View.INVISIBLE
        tvCurrentPage.visibility = View.INVISIBLE
        tvTotalPages.visibility = View.INVISIBLE
    }
    
    // Helper to get path from URI (basic implementation)
    private fun getPathFromUri(uri: Uri?): String? {
        if (uri == null) return null
        if ("file" == uri.scheme) {
            return uri.path
        }
        return null
    }

    private fun copyContentUriToTempFile(uri: Uri): String? {
        try {
            val contentResolver = applicationContext.contentResolver
            val mimeType = contentResolver.getType(uri)
            var extension = ".pdf"
            if (mimeType == "text/plain") extension = ".txt"
            else if (mimeType == "application/msword") extension = ".doc"
            else if (mimeType == "application/vnd.openxmlformats-officedocument.wordprocessingml.document") extension = ".docx"
            else if (mimeType == "application/vnd.ms-powerpoint") extension = ".ppt"
            else if (mimeType == "application/vnd.openxmlformats-officedocument.presentationml.presentation") extension = ".pptx"
            
            val inputStream = contentResolver.openInputStream(uri) ?: return null
            val tempFile = File.createTempFile("temp_doc", extension, cacheDir)
            tempFile.deleteOnExit()
            
            val outputStream = FileOutputStream(tempFile)
            inputStream.copyTo(outputStream)
            
            inputStream.close()
            outputStream.close()
            
            return tempFile.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }
    
    private fun openFileExternally(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "${packageName}.provider", file)
            val intent = Intent(Intent.ACTION_VIEW)
            val name = file.name.lowercase()
            
            val mimeType = when {
                name.endsWith(".doc") -> "application/msword"
                name.endsWith(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                name.endsWith(".ppt") -> "application/vnd.ms-powerpoint"
                name.endsWith(".pptx") -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                else -> "*/*"
            }
            
            intent.setDataAndType(uri, mimeType)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "No app found to open this file", Toast.LENGTH_SHORT).show()
        }
    }
    
    private fun showControls() {
        areControlsVisible = true
        controlsContainer.visibility = View.VISIBLE
        
        hideHandler.removeCallbacks(hideRunnable)
        if (isPdf && officeLayout.visibility == View.GONE) {
            hideHandler.postDelayed(hideRunnable, 3000)
        }
    }
    
    private fun hideControls() {
        areControlsVisible = false
        controlsContainer.visibility = View.GONE
        hideHandler.removeCallbacks(hideRunnable)
    }
    
    private fun toggleControls() {
        if (areControlsVisible) {
            hideControls()
        } else {
            showControls()
        }
    }
    
    private fun updateToggleBtnText() {
        if (isOnePageMode) {
            btnToggleMode.text = getString(R.string.mode_continuous)
        } else {
            btnToggleMode.text = getString(R.string.mode_one_page)
        }
    }

    private fun loadText() {
        val file = File(pdfPath!!)
        if (!file.exists()) {
             Toast.makeText(this, getString(R.string.error_no_file_path), Toast.LENGTH_SHORT).show()
             finish()
             return
        }
        
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val sb = StringBuilder()
                BufferedReader(InputStreamReader(FileInputStream(file))).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        sb.append(line).append("\n")
                        line = reader.readLine()
                    }
                }
                withContext(Dispatchers.Main) {
                    tvTextContent.text = sb.toString()

                    val savedScroll = getSharedPreferences("PdfPrefs", Context.MODE_PRIVATE)
                        .getInt(storageKey + "_scroll", 0)
                    if (savedScroll > 0) {
                        textScrollView.post { textScrollView.scrollTo(0, savedScroll) }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@PdfViewerActivity, "Error reading file", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun loadDocxText() {
        progressBar.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val file = File(pdfPath!!)
                val sb = StringBuilder()
                var success = false
                
                try {
                    FileInputStream(file).use { fis ->
                        val zipStream = java.util.zip.ZipInputStream(fis)
                        var entry = zipStream.nextEntry
                        
                        while (entry != null) {
                            if (entry.name == "word/document.xml") {
                                val parser = android.util.Xml.newPullParser()
                                parser.setInput(zipStream, "UTF-8")
                                
                                var eventType = parser.eventType
                                var paraCount = 0
                                val maxPara = 500
                                
                                while (eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                                    if (eventType == org.xmlpull.v1.XmlPullParser.START_TAG) {
                                        if (parser.name == "t") {
                                            sb.append(parser.nextText())
                                        } else if (parser.name == "br" || parser.name == "cr") {
                                            sb.append("\n")
                                        }
                                    } else if (eventType == org.xmlpull.v1.XmlPullParser.END_TAG) {
                                        if (parser.name == "p") {
                                            sb.append("\n")
                                            paraCount++
                                            if (paraCount >= maxPara) {
                                                sb.append("\n...[Content truncated for performance]...\n")
                                                break
                                            }
                                        }
                                    }
                                    eventType = parser.next()
                                }
                                success = true
                                break
                            }
                            entry = zipStream.nextEntry
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                if (!success) {
                     try {
                         FileInputStream(file).use { fis ->
                            val document = XWPFDocument(fis)
                            val paragraphs = document.paragraphs
                            val maxParagraphs = 500
                            var count = 0
                            for (paragraph in paragraphs) {
                                if (count >= maxParagraphs) {
                                    sb.append("\n...[Content truncated for performance]...\n")
                                    break
                                }
                                sb.append(paragraph.text).append("\n")
                                count++
                            }
                            document.close()
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        throw e
                    }
                }

                withContext(Dispatchers.Main) {
                    tvTextContent.text = sb.toString()
                    progressBar.visibility = View.GONE

                    val savedScroll = getSharedPreferences("PdfPrefs", Context.MODE_PRIVATE)
                        .getInt(storageKey + "_scroll", 0)
                    if (savedScroll > 0) {
                        textScrollView.post { textScrollView.scrollTo(0, savedScroll) }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    Toast.makeText(this@PdfViewerActivity, "Error reading DOCX: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun loadDocText() {
        progressBar.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val file = File(pdfPath!!)
                val sb = StringBuilder()
                var success = false

                try {
                    org.apache.poi.poifs.filesystem.POIFSFileSystem(file, true).use { fs ->
                        val document = HWPFDocument(fs)
                        val range = document.range
                        val numParagraphs = range.numParagraphs()
                        val maxParagraphs = 500
                        for (i in 0 until numParagraphs) {
                            if (i >= maxParagraphs) {
                                 sb.append("\n...[Content truncated for performance]...\n")
                                 break
                            }
                            val paragraph = range.getParagraph(i)
                            val text = paragraph.text().replace("\r", "").replace("\u0007", "")
                            sb.append(text).append("\n")
                        }
                        success = true
                    }
                } catch (e: Exception) {
                     e.printStackTrace()
                }

                if (!success) {
                    FileInputStream(file).use { fis ->
                        val document = HWPFDocument(fis)
                        val range = document.range
                        val numParagraphs = range.numParagraphs()
                        val maxParagraphs = 500
                        for (i in 0 until numParagraphs) {
                            if (i >= maxParagraphs) {
                                 sb.append("\n...[Content truncated for performance]...\n")
                                 break
                            }
                            val paragraph = range.getParagraph(i)
                            val text = paragraph.text().replace("\r", "").replace("\u0007", "")
                            sb.append(text).append("\n")
                        }
                    }
                }

                withContext(Dispatchers.Main) {
                    tvTextContent.text = sb.toString()
                    progressBar.visibility = View.GONE
                    
                    val savedScroll = getSharedPreferences("PdfPrefs", Context.MODE_PRIVATE)
                        .getInt(storageKey + "_scroll", 0)
                    if (savedScroll > 0) {
                        textScrollView.post { textScrollView.scrollTo(0, savedScroll) }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    Toast.makeText(this@PdfViewerActivity, "Error reading DOC: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun loadPptText() {
        progressBar.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val file = File(pdfPath!!)
                val sb = StringBuilder()
                FileInputStream(file).use { fis ->
                    val ppt = HSLFSlideShow(fis)
                    val slides = ppt.slides
                    val maxSlides = 20
                    var count = 0
                    for (slide in slides) {
                        if (count >= maxSlides) {
                            sb.append("\n...[Content truncated for performance]...\n")
                            break
                        }
                        for (shape in slide.shapes) {
                            if (shape is TextShape<*, *>) {
                                sb.append(shape.text).append("\n")
                            }
                        }
                        sb.append("\n")
                        count++
                    }
                }
                withContext(Dispatchers.Main) {
                    tvTextContent.text = sb.toString()
                    progressBar.visibility = View.GONE

                    val savedScroll = getSharedPreferences("PdfPrefs", Context.MODE_PRIVATE)
                        .getInt(storageKey + "_scroll", 0)
                    if (savedScroll > 0) {
                        textScrollView.post { textScrollView.scrollTo(0, savedScroll) }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    Toast.makeText(this@PdfViewerActivity, "Error reading PPT: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun loadPptxText() {
        progressBar.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val file = File(pdfPath!!)
                val sb = StringBuilder()
                FileInputStream(file).use { fis ->
                    val ppt = XMLSlideShow(fis)
                    val slides = ppt.slides
                    val maxSlides = 20
                    var count = 0
                    for (slide in slides) {
                        if (count >= maxSlides) {
                            sb.append("\n...[Content truncated for performance]...\n")
                            break
                        }
                        for (shape in slide.shapes) {
                            if (shape is TextShape<*, *>) {
                                sb.append(shape.text).append("\n")
                            }
                        }
                        sb.append("\n")
                        count++
                    }
                }
                withContext(Dispatchers.Main) {
                    tvTextContent.text = sb.toString()
                    progressBar.visibility = View.GONE

                    val savedScroll = getSharedPreferences("PdfPrefs", Context.MODE_PRIVATE)
                        .getInt(storageKey + "_scroll", 0)
                    if (savedScroll > 0) {
                        textScrollView.post { textScrollView.scrollTo(0, savedScroll) }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    Toast.makeText(this@PdfViewerActivity, "Error reading PPTX: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun loadPdf(targetPage: Int = -1) {
        val file = File(pdfPath!!)
        
        if (!file.exists()) {
             Toast.makeText(this, getString(R.string.error_no_file_path), Toast.LENGTH_SHORT).show()
             finish()
             return
        }
        
        val startPage = if (targetPage >= 0) targetPage else pdfView.currentPage
        
        val builder = pdfView.fromFile(file)
            .defaultPage(startPage)
            .enableAnnotationRendering(true)
            .scrollHandle(null)
            .onLoad { nbPages ->
                tableOfContents = pdfView.tableOfContents
                
                seekBarPage.max = nbPages - 1
                val current = pdfView.currentPage
                seekBarPage.progress = current
                tvCurrentPage.text = (current + 1).toString()
                tvTotalPages.text = nbPages.toString()
            }
            .onPageChange { page, pageCount ->
                tvCurrentPage.text = (page + 1).toString()
                seekBarPage.progress = page
                tvTotalPages.text = pageCount.toString()
                
                getSharedPreferences("PdfPrefs", Context.MODE_PRIVATE)
                    .edit()
                    .putInt(storageKey, page)
                    .apply()
            }
            .onTap {
                toggleControls()
                true
            }

        if (isOnePageMode) {
            builder.swipeHorizontal(true)
            builder.pageSnap(true)
            builder.autoSpacing(true)
            builder.pageFling(true)
        } else {
            builder.swipeHorizontal(false)
            builder.pageSnap(false)
            builder.autoSpacing(false)
            builder.pageFling(false)
        }
            
        builder.load()
    }

    override fun onDestroy() {
        super.onDestroy()
        hideHandler.removeCallbacks(hideRunnable)
    }
}
