package io.captain.tools.ui.dialog

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import io.captain.tools.R
import io.captain.tools.core.system.shizuku.ShizukuManager
import io.captain.tools.databinding.DialogShizukuSetupBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ShizukuSetupBottomSheet : BottomSheetDialogFragment() {

    private var _binding: DialogShizukuSetupBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogShizukuSetupBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupListeners()
        observeStatus()
        ShizukuManager.updateStatus(requireContext())
    }

    private fun setupListeners() {
        binding.btnRequestPermission.setOnClickListener {
            val act = activity ?: return@setOnClickListener
            if (ShizukuManager.hasPermission()) {
                Toast.makeText(requireContext(), R.string.shizuku_connected, Toast.LENGTH_SHORT).show()
                dismiss()
            } else {
                ShizukuManager.requestPermission(act)
            }
        }

        binding.btnOpenShizuku.setOnClickListener {
            val ctx = requireContext()
            val intent = ctx.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
            if (intent != null) {
                startActivity(intent)
            } else {
                try {
                    val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${ShizukuManager.SHIZUKU_PACKAGE}"))
                    startActivity(marketIntent)
                } catch (e: Exception) {
                    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/"))
                    startActivity(webIntent)
                }
            }
        }

        binding.btnOpenDevOpts.setOnClickListener {
            try {
                val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Could not open Developer Options", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun observeStatus() {
        viewLifecycleOwner.lifecycleScope.launch {
            ShizukuManager.status.collectLatest { status ->
                when (status) {
                    ShizukuManager.Status.READY -> {
                        binding.chipStatus.text = getString(R.string.shizuku_connected)
                        binding.chipStatus.setChipBackgroundColorResource(android.R.color.holo_green_dark)
                        binding.btnRequestPermission.text = getString(R.string.shizuku_connected)
                        binding.btnRequestPermission.isEnabled = false
                    }
                    ShizukuManager.Status.PERMISSION_DENIED -> {
                        binding.chipStatus.text = getString(R.string.permission_denied)
                        binding.btnRequestPermission.text = getString(R.string.shizuku_request_perm)
                        binding.btnRequestPermission.isEnabled = true
                    }
                    ShizukuManager.Status.CONNECTING -> {
                        binding.chipStatus.text = "Connecting..."
                        binding.btnRequestPermission.isEnabled = false
                    }
                    ShizukuManager.Status.NOT_RUNNING -> {
                        binding.chipStatus.text = getString(R.string.shizuku_disconnected)
                        binding.btnRequestPermission.text = getString(R.string.shizuku_disconnected_msg)
                        binding.btnRequestPermission.isEnabled = false
                    }
                    ShizukuManager.Status.NOT_INSTALLED -> {
                        binding.chipStatus.text = getString(R.string.shizuku_not_installed)
                        binding.btnRequestPermission.text = getString(R.string.shizuku_open_app)
                        binding.btnRequestPermission.isEnabled = true
                        binding.btnRequestPermission.setOnClickListener { binding.btnOpenShizuku.performClick() }
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
