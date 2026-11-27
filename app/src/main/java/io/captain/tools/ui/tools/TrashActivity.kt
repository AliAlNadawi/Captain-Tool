package io.captain.tools.ui.tools

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.captain.tools.R
import com.bumptech.glide.Glide
import io.captain.tools.databinding.ActivityTrashBinding
import io.captain.tools.databinding.ItemTrashBinding
import io.captain.tools.util.TrashManager
import io.captain.tools.util.formatSize
import java.io.File

class TrashActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTrashBinding
    private val trashItems = mutableListOf<TrashManager.TrashItem>()
    private val selectedItems = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityTrashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setupToolbar()
        setupRecyclerView()
        setupButtons()
        loadTrash()
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupRecyclerView() {
        binding.rvTrash.layoutManager = LinearLayoutManager(this)
        binding.rvTrash.adapter = TrashAdapter()
    }

    private fun setupButtons() {
        binding.btnRestore.setOnClickListener {
            if (selectedItems.isEmpty()) {
                Toast.makeText(this, R.string.select_files_first, Toast.LENGTH_SHORT).show()
            } else {
                val count = TrashManager.restoreFiles(this, selectedItems.toList())
                Toast.makeText(this, R.string.restore_success, Toast.LENGTH_SHORT).show()
                selectedItems.clear()
                loadTrash()
            }
        }

        binding.btnEmptyTrash.setOnClickListener {
            if (trashItems.isNotEmpty()) {
                // Show confirmation before emptying
                io.captain.tools.util.showModernAlert(
                    this,
                    R.string.clear,
                    R.string.delete_all_keywords_msg, // Reusing a general "delete all" message
                    R.string.clear
                ) {
                    TrashManager.emptyTrash(this)
                    selectedItems.clear()
                    loadTrash()
                }
            }
        }
    }

    private fun loadTrash() {
        trashItems.clear()
        trashItems.addAll(TrashManager.getTrashItems(this))
        binding.rvTrash.adapter?.notifyDataSetChanged()
        
        binding.viewEmpty.visibility = if (trashItems.isEmpty()) View.VISIBLE else View.GONE
        binding.bottomActions.visibility = if (trashItems.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun isMediaFile(name: String): Boolean {
        val ext = name.lowercase()
        return ext.endsWith(".jpg") || ext.endsWith(".jpeg") || ext.endsWith(".png") || 
               ext.endsWith(".webp") || ext.endsWith(".mp4") || ext.endsWith(".gif")
    }

    inner class TrashAdapter : RecyclerView.Adapter<TrashAdapter.ViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val binding = ItemTrashBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return ViewHolder(binding)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = trashItems[position]
            holder.bind(item)
        }

        override fun getItemCount() = trashItems.size

        inner class ViewHolder(val b: ItemTrashBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(item: TrashManager.TrashItem) {
                b.tvFileName.text = item.name
                val date = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(item.deleteTime))
                
                b.tvFileInfo.text = this@TrashActivity.getString(R.string.size_fmt, date, item.size.formatSize())
                
                val trashFile = File(TrashManager.getTrashDir(this@TrashActivity), item.trashName)
                
                if (isMediaFile(item.name)) {
                    b.imgIcon.setPadding(0, 0, 0, 0)
                    Glide.with(this@TrashActivity)
                        .load(trashFile)
                        .centerCrop()
                        .placeholder(R.drawable.ic_file)
                        .into(b.imgIcon)
                } else {
                    val p8 = (8 * resources.displayMetrics.density).toInt()
                    b.imgIcon.setPadding(p8, p8, p8, p8)
                    val iconRes = if (item.isDirectory) R.drawable.ic_folder else io.captain.tools.util.IconHelper.getFileIconByName(item.name)
                    b.imgIcon.setImageResource(iconRes)
                    
                    // Specific handling for DEX/ARSC to avoid tinting
                    if (item.name.lowercase().endsWith(".dex") || item.name.lowercase().endsWith(".arsc")) {
                        b.imgIcon.clearColorFilter()
                    }
                }
                
                b.cbSelect.setOnCheckedChangeListener(null)
                b.cbSelect.isChecked = selectedItems.contains(item.trashName)
                
                b.cbSelect.setOnCheckedChangeListener { _, isChecked ->
                    if (isChecked) selectedItems.add(item.trashName)
                    else selectedItems.remove(item.trashName)
                }

                itemView.setOnClickListener {
                    b.cbSelect.isChecked = !b.cbSelect.isChecked
                }
            }
        }
    }
}
