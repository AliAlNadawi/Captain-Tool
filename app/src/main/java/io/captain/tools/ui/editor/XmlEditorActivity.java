package io.captain.tools.ui.editor;

import io.captain.tools.R;
import io.captain.tools.data.repository.ApkRepository;
import io.captain.tools.ui.common.BaseActivity;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.Toolbar;

import com.google.android.material.snackbar.Snackbar;

import io.github.rosemoe.sora.widget.CodeEditor;
import io.github.rosemoe.sora.widget.EditorSearcher;
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme;
import io.github.rosemoe.sora.event.LongPressEvent;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.FileHeader;
import io.captain.tools.ZApp;
import io.captain.tools.ui.main.MainActivity;
import io.captain.tools.viewmodel.FilePaneViewModel;

import androidx.recyclerview.widget.RecyclerView;
import android.text.Editable;
import android.text.TextWatcher;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import io.captain.tools.core.axml.AXMLPrinter;
import com.apk.axml.aXMLEncoder;
import io.captain.tools.core.editor.ManualTranslationHelper;
import io.captain.tools.util.ZLog;
import io.captain.tools.util.UIUtils;

/**
 * Professional XML / text editor built on Sora Editor.
 * Optimized for APK modding and instant saving.
 */
@dagger.hilt.android.AndroidEntryPoint
public class XmlEditorActivity extends BaseEditorActivity {

    private String  filePath;
    private String  originalPath;
    private String  fileName;
    private boolean isReadOnly   = false;
    private boolean isBinary     = false;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private TextView tvCursorPosition, tvFileType, tvLoadingStatus;
    private RecyclerView rvSymbolShortcut;

    private final androidx.activity.result.ActivityResultLauncher<String> pickTranslationLauncher = registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.GetContent(), uri -> {
        if (uri != null) {
            performImport(uri);
        }
    });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UIUtils.setStatusBarColorCompat(getWindow(), 0xFF1E1E1E, false);
        setContentView(R.layout.activity_xml_editor);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null)
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        initBaseEditorViews();
        initModernViews();
        setupEditor();
        setupCursorPositionTracker();

        filePath = getIntent().getStringExtra("filePath");
        originalPath = getIntent().getStringExtra("originalPath");
        String content = getIntent().getStringExtra("content");
        String title   = getIntent().getStringExtra("title");

        if (content != null) {
            isReadOnly = !getIntent().hasExtra("isArscEdit");
            originalText = content;
            editor.setText(content);
            setEditorTitle(title != null ? title : "Viewer");
        } else if (filePath != null) {
            File file = new File(filePath);
            fileName = file.getName();
            
            // Allow editing if explicitly requested or if it's a known temp location
            boolean isArscEdit = getIntent().getBooleanExtra("isArscEdit", false);
            isReadOnly = !isArscEdit && !file.canWrite() && !filePath.contains("editor_temp") && !filePath.contains("external_open") && !filePath.contains("arsc_xml_");
            
            setEditorTitle(title != null ? title : fileName);
            loadXml();
        } else {
            finish();
            return;
        }

        editor.setEditable(!isReadOnly);
        if (isReadOnly && getSupportActionBar() != null) {
            getSupportActionBar().setSubtitle(R.string.read_only_subtitle);
        }

        getOnBackPressedDispatcher().addCallback(this,
                new androidx.activity.OnBackPressedCallback(true) {
                    @Override public void handleOnBackPressed() {
                        closeSearch();
                        if (isModified()) {
                            showExitConfirmationDialog();
                        } else {
                            finish();
                        }
                    }
                });
    }

    @Override
    protected void onSaveRequested() {
        saveXml();
    }

    @Override
    public boolean isModified() {
        return !originalText.equals(editor.getText().toString());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
        editor.release();
    }

    private void initModernViews() {
        tvCursorPosition = findViewById(R.id.tvCursorPosition);
        tvFileType = findViewById(R.id.tvFileType);
        tvLoadingStatus = findViewById(R.id.tvLoadingStatus);
        rvSymbolShortcut = findViewById(R.id.rvSymbolShortcut);
    }

    private void setupEditor() {
        editor.setColorScheme(io.captain.tools.ui.editor.engine.TextMateHub.INSTANCE.getColorScheme(this));
        editor.setEditorLanguage(io.captain.tools.ui.editor.engine.TextMateHub.INSTANCE.createLanguage(this, "xml"));
        editor.setLineNumberEnabled(true);
        editor.setTextSize(14f);
    }

    private void setupCursorPositionTracker() {
        editor.subscribeEvent(io.github.rosemoe.sora.event.SelectionChangeEvent.class, (event, unsubscribe) -> {
            int line = event.getLeft().line + 1;
            int col  = event.getLeft().column + 1;
            runOnUiThread(() -> tvCursorPosition.setText("Ln " + line + ", Col " + col));
        });
    }

    private void loadXml() {
        editorLoading.setVisibility(View.VISIBLE);
        executor.execute(() -> {
            try {
                byte[] raw = readFile(filePath);
                String content = decodeXml(raw);
                io.github.rosemoe.sora.text.Content soraContent = new io.github.rosemoe.sora.text.Content(content);

                runOnUiThread(() -> {
                    originalText = content;
                    editor.setText(soraContent);
                    tvFileType.setText(isBinary ? "AXML" : "XML");
                    editorLoading.setVisibility(View.GONE);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    editorLoading.setVisibility(View.GONE);
                    showSnackbar("Load failed: " + e.getMessage(), true);
                });
            }
        });
    }

    private void saveXml() {
        if (isReadOnly) { 
            showSnackbar(getString(R.string.read_only_file), true);
            return;
        }
        String content = editor.getText().toString();

        executor.execute(() -> {
            try {
                byte[] dataToSave;
                if (isBinary) {
                    dataToSave = new aXMLEncoder().encodeString(this, content);
                } else {
                    dataToSave = content.getBytes(StandardCharsets.UTF_8);
                }

                try (FileOutputStream fos = new FileOutputStream(new File(filePath))) {
                    fos.write(dataToSave);
                }

                runOnUiThread(() -> {
                    originalText = content;
                    showSnackbar(getString(R.string.save_success), false);
                    returnResult();
                });
            } catch (Exception e) {
                runOnUiThread(() -> showSnackbar("Save failed: " + e.getMessage(), true));
            }
        });
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_xml_editor, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_export_translation) {
            saveXml();
            io.captain.tools.model.FileModel fm = new io.captain.tools.model.FileModel(new File(filePath));
            File exported = ManualTranslationHelper.INSTANCE.exportNumberedStringsToFile(this, fm);
            if (exported != null) {
                Uri uri = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".provider", exported);
                Intent shareIntent = new Intent(Intent.ACTION_SEND);
                shareIntent.setType("text/plain");
                shareIntent.putExtra(Intent.EXTRA_STREAM, uri);
                shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(shareIntent, getString(R.string.share)));
            }
            return true;
        } else if (id == R.id.action_import_translation) {
            pickTranslationLauncher.launch("text/plain");
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void performImport(Uri uri) {
        File temp = new File(getCacheDir(), "imported_trans_" + System.currentTimeMillis() + ".txt");
        try (InputStream is = getContentResolver().openInputStream(uri);
             FileOutputStream fos = new FileOutputStream(temp)) {
            if (is == null) throw new Exception("Could not open stream");
            byte[] buffer = new byte[8192];
            int read;
            while ((read = is.read(buffer)) != -1) fos.write(buffer, 0, read);
            
            String content = editor.getText().toString();
            // Backup current content to temp file for the helper
            File tempXml = File.createTempFile("xml_trans_ref", ".xml", getCacheDir());
            try (FileOutputStream out = new FileOutputStream(tempXml)) {
                out.write(content.getBytes(StandardCharsets.UTF_8));
            }
            
            io.captain.tools.model.FileModel fm = new io.captain.tools.model.FileModel(tempXml);
            String result = ManualTranslationHelper.INSTANCE.applyNumberedTranslationFromFile(this, fm, temp);
            
            if (result != null && result.startsWith("Applied")) {
                String newContent = io.captain.tools.util.FileUtils.readTextFile(tempXml);
                editor.setText(newContent);
                showSnackbar(result, false);
            } else {
                showSnackbar(result != null ? result : "Import failed", true);
            }
            if (temp.exists()) temp.delete();
            if (tempXml.exists()) tempXml.delete();
        } catch (Exception e) {
            showSnackbar("Error: " + e.getMessage(), true);
        }
    }

    private void returnResult() {
        Intent data = new Intent();
        data.putExtra("filePath", filePath);
        data.putExtra("originalPath", originalPath);
        
        // Ensure ArscEditorActivity gets the correct extra key for temp files
        if (filePath != null && filePath.contains("arsc_xml_")) {
            data.putExtra("tempFilePath", filePath);
        }

        // MT Manager Strategy: Return build_map for APK entries
        if (originalPath != null && originalPath.contains("!")) {
            HashMap<String, String> buildMap = new HashMap<>();
            buildMap.put(originalPath, filePath);
            data.putExtra("build_map", buildMap);
        }
        
        setResult(RESULT_OK, data);
        finish();
    }

    private void setEditorTitle(String title) {
        if (getSupportActionBar() != null) getSupportActionBar().setTitle(title);
    }

    private void showSnackbar(String message, boolean isError) {
        View root = findViewById(android.R.id.content);
        Snackbar sb = Snackbar.make(root, message, Snackbar.LENGTH_SHORT);
        sb.getView().setBackgroundColor(isError ? 0xFFB71C1C : 0xFF1B5E20);
        sb.show();
    }

    private byte[] readFile(String path) throws Exception {
        if (path.contains("!")) {
            String[] parts = path.split("!", 2);
            File archiveFile = new File(parts[0]);
            String entryName = parts[1];
            try (ZipFile zip = new ZipFile(archiveFile)) {
                if (zip.isEncrypted()) {
                    // Logic to get password from MainActivity if needed
                }
                FileHeader entry = zip.getFileHeader(entryName);
                if (entry == null) throw new Exception("Entry not found: " + entryName);
                try (InputStream is = zip.getInputStream(entry)) {
                    return toByteArray(is);
                }
            }
        } else {
            try (FileInputStream fis = new FileInputStream(new File(path))) {
                return toByteArray(fis);
            }
        }
    }

    private byte[] toByteArray(InputStream is) throws Exception {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[65536];
        int n;
        while ((n = is.read(tmp)) != -1) buf.write(tmp, 0, n);
        return buf.toByteArray();
    }

    private String decodeXml(byte[] data) {
        if (data.length > 4 && data[0] == 0x03 && data[1] == 0x00 && data[2] == 0x08 && data[3] == 0x00) {
            isBinary = true;
            try {
                return new AXMLPrinter().convertXml(data);
            } catch (Throwable e) {
                ZLog.e("XmlEditor: Failed to decode AXML: " + e.getMessage());
            }
        }
        isBinary = false;
        return new String(data, StandardCharsets.UTF_8);
    }
}
