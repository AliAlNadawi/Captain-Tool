package io.captain.tools.ui.tools

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityPdfLockBinding
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.getFileNameFromUri
import io.captain.tools.util.showLoadingDialog
import java.io.File
import java.io.FileOutputStream

/**
 * Phase 4: Protect PDF with Password.
 * Now using PDFBox for REAL AES encryption with MemoryUsageSetting.
 */
class PdfLockActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfLockBinding
    private var selectedUri: Uri? = null

    private val pickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            selectedUri = it
            binding.tvSelectedFileName.text = getFileNameFromUri(it) ?: getString(R.string.open_pdf_title)
            binding.passwordContainer.visibility = View.VISIBLE
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityPdfLockBinding.inflate(layoutInflater)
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

        binding.cardSelectFile.setOnClickListener {
            pickerLauncher.launch("application/pdf")
        }

        binding.btnLock.setOnClickListener {
            val password = binding.etPassword.text.toString()
            if (password.length < 4) {
                Toast.makeText(this, R.string.password_too_short, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            performLock(password)
        }
    }

    private fun performLock(password: String) {
        val uri = selectedUri ?: return
        val progress = showLoadingDialog(this, R.string.processing)

        TaskScheduler.submit(object : TaskScheduler.Task(getString(R.string.lock_pdf_pro), TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    contentResolver.openInputStream(uri)?.use { inputStream ->
                        PDDocument.load(inputStream, MemoryUsageSetting.setupTempFileOnly()).use { document ->

                            val ap = AccessPermission()
                            val spp = StandardProtectionPolicy(password, password, ap).apply {
                                encryptionKeyLength = 128
                                permissions = ap
                            }

                            document.protect(spp)

                            val baseDir = File(Environment.getExternalStorageDirectory(), "z/documents")
                            if (!baseDir.exists()) baseDir.mkdirs()
                            val originalName = getFileNameFromUri(uri)?.replace(".pdf", "", true) ?: "protected"
                            val finalFile = getUniqueOutputFile(baseDir, "${originalName}_locked", "pdf")

                            FileOutputStream(finalFile).use { fos ->
                                document.save(fos)
                            }

                            TaskScheduler.runOnMain {
                                progress.dismiss()
                                showSuccessDialog(finalFile)
                            }
                        }
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@PdfLockActivity, getString(R.string.protection_failed, e.message), Toast.LENGTH_LONG).show()
                    }
                }
            }
        })
    }

    private fun getUniqueOutputFile(dir: File, baseName: String, extension: String): File {
        var file = File(dir, "$baseName.$extension")
        var count = 1
        while (file.exists()) {
            file = File(dir, "${baseName}_$count.$extension")
            count++
        }
        return file
    }

    private fun showSuccessDialog(file: File) {
        AlertDialog.Builder(this)
            .setTitle(R.string.protection_successful)
            .setMessage("${getString(R.string.lock_pdf)}: ${file.name}")
            .setPositiveButton(R.string.open) { _, _ ->
                val intent = Intent(this, io.captain.tools.ui.common.PdfViewerActivity::class.java).apply {
                    putExtra("filePath", file.absolutePath)
                }
                startActivity(intent)
                finish()
            }
            .setNeutralButton(R.string.go_to_folder) { _, _ ->
                val intent = Intent(this, MainActivity::class.java).apply {
                    putExtra("initialPath", file.parent)
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(intent)
                finish()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }
}
