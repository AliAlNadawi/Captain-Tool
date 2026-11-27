package io.captain.tools.ui.vault

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import io.captain.tools.R
import io.captain.tools.core.security.VaultSecurityUtils
import io.captain.tools.databinding.ActivityVaultLoginBinding

class VaultLoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityVaultLoginBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Prevent screenshots
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        
        binding = ActivityVaultLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.btnLogin.setOnClickListener {
            val password = binding.passwordEdit.text.toString()
            if (VaultSecurityUtils.verifyPassword(this, password)) {
                VaultSecurityUtils.recordLogin(this)
                io.captain.tools.core.security.VaultSessionManager.unlock()
                openVault()
            } else {
                VaultSecurityUtils.recordFailedAttempt(this)
                Toast.makeText(this, R.string.wrong_password, Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnBiometric.setOnClickListener {
            showBiometricPrompt()
        }

        binding.cbQuickBiometric.isChecked = VaultSecurityUtils.isQuickBiometricEnabled(this)
        binding.cbQuickBiometric.setOnCheckedChangeListener { _, isChecked ->
            VaultSecurityUtils.setQuickBiometricEnabled(this, isChecked)
        }

        if (VaultSecurityUtils.isQuickBiometricEnabled(this) && VaultSecurityUtils.isBiometricEnabled(this)) {
            binding.root.postDelayed({
                showBiometricPrompt()
            }, 300)
        }

        setupBiometricAnimation()
        animateEntrance()
    }

    private fun setupBiometricAnimation() {
        // Advanced Pulse + Alpha Animation
        binding.btnBiometric.animate()
            .scaleX(1.15f)
            .scaleY(1.15f)
            .alpha(0.8f)
            .setDuration(1200)
            .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
            .withEndAction {
                binding.btnBiometric.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .alpha(1.0f)
                    .setDuration(1200)
                    .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
                    .withEndAction { setupBiometricAnimation() }
                    .start()
            }
            .start()
    }

    private fun animateEntrance() {
        binding.headerContainer.alpha = 0f
        binding.headerContainer.translationY = 50f
        binding.formCard.alpha = 0f
        binding.formCard.translationY = 100f

        binding.headerContainer.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(400)
            .setStartDelay(50)
            .start()

        binding.formCard.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(500)
            .setStartDelay(150)
            .start()
    }

    private fun showBiometricPrompt() {
        val executor = ContextCompat.getMainExecutor(this)
        val biometricPrompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                VaultSecurityUtils.recordLogin(this@VaultLoginActivity)
                io.captain.tools.core.security.VaultSessionManager.unlock()
                openVault()
            }
        })

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.biometric_auth_title))
            .setSubtitle(getString(R.string.biometric_auth_subtitle))
            .setNegativeButtonText(getString(R.string.biometric_auth_cancel))
            .build()

        biometricPrompt.authenticate(promptInfo)
    }

    private fun openVault() {
        startActivity(Intent(this, VaultActivity::class.java))
        finish()
    }
}
