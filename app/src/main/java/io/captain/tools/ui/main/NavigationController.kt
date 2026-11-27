package io.captain.tools.ui.main

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import io.captain.tools.R
import io.captain.tools.ui.apps.AppsActivity
import io.captain.tools.ui.device.DeviceInfoActivity
import io.captain.tools.ui.common.SettingsActivity
import io.captain.tools.ui.studio.StudioActivity
import io.captain.tools.ui.tools.TrashActivity
import io.captain.tools.ui.tools.cleaner.JunkCleanerActivity
import io.captain.tools.util.Config
import io.captain.tools.util.SettingsManager
import io.captain.tools.util.ZLog
import io.captain.tools.util.showAboutDialog
import javax.inject.Inject

/**
 * Controller to handle Navigation Drawer, Panes, and Back Stack in MainActivity.
 */
class NavigationController @Inject constructor() {

    private var doubleBackToExitPressedOnce = false

    fun setupNavigationDrawer(activity: MainActivity) {
        val drawerBinding = activity.binding.navView.findViewById<View>(R.id.navDrawerLayout) ?: return
        
        setupNavItem(activity, drawerBinding.findViewById(R.id.itemStorage), R.drawable.ic_storage, R.string.storage) {
            activity.activePane?.loadFiles(android.os.Environment.getExternalStorageDirectory())
        }
        setupNavItem(activity, drawerBinding.findViewById(R.id.itemDownloads), R.drawable.ic_download, R.string.downloads) {
            activity.activePane?.loadFiles(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS))
        }
        setupNavItem(activity, drawerBinding.findViewById(R.id.itemQuickExplorer), R.drawable.ic_quick_explorer, R.string.quick_explorer) {
            activity.startActivity(Intent(activity, QuickExplorerActivity::class.java))
        }
        setupNavItem(activity, drawerBinding.findViewById(R.id.itemToolsHub), R.drawable.ic_hammer, R.string.tools_hub) {
            activity.startActivity(Intent(activity, io.captain.tools.ui.tools.ToolsActivity::class.java))
        }
        setupNavItem(activity, drawerBinding.findViewById(R.id.itemExtract), R.drawable.ic_apk, R.string.nav_app_management) {
            activity.startActivity(Intent(activity, AppsActivity::class.java))
        }
        setupNavItem(activity, drawerBinding.findViewById(R.id.itemStudio), R.drawable.ic_nav_studio, R.string.nav_studio) {
            activity.startActivity(Intent(activity, StudioActivity::class.java))
        }
        setupNavItem(activity, drawerBinding.findViewById(R.id.itemVault), R.drawable.ic_lock, R.string.nav_secure_vault) {
            activity.handleVaultClick()
        }
        setupNavItem(activity, drawerBinding.findViewById(R.id.itemDeviceInfo), R.drawable.ic_device, R.string.nav_device_info) {
            activity.startActivity(Intent(activity, DeviceInfoActivity::class.java))
        }
        setupNavItem(activity, drawerBinding.findViewById(R.id.itemTrash), R.drawable.ic_trash_bin, R.string.trash_bin) {
            activity.startActivity(Intent(activity, TrashActivity::class.java))
        }
        setupNavItem(activity, drawerBinding.findViewById(R.id.itemSettings), R.drawable.ic_settings, R.string.settings) {
            activity.startActivity(Intent(activity, SettingsActivity::class.java))
        }
        
        val quickCleanBtn = drawerBinding.findViewById<View>(R.id.btnQuickClean)
            ?: (if (activity.binding.navView.headerCount > 0) activity.binding.navView.getHeaderView(0)?.findViewById<View>(R.id.btnQuickClean) else null)
        quickCleanBtn?.setOnClickListener {
            activity.binding.drawerLayout.closeDrawer(GravityCompat.START)
            activity.startActivity(Intent(activity, JunkCleanerActivity::class.java))
        }

        drawerBinding.findViewById<View>(R.id.btnAboutApp)?.setOnClickListener {
            activity.binding.drawerLayout.closeDrawer(GravityCompat.START)
            activity.showAboutDialog()
        }
    }

    private fun setupNavItem(activity: MainActivity, view: View?, iconRes: Int, titleRes: Int, onClick: () -> Unit) {
        if (view == null) return
        view.findViewById<ImageView>(R.id.ivIcon)?.setImageResource(iconRes)
        view.findViewById<TextView>(R.id.tvTitle)?.setText(titleRes)
        view.setOnClickListener {
            onClick()
            activity.binding.drawerLayout.closeDrawer(GravityCompat.START)
        }
    }

    fun setupPanes(activity: MainActivity) {
        val startTime = System.currentTimeMillis()
        ZLog.i("⏱️ [Performance] setupPanes: START")
        
        val isSingle = SettingsManager(activity).isSinglePaneMode
        if (isSingle) {
            activity.binding.layoutDualPane.visibility = View.GONE
            activity.binding.viewPagerMain.visibility = View.VISIBLE
            
            val adapter = object : FragmentStateAdapter(activity) {
                override fun getItemCount(): Int = 2
                override fun createFragment(position: Int): Fragment {
                    return FileFragment().apply {
                        arguments = Bundle().apply { putInt("pane_type", position) }
                    }
                }
                override fun getItemId(position: Int): Long = position.toLong()
                override fun containsItem(itemId: Long): Boolean = itemId in 0..1
            }
            activity.binding.viewPagerMain.adapter = adapter
            activity.binding.viewPagerMain.offscreenPageLimit = 1
            activity.binding.paneIndicator.root.visibility = View.VISIBLE
            
            activity.binding.viewPagerMain.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                override fun onPageScrolled(pos: Int, offset: Float, offsetPx: Int) {
                    activity.updateIndicatorProgress(pos, offset)
                }

                override fun onPageSelected(position: Int) {
                    var fragment = findFragmentByPane(activity, position)
                    if (fragment != null) {
                        activity.activePane = fragment
                        activity.onActiveStateChanged(fragment)
                        activity.checkPendingLocate()
                    }
                    
                    if (SettingsManager(activity).isSinglePaneMode) {
                        val isFirstPane = position == 0
                        activity.binding.drawerLayout.setDrawerLockMode(
                            if (isFirstPane) DrawerLayout.LOCK_MODE_UNLOCKED 
                            else DrawerLayout.LOCK_MODE_LOCKED_CLOSED
                        )
                    } else {
                        activity.binding.drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
                    }
                }
            })
            
            activity.binding.paneIndicator.root.setOnClickListener {
                val nextItem = if (activity.binding.viewPagerMain.currentItem == 0) 1 else 0
                activity.binding.viewPagerMain.setCurrentItem(nextItem, true)
            }
            
            activity.activePane = findFragmentByPane(activity, 0)
        } else {
            activity.binding.layoutDualPane.visibility = View.VISIBLE
            activity.binding.viewPagerMain.visibility = View.GONE
            activity.binding.paneIndicator.root.visibility = View.GONE

            val manager = activity.supportFragmentManager
            val left = manager.findFragmentByTag("left_pane") as? FileFragment 
                ?: FileFragment().apply { arguments = Bundle().apply { putInt("pane_type", 0) } }
            
            val right = manager.findFragmentByTag("right_pane") as? FileFragment
                ?: FileFragment().apply { arguments = Bundle().apply { putInt("pane_type", 1) } }

            manager.beginTransaction()
                .replace(R.id.containerLeft, left, "left_pane")
                .replace(R.id.containerRight, right, "right_pane")
                .commitNowAllowingStateLoss()

            activity.activePane = left
        }
        activity.leftPane = activity.getPaneByType(0)
        activity.rightPane = activity.getPaneByType(1)
        ZLog.i("⏱️ [Performance] setupPanes: FINISHED in ${System.currentTimeMillis() - startTime}ms")
    }

    private fun findFragmentByPane(activity: MainActivity, type: Int): FileFragment? {
        for (frag in activity.supportFragmentManager.fragments) {
            if (frag is FileFragment && frag.arguments?.getInt("pane_type", -1) == type) {
                return frag
            }
        }
        return null
    }

    fun updateIndicatorProgress(activity: MainActivity, position: Int, offset: Float) {
        val isRtl = activity.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val totalProgress = position + offset
        val alpha1 = 1.0f - (0.7f * totalProgress)
        val alpha2 = 0.3f + (0.7f * totalProgress)
        
        activity.binding.paneIndicator.dot1.alpha = alpha1
        activity.binding.paneIndicator.dot2.alpha = alpha2
        
        val baseRot = if (isRtl) -180f else 180f
        val currentRot = baseRot * (1.0f - totalProgress)
        activity.binding.paneIndicator.ivArrow.rotation = currentRot
    }

    fun updateIndicator(activity: MainActivity, position: Int) {
        val isRtl = activity.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val activeDot = if (position == 0) activity.binding.paneIndicator.dot1 else activity.binding.paneIndicator.dot2
        val inactiveDot = if (position == 0) activity.binding.paneIndicator.dot2 else activity.binding.paneIndicator.dot1
        
        activeDot.animate().alpha(1.0f).setDuration(200).start()
        inactiveDot.animate().alpha(0.3f).setDuration(200).start()
        
        if (position == 0) {
            activity.binding.paneIndicator.ivArrow.animate().rotation(if (isRtl) -180f else 180f).setDuration(300).start()
        } else {
            activity.binding.paneIndicator.ivArrow.animate().rotation(0f).setDuration(300).start()
        }
    }

    fun handleBackNavigation(activity: MainActivity): Boolean {
        if (activity.binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
            activity.binding.drawerLayout.closeDrawer(GravityCompat.START)
            return true
        }

        if (activity.binding.tilBottomFilter.visibility == View.VISIBLE) {
            activity.binding.tilBottomFilter.visibility = View.GONE
            activity.binding.bottomActionLayout.visibility = View.VISIBLE
            activity.binding.etBottomFilter.text?.clear()
            activity.activePane?.filter("")
            return true
        }
        
        val currentPane = activity.activePane ?: return false
        
        if (currentPane.getSelectedPaths().isNotEmpty()) {
            currentPane.clearSelection()
            return true
        }
        
        val currentZip = currentPane.getZipPath()
        if (currentZip != null) {
            if (currentZip == "" || currentZip == "/") {
                currentPane.loadFiles(currentPane.getCurrentDir()?.parentFile)
            } else {
                var p = currentZip
                if (p.endsWith("/")) p = p.substring(0, p.length - 1)
                val lastSlash = p.lastIndexOf('/')
                val dir = currentPane.getCurrentDir()
                if (dir != null) {
                    currentPane.loadZipContents(dir, if (lastSlash == -1) "" else p.substring(0, lastSlash + 1))
                }
            }
            return true
        } else {
            val currentDir = currentPane.getCurrentDir()
            if (currentDir != null && currentDir != Config.getSafeRoot()) {
                currentPane.loadFiles(currentDir.parentFile)
                return true
            } else {
                if (doubleBackToExitPressedOnce) {
                    activity.finish()
                    return true
                }
                doubleBackToExitPressedOnce = true
                Toast.makeText(activity, R.string.press_again_to_exit, Toast.LENGTH_SHORT).show()
                Handler(Looper.getMainLooper()).postDelayed({ doubleBackToExitPressedOnce = false }, 2000)
                return true
            }
        }
    }
}
