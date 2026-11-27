package io.captain.tools.ui.tools

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityPdfMergeBinding
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.MediaSyncManager
import io.captain.tools.util.OnTextEnteredListener
import io.captain.tools.util.getFileNameFromUri
import io.captain.tools.util.showEditTextDialog
import io.captain.tools.util.showLoadingDialog
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

class PdfMergeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfMergeBinding
    private val selectedFiles = mutableListOf<Uri>()
    private lateinit var adapter: FileAdapter

    private val pickerLauncher = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            selectedFiles.addAll(uris)
            adapter.notifyDataSetChanged()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityPdfMergeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.appBarLayout) { view, insets ->
            val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            view.updatePadding(top = statusBars.top)
            insets
        }

        setupUI()
    }

    private fun setupUI() {
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = FileAdapter()
        binding.rvFiles.layoutManager = LinearLayoutManager(this)
        binding.rvFiles.adapter = adapter

        val itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                java.util.Collections.swap(selectedFiles, from, to)
                adapter.notifyItemMoved(from, to)
                return true
            }
            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
        })
        itemTouchHelper.attachToRecyclerView(binding.rvFiles)

        binding.btnAddFiles.setOnClickListener {
            pickerLauncher.launch("application/pdf")
        }

        binding.btnMerge.setOnClickListener {
            if (selectedFiles.size < 2) {
                Toast.makeText(this, R.string.select_min_pdf, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            showEditTextDialog(this, R.string.save_as_pdf, R.string.file_name_hint, "merged.pdf", object : OnTextEnteredListener {
                override fun onTextEntered(fileName: String) {
                    mergePdfFiles(fileName)
                }
            })
        }
    }

    private fun mergePdfFiles(fileName: String) {
        val progress = showLoadingDialog(this, R.string.processing)
        
        TaskScheduler.submit(object : TaskScheduler.Task("Merge PDF Pro", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                val openedStreams = mutableListOf<InputStream>()
                var fos: FileOutputStream? = null
                try {
                    val merger = PDFMergerUtility()
                    
                    val baseDir = File(Environment.getExternalStorageDirectory(), "z/documents")
                    if (!baseDir.exists()) baseDir.mkdirs()
                    val finalFile = File(baseDir, if (fileName.endsWith(".pdf", true)) fileName else "$fileName.pdf")
                    
                    fos = FileOutputStream(finalFile)
                    merger.destinationStream = fos

                    for (uri in selectedFiles) {
                        if (isCancelled()) break
                        val inputStream = contentResolver.openInputStream(uri)
                        if (inputStream != null) {
                            openedStreams.add(inputStream)
                            merger.addSource(inputStream)
                        }
                    }

                    // Use temp files to avoid OOM on large PDF merges
                    merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
                    
                    MediaSyncManager.scanFile(this@PdfMergeActivity, finalFile.absolutePath)
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        showSuccessDialog(finalFile)
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@PdfMergeActivity, "فشل الدمج: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                } finally {
                    // Critical: Close all streams only AFTER mergeDocuments is done
                    openedStreams.forEach { try { it.close() } catch (ignored: Exception) {} }
                    try { fos?.close() } catch (ignored: Exception) {}
                }
            }
        })
    }

    private fun showSuccessDialog(file: File) {
        AlertDialog.Builder(this)
            .setTitle(R.string.merge_successful)
            .setMessage("${getString(R.string.merge_pdf)}: ${file.name}")
            .setPositiveButton(R.string.open) { _, _ ->
                val intent = Intent(this, io.captain.tools.ui.common.PdfViewerActivity::class.java).apply {
                    putExtra("filePath", file.absolutePath)
                }
                startActivity(intent)
                finish()
            }
            .setNeutralButton(R.string.go_to_folder) { _, _ ->
                val intent = Intent(this, MainActivity::class.java).apply {
                    putExtra("open_folder", file.parent)
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(intent)
                finish()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    inner class FileAdapter : RecyclerView.Adapter<FileAdapter.ViewHolder>() {
        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvName: TextView = view.findViewById(R.id.tvFileName)
            val btnRemove: ImageButton = view.findViewById(R.id.btnRemove)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_pdf_merge_list, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val uri = selectedFiles[position]
            val fileName = getFileNameFromUri(uri) ?: holder.itemView.context.getString(R.string.pdf_file_default)
            holder.tvName.text = fileName
            holder.btnRemove.setOnClickListener {
                val currentPos = holder.bindingAdapterPosition
                if (currentPos != RecyclerView.NO_POSITION) {
                    selectedFiles.removeAt(currentPos)
                    notifyItemRemoved(currentPos)
                    notifyItemRangeChanged(currentPos, selectedFiles.size)
                }
            }
        }

        override fun getItemCount() = selectedFiles.size
    }
}
