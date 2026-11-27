package io.captain.tools.ui.editor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import io.captain.tools.R
import io.captain.tools.model.FileModel
import io.captain.tools.ui.main.FileFragment
import java.io.File

@dagger.hilt.android.AndroidEntryPoint
class ProjectExplorerFragment : Fragment(), FileFragment.OnPaneInteractionListener {

    private var fileFragment: FileFragment? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return inflater.inflate(R.layout.fragment_project_explorer, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        fileFragment = FileFragment()
        fileFragment?.setOnPaneInteractionListener(this)
        
        childFragmentManager.beginTransaction()
            .replace(R.id.explorerContainer, fileFragment!!)
            .commit()
    }

    override fun onFileClicked(file: FileModel, fragment: FileFragment) {
        if (file.isDirectory) {
            if (file.name == "..") {
                fragment.loadFiles(fragment.getCurrentDir()?.parentFile)
            } else {
                fragment.loadFiles(file.realFile ?: File(file.path))
            }
        } else {
            (activity as? TextEditorActivityV2)?.let { activity ->
                activity.openFile(file.realFile ?: File(file.path))
                activity.closeDrawers()
            }
        }
    }

    override fun onFileLongClicked(file: FileModel, fragment: FileFragment) {}
    override fun onPathChanged(path: String, fragment: FileFragment) {}
    override fun onFileListChanged(fragment: FileFragment) {}
    override fun onActiveStateChanged(fragment: FileFragment) {}
    override fun requestSafPermission(treeUri: android.net.Uri) {}
    override fun onPasswordRequired(zipFile: File, subPath: String, fragment: FileFragment) {}

    override fun onDestroyView() {
        super.onDestroyView()
        fileFragment = null
    }
}