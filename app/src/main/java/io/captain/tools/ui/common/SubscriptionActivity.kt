package io.captain.tools.ui.common

import android.os.Bundle
import android.widget.Toast

class SubscriptionActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Toast.makeText(this, "Captain Tools is 100% free for all users!", Toast.LENGTH_SHORT).show()
        finish()
    }
}
