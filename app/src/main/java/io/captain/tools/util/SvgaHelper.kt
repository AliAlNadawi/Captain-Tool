package io.captain.tools.util

import android.content.Context
import android.view.View
import com.opensource.svgaplayer.SVGAImageView
import com.opensource.svgaplayer.SVGAParser
import com.opensource.svgaplayer.SVGAVideoEntity
import io.captain.tools.core.system.TaskScheduler
import java.util.concurrent.ConcurrentHashMap

object SvgaHelper {

    private val entityCache = ConcurrentHashMap<String, SVGAVideoEntity>()

    @JvmStatic
    fun preload(context: Context, assetName: String) {
        if (entityCache.containsKey(assetName)) return
        try {
            val parser = SVGAParser.shareParser()
            parser.init(context.applicationContext)
            parser.decodeFromAssets(assetName, object : SVGAParser.ParseCompletion {
                override fun onComplete(videoItem: SVGAVideoEntity) {
                    entityCache[assetName] = videoItem
                }

                override fun onError() {
                    ZLog.w("SvgaHelper: Preload failed for $assetName")
                }
            })
        } catch (e: Throwable) {
            ZLog.w("SvgaHelper: Preload error for $assetName: ${e.message}")
        }
    }

    @JvmStatic
    @JvmOverloads
    fun playAssetAnimation(
        context: Context,
        svgaView: SVGAImageView?,
        assetName: String?,
        fallbackView: View? = null
    ) {
        if (svgaView == null || assetName.isNullOrEmpty()) {
            fallbackView?.visibility = View.VISIBLE
            svgaView?.visibility = View.GONE
            return
        }

        // Instant 0ms cache check (prevents flicker and overlap)
        val cachedEntity = entityCache[assetName]
        if (cachedEntity != null) {
            fallbackView?.visibility = View.GONE
            svgaView.visibility = View.VISIBLE
            svgaView.setVideoItem(cachedEntity)
            svgaView.startAnimation()
            return
        }

        // Decode if not cached yet
        try {
            val parser = SVGAParser.shareParser()
            parser.init(context.applicationContext)
            
            parser.decodeFromAssets(assetName, object : SVGAParser.ParseCompletion {
                override fun onComplete(videoItem: SVGAVideoEntity) {
                    entityCache[assetName] = videoItem
                    TaskScheduler.runOnMain {
                        try {
                            fallbackView?.visibility = View.GONE
                            svgaView.visibility = View.VISIBLE
                            svgaView.setVideoItem(videoItem)
                            svgaView.startAnimation()
                        } catch (e: Throwable) {
                            ZLog.w("SvgaHelper: Error playing $assetName: ${e.message}")
                            svgaView.visibility = View.GONE
                            fallbackView?.visibility = View.VISIBLE
                        }
                    }
                }

                override fun onError() {
                    TaskScheduler.runOnMain {
                        svgaView.visibility = View.GONE
                        fallbackView?.visibility = View.VISIBLE
                    }
                }
            })
        } catch (e: Throwable) {
            ZLog.w("SvgaHelper: Failed to parse $assetName: ${e.message}")
            svgaView.visibility = View.GONE
            fallbackView?.visibility = View.VISIBLE
        }
    }
}
