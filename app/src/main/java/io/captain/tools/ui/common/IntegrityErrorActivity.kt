package io.captain.tools.ui.common

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import io.captain.tools.R

/**
 * Iron Shield 2.0: Lockdown UI.
 * Displayed when structural tampering is detected.
 */
class IntegrityErrorActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_integrity_error)

        val errorText = findViewById<TextView>(R.id.error_description)
        errorText.text = "System Integrity Check Failed.\nDeep-level tampering or unauthorized modification detected."

        findViewById<Button>(R.id.btn_exit).setOnClickListener {
            finishAffinity()
            System.exit(1)
        }
    }

    override fun onBackPressed() {
        // Disable back button to prevent bypass
    }
}
