package io.captain.tools.ui.common;

import android.os.Bundle;
import android.os.Environment;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.security.KeyStore;
import java.util.List;

import io.captain.tools.R;
import io.captain.tools.core.signature.SignerService;
import io.captain.tools.model.KeyConfig;
import io.captain.tools.util.Config;

public class KeyManagementActivity extends AppCompatActivity {

    private RecyclerView rvImported;
    private View tvNoKeys;
    private File keysDir;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        androidx.activity.EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_key_management);

        View mainView = findViewById(R.id.key_management_main);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(mainView, (v, insets) -> {
            androidx.core.graphics.Insets systemBars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        rvImported = findViewById(R.id.rvImportedKeys);
        tvNoKeys = findViewById(R.id.tvNoKeys);
        
        // Creation directory for new keys
        keysDir = new File(Environment.getExternalStorageDirectory(), Config.DIR_KEYS);
        if (!keysDir.exists()) {
            if (!keysDir.mkdirs()) {
                Toast.makeText(this, R.string.err_create_keys_dir, Toast.LENGTH_SHORT).show();
            }
        }

        rvImported.setLayoutManager(new LinearLayoutManager(this));
        
        findViewById(R.id.btnAddKey).setOnClickListener(v -> showGenerateKeyDialog());

        loadKeys();
    }

    private void loadKeys() {
        List<File> keyFiles = SignerService.getAvailableKeys(this);
        
        if (keyFiles.isEmpty()) {
            tvNoKeys.setVisibility(View.VISIBLE);
        } else {
            tvNoKeys.setVisibility(View.GONE);
        }
        
        rvImported.setAdapter(new KeyAdapter(keyFiles));
    }

    private void showGenerateKeyDialog() {
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_generate_key, null);
        AlertDialog dialog = new AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setView(v).create();

        androidx.appcompat.widget.SwitchCompat swMore = v.findViewById(R.id.switchMoreOptions);
        View layoutMore = v.findViewById(R.id.layoutMoreOptions);
        swMore.setOnCheckedChangeListener((btn, isChecked) -> layoutMore.setVisibility(isChecked ? View.VISIBLE : View.GONE));

        v.findViewById(R.id.btnCancelGen).setOnClickListener(view -> dialog.dismiss());
        v.findViewById(R.id.btnOkGen).setOnClickListener(view -> generateKey(v, dialog));

        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            dialog.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.90), android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void generateKey(View v, AlertDialog dialog) {
        String password = ((EditText) v.findViewById(R.id.etKeyPassword)).getText().toString().trim();
        String alias = ((EditText) v.findViewById(R.id.etKeyAlias)).getText().toString().trim();
        String aliasPass = ((EditText) v.findViewById(R.id.etAliasPassword)).getText().toString().trim();
        
        if (password.isEmpty() || alias.isEmpty() || aliasPass.isEmpty()) {
            Toast.makeText(this, R.string.err_fill_required_fields, Toast.LENGTH_SHORT).show();
            return;
        }

        RadioGroup rg = v.findViewById(R.id.rgKeyFormat);
        int checkedId = rg.getCheckedRadioButtonId();
        final String format;
        if (checkedId == R.id.rbBks) format = "BKS";
        else if (checkedId == R.id.rbPkcs12) format = "PKCS12";
        else format = "JKS";

        View progressView = LayoutInflater.from(this).inflate(R.layout.dialog_loading, null);
        ((TextView) progressView.findViewById(R.id.loadingText)).setText(getString(R.string.generating_key, format));
        AlertDialog progress = new AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setView(progressView)
                .setCancelable(false)
                .create();
        progress.show();
        if (progress.getWindow() != null) {
            progress.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            progress.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.90), android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        new Thread(() -> {
            try {
                SignerService.CertInfo certInfo = new SignerService.CertInfo();
                if (((androidx.appcompat.widget.SwitchCompat) v.findViewById(R.id.switchMoreOptions)).isChecked()) {
                    certInfo.country = ((EditText) v.findViewById(R.id.etCountry)).getText().toString();
                }

                KeyStore ks = SignerService.generateKeyStore(format, password, alias, aliasPass, certInfo);
                File keyFile = new File(keysDir, alias + "." + format.toLowerCase());
                SignerService.saveKeyStore(ks, keyFile, password);
                
                KeyConfig config = new KeyConfig();
                config.isDefault = false;
                config.alias = alias;
                config.password = password;
                config.aliasPassword = aliasPass;
                config.format = format;
                SignerService.saveKeyMetadata(KeyManagementActivity.this, keyFile.getName(), config);
                
                runOnUiThread(() -> {
                    progress.dismiss();
                    dialog.dismiss();
                    loadKeys();
                    
                    Toast.makeText(this, getString(R.string.msg_file_saved_in, keyFile.getAbsolutePath()), Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    progress.dismiss();
                    Toast.makeText(this, getString(R.string.error_prefix, e.getMessage()), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private class KeyAdapter extends RecyclerView.Adapter<KeyAdapter.VH> {
        private final List<File> list;
        KeyAdapter(List<File> list) { this.list = list; }
        @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            return new VH(LayoutInflater.from(p.getContext()).inflate(R.layout.item_signing_key, p, false));
        }
        @Override public void onBindViewHolder(@NonNull VH h, int pos) {
            File f = list.get(pos);
            h.tvName.setText(f.getName());
            String format = f.getName().substring(f.getName().lastIndexOf('.') + 1).toUpperCase();
            h.tvFormat.setText(format);
            
            h.btnDelete.setOnClickListener(v -> {
                new AlertDialog.Builder(KeyManagementActivity.this, R.style.CustomAlertDialog)
                        .setTitle(R.string.delete)
                        .setMessage(R.string.delete_key_msg)
                        .setPositiveButton(R.string.yes, (d, w) -> {
                            if (f.delete()) loadKeys();
                        })
                        .setNegativeButton(R.string.no, null)
                        .show();
            });
        }
        @Override public int getItemCount() { return list.size(); }
        class VH extends RecyclerView.ViewHolder {
            TextView tvName, tvFormat; ImageView btnDelete;
            VH(View v) { 
                super(v); 
                tvName = v.findViewById(R.id.tvKeyName); 
                tvFormat = v.findViewById(R.id.tvKeyFormat);
                btnDelete = v.findViewById(R.id.btnDeleteKey);
            }
        }
    }
}
