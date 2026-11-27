package io.captain.tools.ui.apps.details;

import android.content.Intent;
import android.os.Bundle;
import android.view.MenuItem;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import io.captain.tools.R;
import io.captain.tools.ui.editor.ManifestEditorActivity;
import io.captain.tools.util.apk.AxmlDecoder;

public class ManifestViewerActivity extends AppCompatActivity {
    public static final String EXTRA_PACKAGE_NAME = "extra_package_name";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String packageName = getIntent().getStringExtra(EXTRA_PACKAGE_NAME);
        if (packageName == null) {
            finish();
            return;
        }

        try {
            android.content.pm.ApplicationInfo ai = getPackageManager().getApplicationInfo(packageName, 0);
            java.io.File apkFile = new java.io.File(ai.sourceDir);
            android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".provider", apkFile);

            Intent intent = new Intent(this, ManifestEditorActivity.class);
            intent.setData(uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
            finish();
        } catch (Exception e) {
            android.widget.Toast.makeText(this, "Error: " + e.getMessage(), android.widget.Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}