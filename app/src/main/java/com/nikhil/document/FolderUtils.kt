package com.nikhil.document

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.util.HashSet

object FolderUtils {
    private const val CACHE_FILE = "folder_cache.txt"
    private val supportedExtensions = arrayOf(".pdf", ".txt", ".doc", ".docx", ".ppt", ".pptx")

    fun scanFolders(context: Context): List<File> {
        val folders = HashSet<File>()
        val processedPaths = HashSet<String>()
        
        try {
            val uri = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(MediaStore.Files.FileColumns.DATA)
            val selection = StringBuilder("(")
            val args = ArrayList<String>()
            
            supportedExtensions.forEachIndexed { index, ext ->
                if (index > 0) selection.append(" OR ")
                selection.append(MediaStore.Files.FileColumns.DATA + " LIKE ?")
                args.add("%$ext")
            }
            selection.append(")")
            
            context.contentResolver.query(uri, projection, selection.toString(), args.toTypedArray(), null)?.use { cursor ->
                val colData = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                if (colData >= 0) {
                    while (cursor.moveToNext()) {
                        val path = cursor.getString(colData)
                        if (path != null) {
                            val parentPath = File(path).parent
                            if (parentPath != null && !processedPaths.contains(parentPath)) {
                                processedPaths.add(parentPath)
                                val parent = File(parentPath)
                                if (parent.exists() && parent.isDirectory) {
                                    val absPath = parent.absolutePath
                                    if (!absPath.contains("/Android/data") && !absPath.contains("/Android/obb")) {
                                        folders.add(parent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        if (folders.isEmpty()) {
             val commonDirs = listOf(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
             )
             for (dir in commonDirs) {
                 traverseForDoc(dir, folders)
             }
        }

        val results = ArrayList(folders)
        results.sortBy { it.name.lowercase() }
        return results
    }

    private fun traverseForDoc(dir: File?, foundFolders: HashSet<File>) {
        if (dir == null || !dir.isDirectory) return
        val files = dir.listFiles() ?: return
        
        var hasDoc = false
        for (f in files) {
            if (f.isFile && isSupportedFile(f)) {
                hasDoc = true
                break
            }
        }
        
        if (hasDoc) {
             foundFolders.add(dir)
        }
        
        for (f in files) {
            if (f.isDirectory && !f.name.startsWith(".") && !f.isHidden) {
                if (!f.absolutePath.contains("/Android/data") && !f.absolutePath.contains("/Android/obb")) {
                     traverseForDoc(f, foundFolders)
                }
            }
        }
    }
    
    private fun isSupportedFile(file: File): Boolean {
        val name = file.name.lowercase()
        return supportedExtensions.any { name.endsWith(it) }
    }

    fun saveCache(context: Context, folders: List<File>) {
        try {
            val file = File(context.filesDir, CACHE_FILE)
            file.printWriter().use { out ->
                folders.forEach { out.println(it.absolutePath) }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun loadCache(context: Context): List<File> {
        val list = ArrayList<File>()
        try {
            val file = File(context.filesDir, CACHE_FILE)
            if (file.exists()) {
                file.forEachLine { path ->
                    val f = File(path)
                    if (f.exists() && f.isDirectory) {
                        list.add(f)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return list
    }
}
