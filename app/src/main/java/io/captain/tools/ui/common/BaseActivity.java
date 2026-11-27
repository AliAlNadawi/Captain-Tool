package io.captain.tools.ui.common;

import android.content.Context;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import io.captain.tools.util.SettingsManager;
import io.captain.tools.R;

public abstract class BaseActivity extends AppCompatActivity {

    protected SettingsManager settingsManager;

    @Override
    protected void attachBaseContext(Context newBase) {
        SettingsManager sm = new SettingsManager(newBase);
        super.attachBaseContext(sm.applyConfig(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        settingsManager = new SettingsManager(this);
        super.onCreate(savedInstanceState);
    }

    protected void showRestartDialog() {
        new androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle(R.string.restart_required)
                .setMessage(R.string.restart_msg)
                .setPositiveButton(R.string.yes, (dialog, which) -> {
                    finishAffinity();
                    android.content.Intent intent = getBaseContext().getPackageManager()
                            .getLaunchIntentForPackage(getBaseContext().getPackageName());
                    if (intent != null) {
                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(intent);
                    }
                })
                .setNegativeButton(R.string.later, null)
                .show();
    }
}
