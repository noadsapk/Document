package com.nikhil.document

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.MenuItem
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.navigation.NavigationView
import com.nikhil.document.tools.ConvertToPdfActivity
import com.nikhil.document.tools.MergeFilesActivity
import com.nikhil.document.tools.ResizeFileActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity(), FolderAdapter.OnFolderClickListener, NavigationView.OnNavigationItemSelectedListener {
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: FolderAdapter
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private val folders = ArrayList<File>()
    private var isScanning = false
    
    private lateinit var drawerLayout: DrawerLayout
    private lateinit var navigationView: NavigationView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        
        drawerLayout = findViewById(R.id.drawer_layout)
        navigationView = findViewById(R.id.nav_view)
        
        val toggle = ActionBarDrawerToggle(
            this, drawerLayout, toolbar, R.string.app_name, R.string.app_name
        )
        toggle.isDrawerIndicatorEnabled = false
        toggle.setHomeAsUpIndicator(R.drawable.ic_menu_burger)
        toggle.setToolbarNavigationClickListener { 
             if (drawerLayout.isDrawerVisible(GravityCompat.START)) {
                 drawerLayout.closeDrawer(GravityCompat.START)
             } else {
                 drawerLayout.openDrawer(GravityCompat.START)
             }
        }
        
        drawerLayout.addDrawerListener(toggle)
        toggle.syncState()
        
        navigationView.setNavigationItemSelectedListener(this)
        val versionItem = navigationView.menu.findItem(R.id.nav_version)
        versionItem?.title = getString(R.string.version_template, getAppVersion())

        swipeRefresh = findViewById(R.id.swipeRefresh)
        recyclerView = findViewById(R.id.recyclerFolders)
        recyclerView.layoutManager = LinearLayoutManager(this)
        adapter = FolderAdapter(folders, this)
        recyclerView.adapter = adapter

        // Load initially from cache to be fast
        loadFromCache()
        
        // Then check real storage
        checkPermissionAndLoad()
        
        swipeRefresh.setOnRefreshListener {
            checkPermissionAndLoad(forceRefresh = true)
        }
    }
    
    @SuppressLint("NotifyDataSetChanged")
    private fun loadFromCache() {
        lifecycleScope.launch(Dispatchers.IO) {
            val cached = FolderUtils.loadCache(this@MainActivity)
            if (cached.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    // Only update if folders is still empty (i.e., scan hasn't finished yet)
                    // or just prepend/merge? For simplicity, we just show cache if empty.
                    if (folders.isEmpty()) {
                        folders.addAll(cached)
                        adapter.notifyDataSetChanged()
                    }
                }
            }
        }
    }
    
    override fun onNavigationItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.nav_merge -> startActivity(Intent(this, MergeFilesActivity::class.java))
            R.id.nav_resize -> startActivity(Intent(this, ResizeFileActivity::class.java))
            R.id.nav_convert -> startActivity(Intent(this, ConvertToPdfActivity::class.java))
            R.id.nav_about -> openRawFileInViewer(R.raw.about, "about.txt")
            R.id.nav_privacy_policy -> openRawFileInViewer(R.raw.privacy_policy, "privacy_policy.txt")
        }
        drawerLayout.closeDrawer(GravityCompat.START)
        return true
    }

    private fun openRawFileInViewer(resId: Int, fileName: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val inputStream = resources.openRawResource(resId)
                val cacheFile = File(cacheDir, fileName)
                val outputStream = FileOutputStream(cacheFile)
                
                inputStream.copyTo(outputStream)
                inputStream.close()
                outputStream.close()
                
                withContext(Dispatchers.Main) {
                    val intent = Intent(this@MainActivity, PdfViewerActivity::class.java)
                    intent.putExtra("pdfPath", cacheFile.absolutePath)
                    startActivity(intent)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
    
    private fun getAppVersion(): String {
        return try {
            val pInfo = packageManager.getPackageInfo(packageName, 0)
            pInfo.versionName ?: getString(R.string.default_version)
        } catch (_: Exception) {
            getString(R.string.default_version)
        }
    }

    private fun checkPermissionAndLoad(forceRefresh: Boolean = false) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) {
                loadFolders(forceRefresh)
            } else {
                if (folders.isEmpty()) { 
                   showPermissionDialog()
                }
                swipeRefresh.isRefreshing = false
            }
        } else {
             // For Android 10 and below, use standard runtime permission
             if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
                 ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
                 loadFolders(forceRefresh)
             } else {
                 if (folders.isEmpty()) {
                     ActivityCompat.requestPermissions(
                         this, 
                         arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 
                         101
                     )
                 }
                 swipeRefresh.isRefreshing = false
             }
        }
    }
    
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                loadFolders()
            } else {
                Toast.makeText(this, getString(R.string.permission_msg), Toast.LENGTH_SHORT).show()
            }
        }
    }
    
    private fun showPermissionDialog() {
         AlertDialog.Builder(this)
            .setTitle(getString(R.string.title_permission_required))
            .setMessage(getString(R.string.permission_msg))
            .setPositiveButton(getString(R.string.action_settings)) { _, _ ->
                 try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    intent.addCategory("android.intent.category.DEFAULT")
                    intent.data = Uri.parse("package:$packageName")
                    startActivity(intent)
                } catch (_: Exception) {
                    val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    startActivity(intent)
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) {
                 // Avoid double scan if already scanning or if we have data and not forcing
                 if (folders.isEmpty() && !isScanning) {
                     loadFolders()
                 }
            }
        } else {
             if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
                 if (folders.isEmpty() && !isScanning) {
                     loadFolders()
                 }
             }
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun loadFolders(forceRefresh: Boolean = false) {
        if (isScanning && !forceRefresh) return
        isScanning = true
        
        lifecycleScope.launch {
            try {
                val foundFolders = withContext(Dispatchers.IO) {
                    val results = FolderUtils.scanFolders(this@MainActivity)
                    FolderUtils.saveCache(this@MainActivity, results)
                    results
                }
                
                folders.clear()
                folders.addAll(foundFolders)
                adapter.notifyDataSetChanged()
                
                if (folders.isEmpty()) {
                    Toast.makeText(this@MainActivity, getString(R.string.no_pdf_found), Toast.LENGTH_LONG).show()
                }
            } finally {
                isScanning = false
                swipeRefresh.isRefreshing = false
            }
        }
    }

    override fun onFolderClick(folder: File) {
        val i = Intent(this, FileListActivity::class.java)
        i.putExtra("folderPath", folder.absolutePath)
        startActivity(i)
    }

    override fun onDelete(folder: File) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.title_delete_folder))
            .setMessage(getString(R.string.msg_delete_folder, folder.name))
            .setPositiveButton(getString(R.string.action_delete)) { _, _ ->
                if (folder.deleteRecursively()) {
                    Toast.makeText(this, getString(R.string.msg_folder_deleted), Toast.LENGTH_SHORT).show()
                    loadFolders(true)
                } else {
                    Toast.makeText(this, getString(R.string.error_delete_folder), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    override fun onRename(folder: File) {
        val input = EditText(this)
        input.setText(folder.name)
        
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.title_rename_folder))
            .setView(input)
            .setPositiveButton(getString(R.string.action_rename)) { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    val newFile = File(folder.parentFile, newName)
                    if (folder.renameTo(newFile)) {
                        Toast.makeText(this, getString(R.string.msg_folder_renamed), Toast.LENGTH_SHORT).show()
                        loadFolders(true)
                    } else {
                        Toast.makeText(this, getString(R.string.error_rename_folder), Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    override fun onShowPath(folder: File) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.title_folder_path))
            .setMessage(folder.absolutePath)
            .setPositiveButton(getString(R.string.action_ok), null)
            .show()
    }
}
