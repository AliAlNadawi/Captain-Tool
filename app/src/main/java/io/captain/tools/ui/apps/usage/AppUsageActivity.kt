package io.captain.tools.ui.apps.usage

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.captain.tools.databinding.ActivityAppUsageBinding
import java.util.Calendar

class AppUsageActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAppUsageBinding
    private lateinit var packageName: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityAppUsageBinding.inflate(layoutInflater)
        setContentView(binding.root)

        packageName = intent.getStringExtra("packageName") ?: run {
            finish()
            return
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setupToolbar()
        checkPermissionAndLoad()
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.toolbar.subtitle = packageName
    }

    private fun checkPermissionAndLoad() {
        if (!hasUsageStatsPermission()) {
            Toast.makeText(this, "Please grant Usage Access", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            finish()
            return
        }
        loadUsageData()
    }

    private fun hasUsageStatsPermission(): Boolean {
        try {
            val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), getPackageName())
            } else {
                appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), getPackageName())
            }
            return mode == AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) {
            return false
        }
    }

    private fun loadUsageData() {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        
        val startTime = calendar.timeInMillis
        val endTime = System.currentTimeMillis()

        val stats = usm.queryAndAggregateUsageStats(startTime, endTime)
        val usage = stats[packageName]

        if (usage != null) {
            val totalMinutes = usage.totalTimeInForeground / 1000 / 60
            val hours = totalMinutes / 60
            val minutes = totalMinutes % 60
            binding.tvScreenTime.text = "${hours}h ${minutes}m"
        } else {
            binding.tvScreenTime.text = "No data today"
        }
        
        // Data usage logic would go here (requires NetworkStatsManager)
        binding.tvWifiData.text = "Not available yet"
        binding.tvMobileData.text = "Not available yet"
    }
}
