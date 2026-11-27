package io.captain.tools.ui.editor;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.LightingColorFilter;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.RectShape;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import io.captain.tools.R;
import io.captain.tools.core.signature.SignUtil;
import com.aefyr.pseudoapksigner.IOUtils;
import com.aefyr.pseudoapksigner.PseudoApkSigner;
import com.apk.axml.aXMLEncoder;
import com.github.angads25.filepicker.model.DialogConfigs;
import com.github.angads25.filepicker.model.DialogProperties;
import com.github.angads25.filepicker.view.FilePickerDialog;
import com.starry.FileUtils;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import android.widget.RelativeLayout;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import io.captain.tools.core.axml.AXMLPrinter;
import io.captain.tools.ui.editor.component.SearchOverlay;
import io.captain.tools.ui.editor.engine.CaptainEditorView;
import io.github.rosemoe.sora.widget.CodeEditor;
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme;

/** @noinspection deprecation*/
import io.captain.tools.ui.common.BaseActivity;

@dagger.hilt.android.AndroidEntryPoint
public class ManifestEditorActivity extends BaseActivity {

    private static final int REQUEST_CODE_DECODE_XML = 1;
    private static final int REQUEST_CODE_OPEN_FILE_MANAGER_TO_SAVE_ENCODED_XML = 2;
    private static final int REQUEST_CODE_SAVE_ENCODED_XML = 4;
    private static final int REQUEST_CODE_SAVE_DECODED_XML_FROM_STRING = 5;

    private CodeEditor editor;
    private boolean useRegex;
    private boolean isAPK;
    private Uri zipUriForRepacking;
    private Uri sourceUri;
    private InputStream is;
    public static int bgColor = 0xFF000000;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Professional Theme with Status Bar Handling
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window w = getWindow();
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
            w.setStatusBarColor(0xFF1E1E1E);
            w.setNavigationBarColor(0xFF000000);
        }
        
        setContentView(R.layout.activity_manifest_editor);
        
        // Handle Status Bar Padding for the Toolbar
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            findViewById(R.id.editStuff).setOnApplyWindowInsetsListener((v, insets) -> {
                v.setPadding(v.getPaddingLeft(), insets.getSystemWindowInsetTop(), v.getPaddingRight(), v.getPaddingBottom());
                return insets;
            });
        }

        editor = findViewById(R.id.editor);
        setupEditor();

        SharedPreferences settings = getSharedPreferences("set", Context.MODE_PRIVATE);
        useRegex = settings.getBoolean("useRegex", false);

        // Initial centered buttons
        findViewById(R.id.decodeButton).setOnClickListener(v -> openFilePickerOrStartProcessing(REQUEST_CODE_DECODE_XML));
        findViewById(R.id.encodeButton).setOnClickListener(v -> openFilePickerOrStartProcessing(REQUEST_CODE_OPEN_FILE_MANAGER_TO_SAVE_ENCODED_XML));

        // Save Button (MT Manager Style)
        findViewById(R.id.saveButton).setOnClickListener(v -> saveChanges());

        // Undo/Redo Buttons
        findViewById(R.id.btn_undo).setOnClickListener(v -> {
            if (editor.canUndo()) editor.undo();
        });
        findViewById(R.id.btn_redo).setOnClickListener(v -> {
            if (editor.canRedo()) editor.redo();
        });

        // Search Overlay Setup
        View searchOverlayLayout = findViewById(R.id.search_overlay_layout);
        if (searchOverlayLayout != null) {
            SearchOverlay searchOverlay = new SearchOverlay(searchOverlayLayout, editor);
            View btnSearch = findViewById(R.id.btn_search);
            if (btnSearch != null) {
                btnSearch.setOnClickListener(v -> {
                    if (searchOverlay.isVisible()) {
                        searchOverlay.hide();
                    } else {
                        searchOverlay.show(true);
                    }
                });
            }

            // Dynamic Soft Keyboard (IME) Insets Handler
            View mainRoot = findViewById(R.id.main);
            if (mainRoot != null) {
                ViewCompat.setOnApplyWindowInsetsListener(mainRoot, (v, insets) -> {
                    int imeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
                    int systemBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
                    int bottomMargin = Math.max(imeHeight, systemBottom);

                    if (searchOverlayLayout.getLayoutParams() instanceof RelativeLayout.LayoutParams) {
                        RelativeLayout.LayoutParams lp = (RelativeLayout.LayoutParams) searchOverlayLayout.getLayoutParams();
                        lp.bottomMargin = bottomMargin;
                        searchOverlayLayout.setLayoutParams(lp);
                    }
                    return insets;
                });
            }
        }

        View btnBack = findViewById(R.id.btn_back);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        handleIntent(getIntent());
    }

    private void setupEditor() {
        if (editor instanceof CaptainEditorView) {
            ((CaptainEditorView) editor).applyDalvikusTheme();
        }
        
        editor.setColorScheme(io.captain.tools.ui.editor.engine.TextMateHub.INSTANCE.getColorScheme(this));
        editor.setEditorLanguage(io.captain.tools.ui.editor.engine.TextMateHub.INSTANCE.createLanguage(this, "xml"));
        editor.setLineNumberEnabled(true);
        editor.setWordwrap(true);
        editor.setTextSize(14f);
        editor.setHighlightCurrentLine(true);

        editor.setOnLongClickListener(v -> {
            int offset = editor.getCursor().getLeft();
            String text = editor.getText().toString();
            
            // Heuristic: Find word under cursor
            int start = offset;
            while (start > 0 && isResourceChar(text.charAt(start - 1))) start--;
            int end = offset;
            while (end < text.length() && isResourceChar(text.charAt(end))) end++;
            
            if (start < end) {
                String selected = text.substring(start, end);
                if (selected.contains("permission.")) {
                    showJumpToAppOpsDialog(selected);
                    return true;
                }
            }
            return false;
        });
    }

    private boolean isResourceChar(char c) {
        return Character.isLetterOrDigit(c) || c == '.' || c == '_';
    }

    private void showJumpToAppOpsDialog(String permission) {
        String opName = permission.substring(permission.lastIndexOf(".") + 1);
        new androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle("Permission Link")
                .setMessage("Do you want to manage '" + opName + "' in system App Ops?")
                .setPositiveButton("JUMP", (d, w) -> {
                    Intent intent = new Intent(this, io.captain.tools.ui.apps.details.AppOpsActivity.class);
                    // Pass current package or resolver
                    intent.putExtra("packageName", getIntent().getStringExtra("packageName"));
                    intent.putExtra("targetOp", opName);
                    startActivity(intent);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        Uri data = intent.getData();
        if (Intent.ACTION_SEND.equals(action)) {
            data = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        }
        if (data != null) processSharedFile(data);
    }

    private void saveChanges() {
        String xml = editor.getText().toString().trim();
        if (TextUtils.isEmpty(xml)) return;

        try {
            byte[] encodedData = new aXMLEncoder().encodeString(this, xml);
            io.captain.tools.util.ZLog.d("Save: Encoded XML size: " + encodedData.length);
            File tempFile = new File(getCacheDir(), "AndroidManifest_modified.xml");
            try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                fos.write(encodedData);
            }

            if (zipUriForRepacking != null) {
                String apkPath = FileUtils.getPath(zipUriForRepacking, this);
                String originalPath = apkPath + "!AndroidManifest.xml";
                
                HashMap<String, String> buildMap = new HashMap<>();
                buildMap.put(originalPath, tempFile.getAbsolutePath());
                
                Intent result = new Intent();
                result.putExtra("build_map", buildMap);
                setResult(RESULT_OK, result);
                finish();
            } else if (sourceUri != null) {
                // PRO-FIX: Direct Standalone Save via ContentResolver
                try (OutputStream os = getContentResolver().openOutputStream(sourceUri)) {
                    if (os != null) {
                        os.write(encodedData);
                    }
                }
                
                Intent result = new Intent();
                // Return result to trigger MainActivity UI updates
                result.putExtra("filePath", tempFile.getAbsolutePath());
                try {
                    result.putExtra("originalPath", FileUtils.getPath(sourceUri, this));
                } catch (Exception ignored) {}
                
                setResult(RESULT_OK, result);
                Toast.makeText(this, R.string.success, Toast.LENGTH_SHORT).show();
                finish();
            } else {
                Toast.makeText(this, R.string.success, Toast.LENGTH_LONG).show();
            }
        } catch (Exception e) {
            showError(e);
        }
    }

    private void decode(InputStream check) {
        try {
            BufferedReader br;
            StringBuilder content = new StringBuilder();
            String line;
            if (check != null && (line = (br = new BufferedReader(new InputStreamReader(check))).readLine()) != null && line.startsWith("<?xml version=")) {
                content.append(line);
                while ((line = br.readLine()) != null) {
                    content.append("\n").append(line);
                }
            } else {
                content = new StringBuilder(new AXMLPrinter().convertXml(is).trim());
            }
            
            editor.setText(content.toString());

            // Switch UI to Editor mode
            findViewById(R.id.initial_container).setVisibility(View.GONE);
            findViewById(R.id.editBar).setVisibility(View.VISIBLE);
            editor.setVisibility(View.VISIBLE);
            editor.rerunAnalysis();

        } catch (IOException e) {
            showError(e);
        }
    }

    private void processSharedFile(Uri sharedUri) {
        try {
            this.sourceUri = sharedUri;
            final String filename = getOriginalFileName(this, sharedUri);
            if (filename != null && (filename.endsWith("apk") || filename.endsWith("apkm") || filename.endsWith("zip"))) {
                InputStream zipInputStream = getContentResolver().openInputStream(sharedUri);
                is = getAndroidManifestInputStreamFromZip(zipInputStream);
                zipUriForRepacking = sharedUri;
                isAPK = true;
                decode(null);
            } else {
                is = getContentResolver().openInputStream(sharedUri);
                decode(getContentResolver().openInputStream(sharedUri));
            }
        } catch (IOException e) {
            showError(e);
        }
    }

    private InputStream getAndroidManifestInputStreamFromZip(InputStream zipInputStream) throws IOException {
        ZipInputStream zipInput = new ZipInputStream(new BufferedInputStream(zipInputStream));
        ZipEntry entry;
        while ((entry = zipInput.getNextEntry()) != null) {
            if (entry.getName().equals("AndroidManifest.xml")) {
                ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
                byte[] buffer = new byte[1024];
                int length;
                while ((length = zipInput.read(buffer)) != -1) {
                    outputStream.write(buffer, 0, length);
                }
                return new ByteArrayInputStream(outputStream.toByteArray());
            } else if (entry.getName().equals("base.apk")) return getAndroidManifestInputStreamFromZip(zipInput);
            zipInput.closeEntry();
        }
        return null;
    }

    public static String getOriginalFileName(Context context, Uri uri) {
        String result = null;
        try {
            if (Objects.equals(uri.getScheme(), "content")) {
                try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                        if (index != -1) result = cursor.getString(index);
                    }
                }
            }
            if (result == null) {
                result = uri.getPath();
                int cut = Objects.requireNonNull(result).lastIndexOf('/');
                if (cut != -1) result = result.substring(cut + 1);
            }
        } catch (Exception ignored) {
            result = "file";
        }
        return result;
    }

    private void openFilePickerOrStartProcessing(int requestCode) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        String[] mimeTypes = {"application/vnd.android.package-archive", "application/zip", "application/octet-stream", "text/plain", "text/xml"};
        intent.putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes);
        startActivityForResult(intent, requestCode);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) {
                try {
                    switch (requestCode) {
                        case REQUEST_CODE_DECODE_XML:
                            processSharedFile(uri);
                            break;
                        case REQUEST_CODE_OPEN_FILE_MANAGER_TO_SAVE_ENCODED_XML:
                            is = getContentResolver().openInputStream(uri);
                            openFileManagerToSaveEncodedXML();
                            break;
                        case REQUEST_CODE_SAVE_ENCODED_XML:
                            byte[] encodedData;
                            String xml = editor.getText().toString().trim();
                            encodedData = TextUtils.isEmpty(xml) ? encodeFromFile() : new aXMLEncoder().encodeString(this, xml);
                            try (OutputStream fos = FileUtils.getOutputStream(uri, this)) {
                                fos.write(encodedData);
                                Toast.makeText(this, getString(R.string.success), Toast.LENGTH_SHORT).show();
                            }
                    }
                } catch (Exception e) {
                   showError(e);
                }
            }
        }
    }

    private void showError(String error) {
        runOnUiThread(() -> {
            Toast.makeText(this, error, Toast.LENGTH_LONG).show();
        });
    }

    private void showError(Exception e) {
        showError(e.toString());
    }

    private byte[] encodeFromFile() throws XmlPullParserException, IOException {
        XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
        factory.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        XmlPullParser parser = factory.newPullParser();
        parser.setInput(is, "UTF-8");
        return aXMLEncoder.encode(getApplicationContext(), parser);
    }

    private void openFileManagerToSaveEncodedXML() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/xml");
        intent.putExtra(Intent.EXTRA_TITLE, "AndroidManifest.xml");
        startActivityForResult(intent, REQUEST_CODE_SAVE_ENCODED_XML);
    }

    @Override
    protected void onPause() {
        SharedPreferences.Editor e = getSharedPreferences("set", Context.MODE_PRIVATE).edit()
                .putBoolean("useRegex", useRegex);
        e.apply();
        super.onPause();
    }
}
