package io.captain.tools.ui.common

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import io.captain.tools.ui.merger.ApkMergerActivity as MergerActivity
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.PathResolver
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.util.ZLog
import io.captain.tools.util.showLoadingDialog
import java.io.File

/**
 * DeepLinkDispatcherActivity - The smart traffic controller for Captain Tools.
 * Handles all external file open/share requests and routes them to MainActivity with Locate feature.
 */
class DeepLinkDispatcherActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            ZLog.i("DeepLink: Received intent with action: ${intent?.action}")
            handleIntent(intent)
        } catch (e: Exception) {
            ZLog.e("DeepLink: Error dispatching intent", e)
            Toast.makeText(this, "Error dispatching intent", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) {
            finish()
            return
        }

        val action = intent.action
        
        // Handle Multiple Files (Split APKs) early - no single URI resolution needed
        if (Intent.ACTION_SEND_MULTIPLE == action) {
            ZLog.i("DeepLink: Routing multiple files to Merger")
            routeFallback(intent)
            return
        }

        val uri: Uri? = try {
            if (Intent.ACTION_VIEW == action) {
                intent.data
            } else {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                }
            }
        } catch (e: Exception) {
            ZLog.e("DeepLink: Failed to extract URI from intent")
            null
        }

        if (uri == null) {
            ZLog.i("DeepLink: No URI found, routing fallback")
            routeFallback(intent)
            return
        }

        // 2. Sovereign Workspace Resolution (Always copy to z/apk or z/documents)
        ZLog.i("DeepLink: Starting sovereign workspace localization: $uri")
        val progress = try {
            showLoadingDialog(this, "Resolving file...")
        } catch (e: Exception) {
            ZLog.e("DeepLink: Failed to show loading dialog", e)
            null
        }
        
        TaskScheduler.submit(object : TaskScheduler.Task("DeepLinkResolve", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    val resolvedPath = PathResolver.resolve(this@DeepLinkDispatcherActivity, uri)
                    TaskScheduler.runOnMain {
                        progress?.dismiss()
                        if (resolvedPath != null) {
                            ZLog.i("DeepLink: Resolution success: $resolvedPath")
                            routeToMain(resolvedPath)
                        } else {
                            ZLog.w("DeepLink: Resolution failed, routing fallback")
                            routeFallback(intent)
                        }
                    }
                } catch (e: Exception) {
                    ZLog.e("DeepLink: Critical failure during URI resolution: ${e.message}")
                    TaskScheduler.runOnMain {
                        progress?.dismiss()
                        routeFallback(intent)
                    }
                }
            }
        })
    }


    private fun routeToMain(path: String?) {
        if (path == null) {
            routeFallback(intent)
            return
        }
        ZLog.i("DeepLink: Routing to Main with path: $path")
        val routeIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.fromFile(File(path))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("locate_path", path)
            putExtra("is_resolved", true)
        }
        startActivity(routeIntent)
        finish()
    }

    private fun routeFallback(intent: Intent) {
        ZLog.i("DeepLink: Routing fallback to Main/Merger")
        val action = intent.action
        val routeIntent = Intent(intent)
        if (Intent.ACTION_SEND_MULTIPLE == action) {
            routeIntent.setClass(this, MergerActivity::class.java)
        } else {
            routeIntent.setClass(this, MainActivity::class.java)
        }
        routeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivity(routeIntent)
        finish()
    }
}
