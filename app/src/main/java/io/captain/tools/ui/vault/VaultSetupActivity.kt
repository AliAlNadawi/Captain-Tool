package io.captain.tools.ui.vault

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import io.captain.tools.R
import io.captain.tools.core.security.VaultSecurityUtils
import io.captain.tools.databinding.ActivityVaultSetupBinding

class VaultSetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivityVaultSetupBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Prevent screenshots for security
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)

        binding = ActivityVaultSetupBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        setupPasswordValidation()

        binding.setupButton.setOnClickListener {
            val password = binding.passwordEdit.text.toString()
            val confirmPassword = binding.confirmPasswordEdit.text.toString()

            if (password.isEmpty()) {
                binding.passwordLayout.error = getString(R.string.required_field)
                return@setOnClickListener
            }

            if (password != confirmPassword) {
                binding.confirmPasswordLayout.error = getString(R.string.passwords_dont_match)
                return@setOnClickListener
            }

            // Professional Setup
            if (VaultSecurityUtils.setupVault(this, password)) {
                VaultSecurityUtils.setBiometricEnabled(this, binding.biometricSwitch.isChecked)
                io.captain.tools.core.security.VaultSessionManager.unlock()
                Toast.makeText(this, R.string.vault_setup_success, Toast.LENGTH_SHORT).show()
                
                // Go to Vault
                startActivity(Intent(this, VaultActivity::class.java))
                finish()
            } else {
                Toast.makeText(this, "Setup failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updateStrengthMeter(password: String) {
        val strength = VaultSecurityUtils.calculatePasswordStrength(password)
        binding.strengthProgress.progress = strength
        
        val (label, color) = when {
            strength < 30 -> getString(R.string.strength_weak) to android.graphics.Color.RED
            strength < 70 -> getString(R.string.strength_medium) to android.graphics.Color.YELLOW
            else -> getString(R.string.strength_strong) to android.graphics.Color.GREEN
        }
        
        binding.tvStrengthLabel.text = label
        binding.tvStrengthLabel.setTextColor(color)
        binding.strengthProgress.setIndicatorColor(color)
    }

    private fun setupPasswordValidation() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                binding.passwordLayout.error = null
                binding.confirmPasswordLayout.error = null
            }
            override fun afterTextChanged(s: Editable?) {
                val pass = binding.passwordEdit.text.toString()
                val confirm = binding.confirmPasswordEdit.text.toString()
                
                if (pass.isNotEmpty()) {
                    binding.strengthContainer.visibility = android.view.View.VISIBLE
                    updateStrengthMeter(pass)
                } else {
                    binding.strengthContainer.visibility = android.view.View.GONE
                }

                if (confirm.isNotEmpty() && pass != confirm) {
                    binding.confirmPasswordLayout.error = getString(R.string.passwords_dont_match)
                } else {
                    binding.confirmPasswordLayout.error = null
                }
            }
        }
        binding.passwordEdit.addTextChangedListener(watcher)
        binding.confirmPasswordEdit.addTextChangedListener(watcher)
    }
}
