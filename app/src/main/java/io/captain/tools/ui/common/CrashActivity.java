package io.captain.tools.ui.common;

import io.captain.tools.ui.main.MainActivity;
import io.captain.tools.R;
import io.captain.tools.model.FileModel;
import io.captain.tools.util.FileUtils;

import java.io.File;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;

public class CrashActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTheme(R.style.Theme_Z);
        setContentView(R.layout.activity_crash);

        String errorLog = getIntent().getStringExtra("error");
        TextView tvError = findViewById(R.id.tvErrorLog);
        tvError.setText(errorLog);

        findViewById(R.id.btnCopyError).setOnClickListener(v -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = ClipData.newPlainText("Error Log", errorLog);
            clipboard.setPrimaryClip(clip);
            Toast.makeText(this, R.string.copy_success, Toast.LENGTH_SHORT).show();
        });

        findViewById(R.id.btnRestart).setOnClickListener(v -> {
            restartApp();
        });

        findViewById(R.id.btnClearRestart).setOnClickListener(v -> {
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.crash_clear_restart)
                .setMessage(R.string.clear_restart_msg)
                .setPositiveButton(R.string.ok, (dialog, which) -> {
                    clearAppCache();
                    restartApp();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
        });
    }

    private void restartApp() {
        android.content.Intent intent = new android.content.Intent(this, MainActivity.class);
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
        Runtime.getRuntime().exit(0);
    }

    private void clearAppCache() {
        try {
            // 1. Clear Internal Cache
            deleteDir(getCacheDir());
            // 2. Clear External Cache
            deleteDir(getExternalCacheDir());
            // 3. Clear temp build files in filesDir
            File filesDir = getFilesDir();
            if (filesDir != null && filesDir.exists()) {
                File[] temps = filesDir.listFiles((dir, name) -> 
                    name.endsWith(".tmp") || name.startsWith("work_") || name.startsWith("rebuilt_")
                );
                if (temps != null) {
                    for (File f : temps) f.delete();
                }
            }
            Toast.makeText(this, "Cleanup complete", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Cleanup failed", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean deleteDir(File dir) {
        if (dir != null && dir.isDirectory()) {
            String[] children = dir.list();
            if (children != null) {
                for (String child : children) {
                    boolean success = deleteDir(new File(dir, child));
                    if (!success) return false;
                }
            }
            return dir.delete();
        } else if (dir != null && dir.isFile()) {
            return dir.delete();
        } else {
            return false;
        }
    }
}


