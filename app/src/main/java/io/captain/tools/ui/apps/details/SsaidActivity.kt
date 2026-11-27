package io.captain.tools.ui.apps.details

import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivitySsaidBinding
import kotlin.random.Random

class SsaidActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySsaidBinding
    private var packageName: String? = null
    private var originalSsaid: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivitySsaidBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        packageName = intent.getStringExtra("packageName")
        if (packageName == null) {
            finish()
            return
        }

        setupToolbar()
        loadCurrentSsaid()
        setupActions()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        binding.toolbar.setNavigationOnClickListener { finish() }
        supportActionBar?.title = "SSAID Viewer"
        supportActionBar?.subtitle = packageName
    }

    private fun loadCurrentSsaid() {
        binding.loadingIndicator.visibility = View.VISIBLE
        TaskScheduler.submit(object : TaskScheduler.Task("Get SSAID", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                val ssaid = try {
                    Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "Unknown"
                } catch (e: Exception) {
                    "Unknown"
                }
                runOnUiThread {
                    binding.loadingIndicator.visibility = View.GONE
                    originalSsaid = ssaid
                    binding.etSsaid.setText(ssaid)
                }
            }
        })
    }

    private fun setupActions() {
        binding.btnRandomize.setOnClickListener {
            binding.etSsaid.setText(generateRandomHex(16))
        }

        binding.btnReset.setOnClickListener {
            originalSsaid?.let { binding.etSsaid.setText(it) }
        }

        binding.btnApply.setOnClickListener {
            applySsaid()
        }
    }

    private fun generateRandomHex(len: Int): String {
        val chars = "0123456789abcdef"
        return (1..len).map { chars[Random.nextInt(chars.length)] }.joinToString("")
    }

    private fun applySsaid() {
        val newSsaid = binding.etSsaid.text.toString().trim()
        if (newSsaid.isEmpty() || newSsaid.length != 16) {
            Toast.makeText(this, "SSAID must be a 16-character hex string", Toast.LENGTH_SHORT).show()
            return
        }
        if (io.captain.tools.core.system.shizuku.ShizukuManager.isAvailable()) {
            binding.loadingIndicator.visibility = View.VISIBLE
            TaskScheduler.submit(object : TaskScheduler.Task("Apply SSAID", TaskScheduler.Priority.HIGH) {
                override fun onExecute() {
                    val pkg = packageName ?: return
                    val cmd = "settings put --user 0 secure ssaid_$pkg $newSsaid"
                    val fallbackCmd = "settings put --user 0 secure android_id $newSsaid"
                    io.captain.tools.core.system.shizuku.ShizukuManager.service?.runShellCommand(cmd)
                    io.captain.tools.core.system.shizuku.ShizukuManager.service?.runShellCommand(fallbackCmd)
                    runOnUiThread {
                        binding.loadingIndicator.visibility = View.GONE
                        Toast.makeText(this@SsaidActivity, "SSAID updated successfully via Shizuku!", Toast.LENGTH_SHORT).show()
                    }
                }
            })
        } else {
            val sheet = io.captain.tools.ui.dialog.ShizukuSetupBottomSheet()
            sheet.show(supportFragmentManager, "ShizukuSetupBottomSheet")
        }
    }
}
