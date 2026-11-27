package io.captain.tools.ui.video

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.recyclerview.widget.RecyclerView
import io.captain.tools.databinding.ItemVideoReelBinding
import java.io.File

class VideoReelAdapter(
    private var videoPaths: List<String>,
    private val onPlayerBound: (Int, ExoPlayer, ItemVideoReelBinding) -> Unit
) : RecyclerView.Adapter<VideoReelAdapter.ViewHolder>() {

    interface OnTouchListener {
        fun onTouch(v: android.view.View, event: android.view.MotionEvent): Boolean
    }

    interface InteractionListener {
        fun onDeleteVideo(position: Int)
        fun onDismissCleanup(position: Int)
    }

    var onTouchListener: OnTouchListener? = null
    var interactionListener: InteractionListener? = null

    private val players = mutableMapOf<Int, ExoPlayer>()
    private val bindings = mutableMapOf<Int, ItemVideoReelBinding>()
    
    // Global session mute state
    var isMuted: Boolean = false
        set(value) {
            field = value
            players.values.forEach { it.volume = if (value) 0f else 1f }
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemVideoReelBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val context = holder.binding.root.context
        
        // Use preloaded player for the first item if available
        // CRITICAL FIX: Only consume if the media item matches the current path to avoid duplication/wrong content
        val player = if (position == 0) {
            val preloaded = io.captain.tools.core.video.VideoWarmupManager.consumePreloadedPlayer()
            if (preloaded != null) {
                // Check if the preloaded player already has the correct URI
                val currentUri = android.net.Uri.fromFile(File(videoPaths[position])).toString()
                val preloadedUri = preloaded.currentMediaItem?.localConfiguration?.uri?.toString()
                
                if (preloadedUri == currentUri) {
                    preloaded
                } else {
                    preloaded.release()
                    ExoPlayer.Builder(context).build()
                }
            } else {
                ExoPlayer.Builder(context).build()
            }
        } else {
            ExoPlayer.Builder(context).build()
        }
        
        // Apply persistent mute state
        player.volume = if (isMuted) 0f else 1f
        
        players[position] = player
        bindings[position] = holder.binding
        
        holder.binding.playerView.player = player
        
        if (player.mediaItemCount == 0) {
            val mediaItem = MediaItem.fromUri(File(videoPaths[position]).absolutePath)
            player.setMediaItem(mediaItem)
            player.prepare()
        }

        holder.binding.playerView.setOnTouchListener { v, event ->
            onTouchListener?.onTouch(v, event) ?: false
        }

        holder.binding.btnDeleteSmart.setOnClickListener {
            interactionListener?.onDeleteVideo(holder.bindingAdapterPosition)
        }

        holder.binding.btnCloseCleanup.setOnClickListener {
            interactionListener?.onDismissCleanup(holder.bindingAdapterPosition)
            holder.binding.layoutSmartCleanup.visibility = android.view.View.GONE
        }
        
        onPlayerBound(position, player, holder.binding)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        val pos = holder.bindingAdapterPosition
        super.onViewRecycled(holder)
        players.remove(pos)?.release()
        bindings.remove(pos)
    }

    override fun getItemCount(): Int = videoPaths.size

    fun getBinding(position: Int): ItemVideoReelBinding? = bindings[position]
    fun getPlayer(position: Int): ExoPlayer? = players[position]

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun hideAllControllers() {
        bindings.values.forEach { binding ->
            binding.playerView.hideController()
        }
    }

    fun playPosition(position: Int) {
        players.forEach { (pos, player) ->
            if (pos == position) {
                player.playWhenReady = true
                player.play()
            } else {
                player.pause()
            }
        }
    }

    fun releaseAll() {
        players.values.forEach { it.release() }
        players.clear()
        bindings.clear()
    }

    fun updatePaths(newPaths: List<String>) {
        this.videoPaths = newPaths
        releaseAll()
        notifyDataSetChanged()
    }

    class ViewHolder(val binding: ItemVideoReelBinding) : RecyclerView.ViewHolder(binding.root)
}
