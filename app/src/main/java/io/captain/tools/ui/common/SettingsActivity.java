package io.captain.tools.ui.common;

import io.captain.tools.ui.common.BaseActivity;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.materialswitch.MaterialSwitch;
import io.captain.tools.R;
import io.captain.tools.util.Config;
import io.captain.tools.util.SubscriptionManager;
import io.captain.tools.util.DialogHelper;

public class SettingsActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        findViewById(R.id.btnChangeLanguage).setOnClickListener(v -> showLanguageDialog());

        MaterialSwitch switchAutoTrash = findViewById(R.id.switchAutoTrash);
        switchAutoTrash.setChecked(settingsManager.isAutoTrashCleanupEnabled());
        switchAutoTrash.setOnCheckedChangeListener((buttonView, isChecked) -> {
            settingsManager.setAutoTrashCleanupEnabled(isChecked);
        });

        MaterialSwitch switchHideBottomBar = findViewById(R.id.switchHideBottomBar);
        switchHideBottomBar.setChecked(settingsManager.isHideBottomBarEnabled());
        switchHideBottomBar.setOnCheckedChangeListener((buttonView, isChecked) -> {
            settingsManager.setHideBottomBarEnabled(isChecked);
        });

        MaterialSwitch switchDataCollection = findViewById(R.id.switchDataCollection);
        switchDataCollection.setChecked(false);
        switchDataCollection.setEnabled(false);

        findViewById(R.id.btnCustomization).setOnClickListener(v -> {
            startActivity(new Intent(this, CustomizationActivity.class));
        });

        findViewById(R.id.btnAbout).setOnClickListener(v -> {
            DialogHelper.showAboutDialog(this);
        });

        findViewById(R.id.btnShizukuStatus).setOnClickListener(v -> {
            io.captain.tools.ui.dialog.ShizukuSetupBottomSheet sheet = new io.captain.tools.ui.dialog.ShizukuSetupBottomSheet();
            sheet.show(getSupportFragmentManager(), "ShizukuSetupBottomSheet");
        });

        setupShizukuStatus();
        setupVersionInfo();
    }

    private void setupShizukuStatus() {
        android.widget.TextView tvDesc = findViewById(R.id.tvShizukuStatusDesc);
        if (tvDesc != null) {
            boolean available = io.captain.tools.core.system.shizuku.ShizukuManager.INSTANCE.isAvailable();
            tvDesc.setText(available ? R.string.shizuku_connected_msg : R.string.shizuku_disconnected_msg);
        }
    }

    private void setupVersionInfo() {
        android.widget.TextView tvVersion = findViewById(R.id.tvSettingsVersion);
        try {
            android.content.pm.PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            tvVersion.setText(getString(R.string.app_version) + " " + pInfo.versionName);
        } catch (Exception e) {
            tvVersion.setVisibility(android.view.View.GONE);
        }
    }

    private void showLanguageDialog() {
        String[] languages = {"\u0627\u0644\u0639\u0631\u0628\u064a\u0629", "English"};
        int current = settingsManager.getLanguage().equals("ar") ? 0 : 1;

        new androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle(R.string.language)
                .setSingleChoiceItems(languages, current, (dialog, which) -> {
                    String lang = (which == 0) ? "ar" : "en";
                    if (!lang.equals(settingsManager.getLanguage())) {
                        settingsManager.setAppLanguage(lang);
                        showRestartDialog();
                    }
                    dialog.dismiss();
                })
                .show();
    }
}
