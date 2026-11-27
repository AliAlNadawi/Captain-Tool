package io.captain.tools.ui.apps.details

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.captain.tools.R
import io.captain.tools.databinding.ActivityAppOpsBinding
import io.captain.tools.databinding.ItemAppOpBinding

class AppOpsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAppOpsBinding
    private lateinit var packageName: String
    private lateinit var adapter: OpsAdapter
    private val filteredList = mutableListOf<AppOp>()

    private val opsList = listOf(
        AppOp("RUN_IN_BACKGROUND", "Allow app to run in background", 24),
        AppOp("RUN_ANY_IN_BACKGROUND", "Run any in background", 70),
        AppOp("WIFI_SCAN", "Allow app to scan for WiFi", 10),
        AppOp("BLUETOOTH_SCAN", "Allow app to scan for Bluetooth", 77),
        AppOp("COARSE_LOCATION", "Access coarse location", 0),
        AppOp("FINE_LOCATION", "Access fine location", 1),
        AppOp("GPS", "Access GPS", 2),
        AppOp("READ_CONTACTS", "Read contacts", 4),
        AppOp("WRITE_CONTACTS", "Write contacts", 5),
        AppOp("READ_CALL_LOG", "Read call log", 6),
        AppOp("WRITE_CALL_LOG", "Write call log", 7),
        AppOp("READ_CALENDAR", "Read calendar", 8),
        AppOp("WRITE_CALENDAR", "Write calendar", 9),
        AppOp("POST_NOTIFICATION", "Post notifications", 11),
        AppOp("NEIGHBORING_CELLS", "Neighboring cells", 12),
        AppOp("CALL_PHONE", "Call phone", 13),
        AppOp("READ_SMS", "Read SMS", 14),
        AppOp("WRITE_SMS", "Write SMS", 15),
        AppOp("RECEIVE_SMS", "Receive SMS", 16),
        AppOp("RECEIVE_EMERGECY_SMS", "Receive emergency SMS", 17),
        AppOp("RECEIVE_MMS", "Receive MMS", 18),
        AppOp("RECEIVE_WAP_PUSH", "Receive WAP push", 19),
        AppOp("SEND_SMS", "Send SMS", 20),
        AppOp("READ_ICC_SMS", "Read ICC SMS", 21),
        AppOp("WRITE_ICC_SMS", "Write ICC SMS", 22),
        AppOp("WRITE_SETTINGS", "Write settings", 23),
        AppOp("SYSTEM_ALERT_WINDOW", "Draw over other apps", 24),
        AppOp("ACCESS_NOTIFICATIONS", "Access notifications", 25),
        AppOp("CAMERA", "Take pictures and videos", 26),
        AppOp("RECORD_AUDIO", "Record audio", 27),
        AppOp("PLAY_AUDIO", "Play audio", 28),
        AppOp("READ_CLIPBOARD", "Read clipboard", 29),
        AppOp("WRITE_CLIPBOARD", "Write clipboard", 30),
        AppOp("TAKE_MEDIA_BUTTONS", "Take media buttons", 31),
        AppOp("TAKE_AUDIO_FOCUS", "Take audio focus", 32),
        AppOp("AUDIO_MASTER_VOLUME", "Audio master volume", 33),
        AppOp("AUDIO_VOICE_VOLUME", "Audio voice volume", 34),
        AppOp("AUDIO_RING_VOLUME", "Audio ring volume", 35),
        AppOp("AUDIO_MEDIA_VOLUME", "Audio media volume", 36),
        AppOp("AUDIO_ALARM_VOLUME", "Audio alarm volume", 37),
        AppOp("AUDIO_NOTIFICATION_VOLUME", "Audio notification volume", 38),
        AppOp("AUDIO_BLUETOOTH_VOLUME", "Audio bluetooth volume", 39),
        AppOp("WAKE_LOCK", "Keep device awake", 40),
        AppOp("MONITOR_LOCATION", "Monitor location", 41),
        AppOp("MONITOR_HIGH_POWER_LOCATION", "Monitor high power location", 42),
        AppOp("GET_USAGE_STATS", "Get usage stats", 43),
        AppOp("MUTE_MICROPHONE", "Mute/unmute microphone", 44),
        AppOp("TOAST_WINDOW", "Display toasts", 45),
        AppOp("PROJECT_MEDIA", "Project media", 46),
        AppOp("ACTIVATE_VPN", "Activate VPN", 47),
        AppOp("WRITE_WALLPAPER", "Write wallpaper", 48),
        AppOp("ASSIST_STRUCTURE", "Assist structure", 49),
        AppOp("ASSIST_SCREENSHOT", "Assist screenshot", 50),
        AppOp("READ_PHONE_STATE", "Read phone state", 51),
        AppOp("ADD_VOICEMAIL", "Add voicemail", 52),
        AppOp("USE_SIP", "Use SIP", 53),
        AppOp("PROCESS_OUTGOING_CALLS", "Process outgoing calls", 54),
        AppOp("USE_FINGERPRINT", "Use fingerprint", 55),
        AppOp("BODY_SENSORS", "Body sensors", 56),
        AppOp("READ_CELL_BROADCASTS", "Read cell broadcasts", 57),
        AppOp("MOCK_LOCATION", "Mock location", 58),
        AppOp("READ_EXTERNAL_STORAGE", "Read external storage", 59),
        AppOp("WRITE_EXTERNAL_STORAGE", "Write external storage", 60),
        AppOp("TURN_SCREEN_ON", "Turn screen on", 61),
        AppOp("GET_ACCOUNTS", "Get accounts", 62)
    )

    private var targetOp: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityAppOpsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        packageName = intent.getStringExtra("packageName") ?: run {
            finish()
            return
        }
        targetOp = intent.getStringExtra("targetOp")

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setupToolbar()
        setupRecyclerView()
        setupSearch()
        
        if (targetOp != null) {
            highlightTargetOp()
        }
    }

    private fun highlightTargetOp() {
        val index = filteredList.indexOfFirst { it.name.contains(targetOp!!, ignoreCase = true) }
        if (index != -1) {
            binding.rvOps.postDelayed({
                binding.rvOps.smoothScrollToPosition(index)
            }, 500)
        }
    }

    private fun setupSearch() {
        binding.etSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                val query = s.toString().lowercase()
                filteredList.clear()
                filteredList.addAll(opsList.filter { 
                    it.name.lowercase().contains(query) || it.description.lowercase().contains(query) 
                })
                adapter.notifyDataSetChanged()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.toolbar.subtitle = packageName
    }

    private fun setupRecyclerView() {
        filteredList.clear()
        filteredList.addAll(opsList)
        adapter = OpsAdapter(filteredList)
        binding.rvOps.layoutManager = LinearLayoutManager(this)
        binding.rvOps.adapter = adapter
    }

    inner class OpsAdapter(private val items: List<AppOp>) : RecyclerView.Adapter<OpsAdapter.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = 
            ViewHolder(ItemAppOpBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(items[position])
        override fun getItemCount() = items.size

        inner class ViewHolder(private val binding: ItemAppOpBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(item: AppOp) {
                binding.tvOpName.text = item.name
                binding.tvOpDesc.text = item.description

                if (targetOp != null && item.name.contains(targetOp!!, ignoreCase = true)) {
                    binding.root.setCardBackgroundColor(0x33BB86FC)
                    binding.root.strokeWidth = 2
                    binding.root.strokeColor = 0xFFBB86FC.toInt()
                } else {
                    binding.root.setCardBackgroundColor(android.graphics.Color.parseColor("#333333"))
                    binding.root.strokeWidth = 0
                }

                binding.switchOp.setOnCheckedChangeListener(null)
                if (io.captain.tools.core.system.shizuku.ShizukuManager.isAvailable()) {
                    try {
                        val currentMode = io.captain.tools.core.system.shizuku.ShizukuManager.service?.getAppOpMode(packageName, item.code) ?: -1
                        binding.switchOp.isChecked = (currentMode == 0)
                    } catch (e: Exception) {
                        // Keep current switch state
                    }
                }

                binding.switchOp.setOnCheckedChangeListener { _, isChecked ->
                    if (io.captain.tools.core.system.shizuku.ShizukuManager.isAvailable()) {
                        val targetMode = if (isChecked) 0 else 1 // 0: allow, 1: ignore
                        val success = io.captain.tools.core.system.shizuku.ShizukuManager.service?.setAppOpMode(packageName, item.code, targetMode) == true
                        if (success) {
                            Toast.makeText(this@AppOpsActivity, "${item.name}: ${if (isChecked) "Allowed" else "Restricted"}", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(this@AppOpsActivity, "Failed to update ${item.name}", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        val sheet = io.captain.tools.ui.dialog.ShizukuSetupBottomSheet()
                        sheet.show(supportFragmentManager, "ShizukuSetupBottomSheet")
                    }
                }
            }
        }
    }

    data class AppOp(val name: String, val description: String, val code: Int)
}
