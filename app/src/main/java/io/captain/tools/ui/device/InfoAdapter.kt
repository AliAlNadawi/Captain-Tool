package io.captain.tools.ui.device

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.captain.tools.R
import io.captain.tools.databinding.ItemInfoCardBinding
import io.captain.tools.databinding.ItemInfoFeatureBinding
import io.captain.tools.databinding.ItemInfoHeaderBinding
import io.captain.tools.databinding.ItemInfoPermissionBinding
import io.captain.tools.databinding.ItemInfoSensorLiveBinding
import io.captain.tools.databinding.ItemInfoSensorTestBinding
import io.captain.tools.databinding.ItemInfoVersionCardBinding
import io.captain.tools.model.InfoModel
import java.util.Locale

class InfoAdapter(private val onPermissionClick: (String) -> Unit = {}) : ListAdapter<InfoModel, RecyclerView.ViewHolder>(InfoDiffCallback()) {

    override fun getItemViewType(position: Int): Int = getItem(position).type

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            InfoModel.TYPE_PERMISSION -> {
                PermissionViewHolder(ItemInfoPermissionBinding.inflate(inflater, parent, false))
            }
            InfoModel.TYPE_FEATURE -> {
                FeatureViewHolder(ItemInfoFeatureBinding.inflate(inflater, parent, false))
            }
            InfoModel.TYPE_HEADER -> {
                HeaderViewHolder(ItemInfoHeaderBinding.inflate(inflater, parent, false))
            }
            InfoModel.TYPE_VERSION_CARD -> {
                VersionCardViewHolder(ItemInfoVersionCardBinding.inflate(inflater, parent, false))
            }
            InfoModel.TYPE_SENSOR_LIVE -> {
                SensorLiveViewHolder(ItemInfoSensorLiveBinding.inflate(inflater, parent, false))
            }
            InfoModel.TYPE_SENSOR_TEST -> {
                SensorTestViewHolder(ItemInfoSensorTestBinding.inflate(inflater, parent, false))
            }
            else -> {
                StandardViewHolder(ItemInfoCardBinding.inflate(inflater, parent, false))
            }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = getItem(position)
        when (holder) {
            is StandardViewHolder -> holder.bind(item)
            is PermissionViewHolder -> holder.bind(item, onPermissionClick)
            is FeatureViewHolder -> holder.bind(item)
            is HeaderViewHolder -> holder.bind(item)
            is VersionCardViewHolder -> holder.bind(item)
            is SensorLiveViewHolder -> holder.bind(item)
            is SensorTestViewHolder -> holder.bind(item)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) {
            super.onBindViewHolder(holder, position, payloads)
        } else {
            val item = getItem(position)
            if (holder is SensorLiveViewHolder) {
                holder.updateValues(item)
            }
        }
    }

    class SensorLiveViewHolder(private val binding: ItemInfoSensorLiveBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: InfoModel) {
            binding.tvSensorName.text = item.label
            updateValues(item)
        }

        fun updateValues(item: InfoModel) {
            val values = item.value.split("|")
            if (values.size == 3) {
                val x = values[0].toFloatOrNull() ?: 0f
                val y = values[1].toFloatOrNull() ?: 0f
                val z = values[2].toFloatOrNull() ?: 0f

                binding.tvX.text = String.format(Locale.US, "%.2f", x)
                binding.tvY.text = String.format(Locale.US, "%.2f", y)
                binding.tvZ.text = String.format(Locale.US, "%.2f", z)

                binding.pbX.progress = ((x + 20) * 100 / 40).toInt().coerceIn(0, 100)
                binding.pbY.progress = ((y + 20) * 100 / 40).toInt().coerceIn(0, 100)
                binding.pbZ.progress = ((z + 20) * 100 / 40).toInt().coerceIn(0, 100)
            }
        }
    }

    class SensorTestViewHolder(private val binding: ItemInfoSensorTestBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: InfoModel) {
            binding.tvSensorName.text = item.label
            binding.tvTestValue.text = item.value
            binding.tvTestHint.text = item.extra
            
            val context = binding.root.context
            when (item.label) {
                context.getString(R.string.sensor_proximity) -> {
                    if (item.value == context.getString(R.string.proximity_near)) {
                        binding.ivTestIcon.setImageResource(R.drawable.ic_device)
                        binding.ivTestIcon.setColorFilter(ContextCompat.getColor(context, R.color.colorAccent))
                        binding.testCard.setCardBackgroundColor(Color.parseColor("#33FFC107"))
                    } else {
                        binding.ivTestIcon.setImageResource(R.drawable.ic_device)
                        binding.ivTestIcon.setColorFilter(Color.parseColor("#888888"))
                        binding.testCard.setCardBackgroundColor(ContextCompat.getColor(context, R.color.surface_variant))
                    }
                }
                context.getString(R.string.sensor_light) -> {
                    binding.ivTestIcon.setImageResource(R.drawable.ic_brightness)
                    binding.ivTestIcon.setColorFilter(ContextCompat.getColor(context, R.color.colorAccent))
                }
            }
        }
    }

    class VersionCardViewHolder(private val binding: ItemInfoVersionCardBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: InfoModel) {
            binding.tvVersionTitle.text = item.label
            binding.tvCodename.text = item.value
            binding.tvExtraInfo.text = item.extra
            if (item.iconRes != 0) {
                binding.ivAndroidLogo.setImageResource(item.iconRes)
            } else {
                binding.ivAndroidLogo.setImageResource(R.drawable.ic_android_logo)
            }
        }
    }

    class HeaderViewHolder(private val binding: ItemInfoHeaderBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: InfoModel) {
            binding.tvHeader.text = item.label
        }
    }

    class StandardViewHolder(private val binding: ItemInfoCardBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: InfoModel) {
            binding.tvLabel.text = item.label
            binding.tvValue.text = item.value
        }
    }

    class PermissionViewHolder(private val binding: ItemInfoPermissionBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: InfoModel, onClick: (String) -> Unit) {
            binding.tvLabel.text = item.label
            binding.btnGrant.setOnClickListener { item.permission?.let { onClick(it) } }
        }
    }

    class FeatureViewHolder(private val binding: ItemInfoFeatureBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: InfoModel) {
            binding.tvLabel.text = item.label
            if (item.isSupported) {
                binding.ivStatus.setImageResource(R.drawable.ic_check_small)
                binding.ivStatus.setColorFilter(ContextCompat.getColor(binding.root.context, R.color.success))
            } else {
                binding.ivStatus.setImageResource(R.drawable.ic_close_small)
                binding.ivStatus.setColorFilter(ContextCompat.getColor(binding.root.context, R.color.error))
            }
        }
    }

    private class InfoDiffCallback : DiffUtil.ItemCallback<InfoModel>() {
        override fun areItemsTheSame(oldItem: InfoModel, newItem: InfoModel): Boolean = oldItem.label == newItem.label
        override fun areContentsTheSame(oldItem: InfoModel, newItem: InfoModel): Boolean = oldItem == newItem
        
        override fun getChangePayload(oldItem: InfoModel, newItem: InfoModel): Any? {
            return if (oldItem.value != newItem.value) true else null
        }
    }
}
