package io.captain.tools.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.github.chrisbanes.photoview.PhotoView
import io.captain.tools.R
import java.io.File

class ImagePagerAdapter(
    private val imagePaths: List<String>,
    private val onImageLoaded: (Int) -> Unit
) : RecyclerView.Adapter<ImagePagerAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_viewer_image, parent, false)
        return ViewHolder(view as PhotoView)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val path = imagePaths[position]
        
        // Reset scale before loading new image
        holder.photoView.scale = 1.0f
        
        Glide.with(holder.photoView)
            .load(File(path))
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .listener(object : com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable> {
                override fun onLoadFailed(e: com.bumptech.glide.load.engine.GlideException?, model: Any?, target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>, isFirstResource: Boolean): Boolean {
                    onImageLoaded(position)
                    return false
                }

                override fun onResourceReady(resource: android.graphics.drawable.Drawable, model: Any, target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>?, dataSource: com.bumptech.glide.load.DataSource, isFirstResource: Boolean): Boolean {
                    onImageLoaded(position)
                    return false
                }
            })
            .into(holder.photoView)
    }

    override fun getItemCount(): Int = imagePaths.size

    class ViewHolder(val photoView: PhotoView) : RecyclerView.ViewHolder(photoView)
}
