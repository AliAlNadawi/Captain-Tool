package io.captain.tools.ui.main

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.widget.Toast
import io.captain.tools.R
import io.captain.tools.databinding.ActivityQuickExplorerBinding

class QuickExplorerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityQuickExplorerBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityQuickExplorerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.appBarLayout.setPadding(0, systemBars.top, 0, 0)
            v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            insets
        }

        setupToolbar()
        setupRecyclerView()
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupRecyclerView() {
        val categories = listOf(
            CategoryItem(1, R.string.cat_documents, R.string.cat_documents, R.drawable.ic_qe_docs),
            CategoryItem(2, R.string.cat_apk, R.string.cat_apk, R.drawable.ic_qe_apk),
            CategoryItem(3, R.string.cat_audio, R.string.cat_audio, R.drawable.ic_qe_audio),
            CategoryItem(4, R.string.cat_archive, R.string.cat_archive, R.drawable.ic_qe_archive),
            CategoryItem(6, R.string.cat_large_files, R.string.cat_large_files, R.drawable.ic_qe_large)
        )

        binding.rvCategories.layoutManager = GridLayoutManager(this, 2)
        binding.rvCategories.adapter = CategoryAdapter(categories) { category ->
            when (category.id) {
                1 -> startActivity(Intent(this, DocumentsActivity::class.java))
                2 -> startActivity(Intent(this, ApkActivity::class.java))
                3 -> startActivity(Intent(this, AudioActivity::class.java))
                4 -> startActivity(Intent(this, ArchiveActivity::class.java))
                6 -> startActivity(Intent(this, LargeFilesActivity::class.java))
                else -> Toast.makeText(this, category.titleRes, Toast.LENGTH_SHORT).show()
            }
        }
        
        binding.rvCategories.animation = AnimationUtils.loadAnimation(this, android.R.anim.fade_in)
    }

    data class CategoryItem(
        val id: Int, 
        val titleRes: Int, 
        val descRes: Int, 
        val iconRes: Int,
        var descText: String? = null
    )

    inner class CategoryAdapter(
        private val items: List<CategoryItem>,
        private val onItemClick: (CategoryItem) -> Unit
    ) : RecyclerView.Adapter<CategoryAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.ivToolIcon)
            val title: TextView = view.findViewById(R.id.tvToolTitle)
            val desc: TextView = view.findViewById(R.id.tvToolDesc)

            init {
                view.setOnClickListener { 
                    val pos = adapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        onItemClick(items[pos]) 
                    }
                }
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_tool_card, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            holder.icon.setImageResource(item.iconRes)
            holder.title.setText(item.titleRes)
            if (item.descText != null) {
                holder.desc.text = item.descText
            } else {
                holder.desc.setText(item.descRes)
            }
        }

        override fun getItemCount() = items.size
    }
}
