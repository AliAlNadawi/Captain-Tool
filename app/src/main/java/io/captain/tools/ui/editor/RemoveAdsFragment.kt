package io.captain.tools.ui.editor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.google.android.material.switchmaterial.SwitchMaterial
import io.captain.tools.R

class RemoveAdsFragment : Fragment() {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return inflater.inflate(R.layout.fragment_remove_ads, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val switchRemoveAds = view.findViewById<SwitchMaterial>(R.id.switchRemoveAds)
        val activity = activity as? ManifestQuickEditActivity

        if (activity != null) {
            switchRemoveAds.isChecked = activity.viewModel.isRemoveAdsEnabled
            switchRemoveAds.setOnCheckedChangeListener { _, isChecked ->
                activity.viewModel.isRemoveAdsEnabled = isChecked
            }
        }
    }
}
