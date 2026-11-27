package io.captain.tools.ui.editor;

import io.captain.tools.ui.common.BaseActivity;
import io.captain.tools.R;
import io.captain.tools.ZApp;
import io.captain.tools.core.system.TaskScheduler;
import io.captain.tools.core.dex.ExecutionLock;
import io.captain.tools.core.editor.ManualTranslationHelper;
import io.captain.tools.data.repository.ApkRepository;
import io.captain.tools.data.repository.ArscRepository;
import io.captain.tools.viewmodel.ArscViewModel;
import java.io.Serializable;
import io.captain.tools.model.ArscPackage;
import io.captain.tools.model.ArscType;
import io.captain.tools.model.ArscConfig;
import io.captain.tools.model.ArscEntry;
import io.captain.tools.util.UIUtils;
import io.captain.tools.util.ZLog;
import io.captain.tools.ui.main.MainActivity;
import io.captain.tools.viewmodel.FilePaneViewModel;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.AsyncListDiffer;
import androidx.recyclerview.widget.DiffUtil;
import java.util.Objects;
import java.util.Comparator;
import java.util.stream.Collectors;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.FileHeader;

import dagger.hilt.android.AndroidEntryPoint;
import javax.inject.Inject;

@AndroidEntryPoint
public class ArscEditorActivity extends BaseActivity {

    // ─────────────────────────────────────────────
    //  DI + ViewModel
    // ─────────────────────────────────────────────
    @Inject ArscRepository arscRepository;
    private ArscViewModel viewModel;

    // ─────────────────────────────────────────────
    //  UI
    // ─────────────────────────────────────────────
    private ViewPager2 viewPager;
    private TabLayout tabLayout;
    private MenuItem undoMenuItem;
    private MenuItem redoMenuItem;

    // ─────────────────────────────────────────────
    //  حالة الملف (للتوجيه فقط — البيانات في ViewModel)
    // ─────────────────────────────────────────────
    private String filePath;
    private String originalPath;
    private ArscConfig lastOpenedConfig = null;

    // ─────────────────────────────────────────────
    //  Activity Result Launchers
    // ─────────────────────────────────────────────
    private final ActivityResultLauncher<String> importTranslationLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) performImport(uri);
            });

    private final ActivityResultLauncher<Intent> xmlEditorLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Intent data = result.getData();
                    String tempPath = data.getStringExtra("tempFilePath");
                    Map<String, String> buildMap = null;
                    try {
                        Serializable serializable = data.getSerializableExtra("build_map");
                        if (serializable instanceof Map) {
                            buildMap = (Map<String, String>) serializable;
                        }
                    } catch (Exception ignored) {}

                    if (buildMap != null && !buildMap.isEmpty()) {
                        performBatchApkUpdate(buildMap);
                    } else if (tempPath != null) {
                        try {
                            File tempFile = new File(tempPath);
                            String xmlText = io.captain.tools.util.FileUtils.readTextFile(tempFile);
                            tempFile.delete();
                            if (xmlText != null && lastOpenedConfig != null) {
                                applyXmlChangesInBackground(lastOpenedConfig, xmlText);
                            }
                        } catch (Exception e) { ZLog.e("ArscEditor: Error reading temp", e); }
                    }
                }
            });

    // ─────────────────────────────────────────────
    //  onCreate
    // ─────────────────────────────────────────────
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UIUtils.setStatusBarColorCompat(getWindow(), 0xFF1E1E1E, false);
        setContentView(R.layout.activity_arsc_editor);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        viewPager = findViewById(R.id.viewPager);
        tabLayout  = findViewById(R.id.tabLayout);

        filePath = getIntent().getStringExtra("filePath");
        originalPath = getIntent().getStringExtra("originalPath");
        if (filePath == null) { finish(); return; }

        String displayName = filePath.contains("!") ? filePath.split("!", 2)[1] : new File(filePath).getName();
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(R.string.apk_editor);
            getSupportActionBar().setSubtitle(displayName);
        }

        viewPager.setAdapter(new ArscPagerAdapter(this));
        viewPager.setOffscreenPageLimit(3);
        new TabLayoutMediator(tabLayout, viewPager, (tab, pos) -> {
            String[] titles = { getString(R.string.tab_explorer), getString(R.string.search), getString(R.string.tab_strings) };
            tab.setText(titles[pos]);
        }).attach();

        // ── ViewModel ──
        viewModel = new ViewModelProvider(this).get(ArscViewModel.class);
        observeViewModel();

        // ── تحميل البيانات إذا لم تكن محمّلة بعد ──
        if (viewModel.getLoadState().getValue() instanceof ArscViewModel.LoadState.Idle ||
                viewModel.getLoadState().getValue() instanceof ArscViewModel.LoadState.Error) {
            viewModel.load(filePath, originalPath);
        }

        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                Boolean modified = viewModel.isModified().getValue();
                if (modified != null && modified) showExitConfirmation();
                else finish();
            }
        });
    }

    // ─────────────────────────────────────────────
    //  Observing ViewModel (via LiveData — Java interop)
    // ─────────────────────────────────────────────
    private void observeViewModel() {
        // حالة التحميل
        viewModel.getLoadStateLive().observe(this, state -> {
            if (state instanceof ArscViewModel.LoadState.Loading) {
                findViewById(R.id.loadingOverlay).setVisibility(View.VISIBLE);
            } else if (state instanceof ArscViewModel.LoadState.Success) {
                ArscViewModel.LoadState.Success s = (ArscViewModel.LoadState.Success) state;
                findViewById(R.id.loadingOverlay).setVisibility(View.GONE);
                notifyFragments(s.getPackageName(), s.getPackages(), s.getStringPool());
            } else if (state instanceof ArscViewModel.LoadState.Error) {
                ArscViewModel.LoadState.Error err = (ArscViewModel.LoadState.Error) state;
                findViewById(R.id.loadingOverlay).setVisibility(View.GONE);
                Toast.makeText(this, getString(R.string.err_arsc_load, err.getMessage()), Toast.LENGTH_LONG).show();
            }
        });

        // حالة الحفظ
        viewModel.getSaveStateLive().observe(this, state -> {
            if (state instanceof ArscViewModel.SaveState.Success) {
                ArscViewModel.SaveState.Success s = (ArscViewModel.SaveState.Success) state;
                Toast.makeText(this, R.string.save_success, Toast.LENGTH_SHORT).show();
                final Intent res = new Intent();
                res.putExtra("filePath", s.getOutputPath());
                if (originalPath != null && originalPath.contains("!")) {
                    res.putExtra("originalPath", originalPath);
                    res.putExtra("modified", true);
                }
                setResult(RESULT_OK, res);
                viewModel.resetSaveState();
            } else if (state instanceof ArscViewModel.SaveState.Error) {
                ArscViewModel.SaveState.Error err = (ArscViewModel.SaveState.Error) state;
                Toast.makeText(this, err.getMessage(), Toast.LENGTH_LONG).show();
                viewModel.resetSaveState();
            }
        });

        // Undo / Redo availability
        viewModel.getUndoAvailable().observe(this, available -> {
            if (undoMenuItem != null) undoMenuItem.setEnabled(available != null && available);
        });
        viewModel.getRedoAvailable().observe(this, available -> {
            if (redoMenuItem != null) redoMenuItem.setEnabled(available != null && available);
        });

        // Toast events (one-shot)
        viewModel.getToastEvent().observe(this, msg -> {
            if (msg != null) {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                viewModel.clearToastEvent();
            }
        });

        // Entry changed events (one-shot)
        viewModel.getEntryChangedEvent().observe(this, entry -> {
            if (entry != null) {
                notifyEntryChanged(entry);
                viewModel.clearEntryChangedEvent();
            }
        });
    }


    // ─────────────────────────────────────────────
    //  إشعار الـ Fragments بالبيانات
    // ─────────────────────────────────────────────
    public void notifyFragments(String pkgName, List<ArscPackage> packages, List<String> stringPool) {
        for (Fragment f : getSupportFragmentManager().getFragments()) {
            if (f instanceof ExplorerFragment) ((ExplorerFragment) f).onDataLoaded(pkgName, packages);
            else if (f instanceof StringsFragment) ((StringsFragment) f).onDataLoaded(stringPool);
            else if (f instanceof SearchFragment) {
                List<ArscType> allTypes = new ArrayList<>();
                for (ArscPackage p : packages) allTypes.addAll(p.types.values());
                ((SearchFragment) f).onDataLoaded(allTypes);
            }
        }
    }

    private void reloadData() {
        viewModel.load(filePath, originalPath);
    }

    // ─────────────────────────────────────────────
    //  Menu
    // ─────────────────────────────────────────────
    @Override public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_arsc_editor, menu);
        undoMenuItem = menu.findItem(R.id.action_undo);
        redoMenuItem = menu.findItem(R.id.action_redo);
        // تحديث الحالة الأولية
        Boolean undoAvail = viewModel.getUndoAvailable().getValue();
        Boolean redoAvail = viewModel.getRedoAvailable().getValue();
        if (undoMenuItem != null) undoMenuItem.setEnabled(undoAvail != null && undoAvail);
        if (redoMenuItem != null) redoMenuItem.setEnabled(redoAvail != null && redoAvail);
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home)            { onBackPressed(); return true; }
        else if (id == R.id.action_save)        { performSave(false); return true; }
        else if (id == R.id.action_undo)        { viewModel.undo(); return true; }
        else if (id == R.id.action_redo)        { viewModel.redo(); return true; }
        else if (id == R.id.action_export_translation) { performExport(); return true; }
        else if (id == R.id.action_import_translation) { importTranslationLauncher.launch("*/*"); return true; }
        else if (id == R.id.action_auto_translate)     { performAutoTranslate(); return true; }
        return super.onOptionsItemSelected(item);
    }

    // ─────────────────────────────────────────────
    //  الحفظ
    // ─────────────────────────────────────────────
    private void performSave(boolean finishAfter) {
        ArscViewModel.LoadState state = viewModel.getLoadState().getValue();
        if (!(state instanceof ArscViewModel.LoadState.Success)) return;

        View progressView = LayoutInflater.from(this).inflate(R.layout.dialog_loading, null);
        ((TextView) progressView.findViewById(R.id.loadingText)).setText(R.string.compiling_arsc);
        AlertDialog progressDialog = new AlertDialog.Builder(this).setView(progressView).setCancelable(false).create();
        progressDialog.show();

        ArscViewModel.LoadState.Success s = (ArscViewModel.LoadState.Success) state;
        viewModel.save(s.getPackages(), finishAfter, shouldFinish -> {
            progressDialog.dismiss();
            if (shouldFinish) finish();
            return kotlin.Unit.INSTANCE;
        });
    }

    // ─────────────────────────────────────────────
    //  حوار التعديل — نقطة الدخول
    // ─────────────────────────────────────────────
    public void showEditDialog(ArscEntry entry) {
        String val = entry.value;
        if ((val != null && val.startsWith("res/") && val.endsWith(".xml"))
                || (entry.name != null && entry.name.endsWith(".xml"))) {
            showXmlChoiceDialog(entry);
        } else {
            showActualEditDialog(entry);
        }
    }

    private void showXmlChoiceDialog(ArscEntry entry) {
        String[] options = { getString(R.string.edit_value), getString(R.string.xml_editor), getString(R.string.go_to_file) };
        new AlertDialog.Builder(this, R.style.CustomAlertDialog).setTitle(entry.name).setItems(options, (d, which) -> {
            if (which == 0) showActualEditDialog(entry);
            else if (which == 1) openXmlEditor(entry);
            else goToInExplorer(entry);
        }).show();
    }

    public void showActualEditDialog(ArscEntry entry) {
        // ── فحص النص المشترك ──
        ArscViewModel.LoadState state = viewModel.getLoadState().getValue();
        List<ArscPackage> packages = (state instanceof ArscViewModel.LoadState.Success)
                ? ((ArscViewModel.LoadState.Success) state).getPackages() : new ArrayList<>();
        int usageCount = viewModel.countSharedUsage(entry, packages);

        // ── Color Picker للألوان ──
        if (entry.rawDataType == 0x1C || entry.rawDataType == 0x1D) {
            showColorPickerDialog(entry, usageCount);
            return;
        }

        View dv = LayoutInflater.from(this).inflate(R.layout.dialog_edit_arsc_entry, null);
        EditText et = dv.findViewById(R.id.etValue);

        // عرض قيمة ذكية حسب النوع
        String displayValue = getSmartDisplayValue(entry);
        et.setText(displayValue);
        et.requestFocus();
        et.setSelection(et.getText().length());
        UIUtils.showKeyboard(et);

        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle(entry.name)
                .setView(dv)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String newValue = et.getText().toString();
                    if (!newValue.equals(displayValue)) {
                        viewModel.updateEntry(entry, newValue);
                    }
                })
                .setNegativeButton(R.string.cancel, null);

        StringBuilder msg = new StringBuilder(getString(R.string.type_label))
                .append(": ").append(typeName(this, entry.rawDataType));

        // إضافة تمثيل بشري للـ Dimension
        if (entry.rawDataType == 0x05) {
            msg.append("\n").append(getDimensionDisplay(entry.rawDataValue));
        }

        if (usageCount > 1) {
            msg.append("\n\n⚠ ").append(getString(R.string.msg_shared_string_warning,
                    String.valueOf(usageCount - 1)));
        }
        builder.setMessage(msg.toString());
        builder.show();
    }

    // ─────────────────────────────────────────────
    //  Color Picker احترافي
    // ─────────────────────────────────────────────
    private void showColorPickerDialog(ArscEntry entry, int usageCount) {
        View dv = LayoutInflater.from(this).inflate(R.layout.dialog_edit_arsc_entry, null);
        EditText et = dv.findViewById(R.id.etValue);

        // تحويل الـ int إلى hex color string
        String hexColor = String.format("#%08X", entry.rawDataValue);
        et.setText(hexColor);
        et.requestFocus();
        et.setSelection(et.getText().length());
        UIUtils.showKeyboard(et);

        // Preview سريع للون
        View colorPreview = new View(this);
        colorPreview.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 48));
        try {
            colorPreview.setBackgroundColor(Color.parseColor(hexColor));
        } catch (Exception ignored) {}

        // تحديث الـ preview عند التعديل
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                try { colorPreview.setBackgroundColor(Color.parseColor(s.toString())); } catch (Exception ignored) {}
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        // نضيف الـ preview فوق الـ EditText
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_edit_arsc_entry, null);
        EditText etColor = dialogView.findViewById(R.id.etValue);
        etColor.setText(hexColor);
        etColor.requestFocus();
        etColor.setSelection(etColor.getText().length());
        UIUtils.showKeyboard(etColor);

        // عرض preview مدمج في hint
        StringBuilder msg = new StringBuilder(getString(R.string.type_label))
                .append(": ").append(typeName(this, entry.rawDataType))
                .append("\n").append(getString(R.string.hint_color_format));
        if (usageCount > 1) {
            msg.append("\n⚠ ").append(getString(R.string.msg_shared_string_warning,
                    String.valueOf(usageCount - 1)));
        }

        new AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle(entry.name)
                .setMessage(msg.toString())
                .setView(dialogView)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String newColor = etColor.getText().toString().trim();
                    try {
                        Color.parseColor(newColor); // تحقق من الصلاحية
                        viewModel.updateEntry(entry, newColor);
                    } catch (Exception e) {
                        Toast.makeText(this, R.string.err_invalid_color, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ─────────────────────────────────────────────
    //  عرض ذكي لقيمة الـ Entry حسب نوعه
    // ─────────────────────────────────────────────
    private String getSmartDisplayValue(ArscEntry entry) {
        if (entry.value != null) return entry.value;
        switch (entry.rawDataType) {
            case 0x10: return String.valueOf(entry.rawDataValue);
            case 0x11: return String.format("0x%08X", entry.rawDataValue);
            case 0x12: return entry.rawDataValue != 0 ? "true" : "false";
            case 0x1C:
            case 0x1D: return String.format("#%08X", entry.rawDataValue);
            case 0x05: return getDimensionDisplay(entry.rawDataValue);
            default:   return String.format("0x%08X", entry.rawDataValue);
        }
    }

    // ─────────────────────────────────────────────
    //  Dimension display احترافي
    // ─────────────────────────────────────────────
    private String getDimensionDisplay(int rawValue) {
        // ARSC Dimension format: lower 4 bits = unit, upper bits = float mantissa
        int unit = rawValue & 0xF;
        // Android ARSC dimension units
        String[] units = { "px", "dp", "sp", "pt", "in", "mm", "?", "?" };
        float unitValue = decodeDimensionValue(rawValue);
        String unitStr = (unit < units.length) ? units[unit] : "?";
        if (unit < 6) {
            return String.format("%.2f%s (raw: 0x%08X)", unitValue, unitStr, rawValue);
        }
        return String.format("0x%08X", rawValue);
    }

    private float decodeDimensionValue(int rawValue) {
        // استخراج الجزء العشري (bits 4-31) كـ float مضغوط
        int mantissa = (rawValue >> 8) & 0xFFFFFF;
        int radix = (rawValue >> 4) & 0xF;
        float result;
        switch (radix) {
            case 0: result = mantissa; break;              // no fraction
            case 1: result = mantissa / 128.0f; break;    // 1/128
            case 2: result = mantissa / 32768.0f; break;  // 1/32768
            case 3: result = mantissa / 8388608.0f; break;// 1/8M
            default: result = mantissa; break;
        }
        return result;
    }

    // ─────────────────────────────────────────────
    //  String Pool Edit
    // ─────────────────────────────────────────────
    public void showStringPoolEditDialog(StringsFragment.StringItem item) {
        View dv = LayoutInflater.from(this).inflate(R.layout.dialog_edit_arsc_entry, null);
        EditText et = dv.findViewById(R.id.etValue);
        et.setText(item.text);
        et.requestFocus();
        et.setSelection(et.getText().length());
        UIUtils.showKeyboard(et);
        new AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle("String Index: " + item.index)
                .setView(dv)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String newVal = et.getText().toString();
                    if (!newVal.equals(item.text)) {
                        viewModel.updateStringPoolEntry(item.index, newVal);
                        // تحديث عرض StringsFragment
                        ArscViewModel.LoadState state = viewModel.getLoadState().getValue();
                        if (state instanceof ArscViewModel.LoadState.Success) {
                            ArscViewModel.LoadState.Success s = (ArscViewModel.LoadState.Success) state;
                            notifyFragments(s.getPackageName(), s.getPackages(), s.getStringPool());
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    // ─────────────────────────────────────────────
    //  Add / Delete Resource
    // ─────────────────────────────────────────────
    public void showAddResourceDialog(ArscPackage pkg, String typeName) {
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_add_arsc_resource, null);
        EditText etName = v.findViewById(R.id.etResName);
        EditText etValue = v.findViewById(R.id.etResValue);
        new AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle(getString(R.string.add_resource) + " (" + typeName + ")")
                .setView(v)
                .setPositiveButton(R.string.add, (d, w) -> {
                    String name = etName.getText().toString().trim();
                    String val = etValue.getText().toString().trim();
                    if (!name.isEmpty()) performAddResource(pkg, typeName, name, val);
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void performAddResource(ArscPackage pkg, String type, String name, String val) {
        TaskScheduler.submit(new TaskScheduler.Task("Add Resource", TaskScheduler.Priority.HIGH) {
            @Override public void onExecute() throws Exception {
                if (arscRepository.addResource(pkg, type, name, val)) {
                    runOnUiThread(() -> {
                        reloadData();
                        Toast.makeText(ArscEditorActivity.this, R.string.success, Toast.LENGTH_SHORT).show();
                    });
                }
            }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> Toast.makeText(ArscEditorActivity.this, e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        }.bind(this));
    }

    public void showDeleteResourceDialog(ArscEntry entry) {
        new AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle(R.string.delete)
                .setMessage(getString(R.string.msg_delete_confirm, entry.name))
                .setPositiveButton(R.string.delete, (d, w) -> performDeleteResource(entry))
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void performDeleteResource(ArscEntry entry) {
        TaskScheduler.submit(new TaskScheduler.Task("Delete Resource", TaskScheduler.Priority.HIGH) {
            @Override public void onExecute() throws Exception {
                if (arscRepository.deleteResource(entry)) {
                    runOnUiThread(() -> {
                        reloadData();
                        Toast.makeText(ArscEditorActivity.this, R.string.success, Toast.LENGTH_SHORT).show();
                    });
                }
            }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> Toast.makeText(ArscEditorActivity.this, e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        }.bind(this));
    }

    // ─────────────────────────────────────────────
    //  XML Editor
    // ─────────────────────────────────────────────
    public void openXmlEditor(ArscEntry entry) {
        String val = entry.value;
        if (val == null) return;
        String lowerVal = val.toLowerCase();
        if (!(lowerVal.endsWith(".xml") || lowerVal.endsWith(".axml")
                || lowerVal.endsWith(".txt") || lowerVal.endsWith(".json"))) {
            Toast.makeText(this, R.string.msg_not_text_resource, Toast.LENGTH_SHORT).show();
            return;
        }

        String apkPath = (originalPath != null && originalPath.contains("!"))
                ? originalPath.split("!", 2)[0]
                : (filePath.contains("!") ? filePath.split("!", 2)[0] : null);
        if (apkPath == null) { Toast.makeText(this, R.string.msg_standalone_arsc, Toast.LENGTH_SHORT).show(); return; }

        View pv = LayoutInflater.from(this).inflate(R.layout.dialog_loading, null);
        ((TextView) pv.findViewById(R.id.loadingText)).setText(R.string.processing);
        AlertDialog pd = new AlertDialog.Builder(this).setView(pv).setCancelable(false).create();
        pd.show();

        TaskScheduler.submit(new TaskScheduler.Task("Extract Resource File", TaskScheduler.Priority.HIGH, "ArscEditor") {
            @Override public void onExecute() throws Exception {
                String entryName = val.startsWith("/") ? val.substring(1) : val;
                String fullCompositePath = apkPath + "!" + entryName;
                File tempFile = File.createTempFile("res_edit_", "_" + new File(entryName).getName(), getCacheDir());
                byte[] data = arscRepository.readFileBytes(fullCompositePath);
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tempFile)) { fos.write(data); }
                runOnUiThread(() -> {
                    pd.dismiss();
                    Intent intent = new Intent(ArscEditorActivity.this, XmlEditorActivity.class);
                    intent.putExtra("filePath", tempFile.getAbsolutePath());
                    intent.putExtra("originalPath", fullCompositePath);
                    intent.putExtra("isArscEdit", true);
                    lastOpenedConfig = entry.parent;
                    xmlEditorLauncher.launch(intent);
                });
            }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> { pd.dismiss(); Toast.makeText(ArscEditorActivity.this, "Extraction failed: " + e.getMessage(), Toast.LENGTH_SHORT).show(); });
            }
        }.bind(this));
    }

    public void generateAndOpenXml(ArscConfig config) {
        View pv = LayoutInflater.from(this).inflate(R.layout.dialog_loading, null);
        ((TextView) pv.findViewById(R.id.loadingText)).setText(R.string.processing);
        AlertDialog pd = new AlertDialog.Builder(this).setView(pv).setCancelable(false).create();
        pd.show();
        TaskScheduler.submit(new TaskScheduler.Task("Generate XML", TaskScheduler.Priority.HIGH, "ArscEditor") {
            @Override public void onExecute() throws Exception {
                Map<String, Integer> nameCounts = new HashMap<>();
                for (ArscEntry e : config.entries) {
                    if (e.name != null) nameCounts.put(e.name, nameCounts.getOrDefault(e.name, 0) + 1);
                }
                StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n");
                for (ArscEntry e : config.entries) {
                    if (e.value != null) {
                        String xmlName = (nameCounts.getOrDefault(e.name, 0) > 1)
                                ? e.name + "_" + String.format("%08x", e.resourceId())
                                : e.name;
                        sb.append("    <").append(config.parent.name).append(" name=\"").append(xmlName).append("\">")
                          .append(ManualTranslationHelper.INSTANCE.xmlEscape(e.value))
                          .append("</").append(config.parent.name).append(">\n");
                    }
                }
                sb.append("</resources>");
                File temp = File.createTempFile("arsc_xml_", ".xml", getCacheDir());
                io.captain.tools.util.FileUtils.writeTextFile(temp, sb.toString());
                runOnUiThread(() -> {
                    pd.dismiss();
                    Intent intent = new Intent(ArscEditorActivity.this, XmlEditorActivity.class);
                    intent.putExtra("filePath", temp.getAbsolutePath());
                    intent.putExtra("title", config.parent.name + "/" + config.name + ".xml");
                    intent.putExtra("isArscEdit", true);
                    lastOpenedConfig = config;
                    xmlEditorLauncher.launch(intent);
                });
            }
            @Override public void onError(Exception e) { runOnUiThread(() -> { pd.dismiss(); Toast.makeText(ArscEditorActivity.this, e.getMessage(), Toast.LENGTH_SHORT).show(); }); }
        }.bind(this));
    }

    public void openPackageInfoEditor(ArscPackage pkg) {
        String xml = arscRepository.generatePackageInfoXml(pkg);
        if (xml == null) return;
        try {
            File temp = File.createTempFile("pkg_info_", ".xml", getCacheDir());
            io.captain.tools.util.FileUtils.writeTextFile(temp, xml);
            Intent intent = new Intent(this, XmlEditorActivity.class);
            intent.putExtra("filePath", temp.getAbsolutePath());
            intent.putExtra("title", pkg.name + "/package-info.xml");
            intent.putExtra("isArscEdit", true);
            xmlEditorLauncher.launch(intent);
        } catch (Exception e) {
            ZLog.e("ArscEditor: Failed to open package info editor", e);
            Toast.makeText(this, "Failed to open editor: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    public void goToInExplorer(ArscEntry entry) {
        String val = entry.value;
        if (val == null) return;
        String apkPath = (originalPath != null && originalPath.contains("!"))
                ? originalPath.split("!", 2)[0]
                : (filePath.contains("!") ? filePath.split("!", 2)[0] : null);
        if (apkPath == null) return;
        MainActivity ma = ZApp.getMainActivity();
        if (ma != null) {
            ma.navigateToFile(apkPath + "!" + (val.startsWith("/") ? val.substring(1) : val));
            finish();
        }
    }

    public void generateTypeInfoXml(ArscType type) {
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
        sb.append("<type id=\"0x").append(Integer.toHexString(type.id)).append("\">\n");
        if (!type.configs.isEmpty()) {
            for (ArscEntry entry : type.configs.get(0).entries) {
                sb.append("    <entry id=\"0x").append(Integer.toHexString(entry.resourceId()))
                  .append("\" name=\"").append(entry.name).append("\" />\n");
            }
        }
        sb.append("</type>");
        Intent intent = new Intent(this, XmlEditorActivity.class);
        intent.putExtra("content", sb.toString());
        intent.putExtra("title", type.name + "/type-info.xml");
        startActivity(intent);
    }

    // ─────────────────────────────────────────────
    //  تطبيق تغييرات XML على ARSC
    // ─────────────────────────────────────────────
    private void applyXmlChangesInBackground(ArscConfig config, String xml) {
        View pv = LayoutInflater.from(this).inflate(R.layout.dialog_loading, null);
        ((TextView) pv.findViewById(R.id.loadingText)).setText(R.string.processing);
        AlertDialog pd = new AlertDialog.Builder(this).setView(pv).setCancelable(false).create();
        pd.show();
        TaskScheduler.submit(new TaskScheduler.Task("Apply XML Changes", TaskScheduler.Priority.HIGH, "ArscEditor") {
            @Override public void onExecute() throws Exception {
                boolean ok = applyXmlChanges(config, xml);
                runOnUiThread(() -> {
                    pd.dismiss();
                    if (ok) {
                        Toast.makeText(ArscEditorActivity.this, R.string.changes_applied, Toast.LENGTH_SHORT).show();
                        ArscViewModel.LoadState state = viewModel.getLoadState().getValue();
                        if (state instanceof ArscViewModel.LoadState.Success) {
                            ArscViewModel.LoadState.Success s = (ArscViewModel.LoadState.Success) state;
                            notifyFragments(s.getPackageName(), s.getPackages(), s.getStringPool());
                        }
                    } else {
                        Toast.makeText(ArscEditorActivity.this, R.string.err_invalid_xml, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }.bind(this));
    }

    private boolean applyXmlChanges(ArscConfig config, String xml) {
        try {
            boolean changed = false;
            Map<String, Integer> nameCounts = new HashMap<>();
            for (ArscEntry e : config.entries) {
                if (e.name != null) nameCounts.put(e.name, nameCounts.getOrDefault(e.name, 0) + 1);
            }
            Map<String, ArscEntry> entryLookup = new HashMap<>();
            for (ArscEntry e : config.entries) {
                String xmlName = (nameCounts.getOrDefault(e.name, 0) > 1)
                        ? e.name + "_" + String.format("%08x", e.resourceId()) : e.name;
                entryLookup.put(xmlName, e);
            }
            org.xmlpull.v1.XmlPullParserFactory factory = org.xmlpull.v1.XmlPullParserFactory.newInstance();
            org.xmlpull.v1.XmlPullParser xpp = factory.newPullParser();
            xpp.setInput(new java.io.StringReader(xml));
            int eventType = xpp.getEventType();
            while (eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (eventType == org.xmlpull.v1.XmlPullParser.START_TAG && !xpp.getName().equals("resources")) {
                    String nameAttr = xpp.getAttributeValue(null, "name");
                    if (nameAttr != null) {
                        try {
                            String value = getInnerXml(xpp);
                            String unescaped = ManualTranslationHelper.INSTANCE.xmlUnescape(value);
                            ArscEntry e = entryLookup.get(nameAttr);
                            if (e != null && !java.util.Objects.equals(unescaped, e.value)) {
                                if (viewModel.updateEntry(e, unescaped)) changed = true;
                            }
                        } catch (Exception e) { ZLog.e("ArscEditor: Skip entry " + nameAttr, e); }
                    }
                }
                eventType = xpp.next();
            }
            return changed;
        } catch (Exception e) { ZLog.e("ArscEditor: XML Error", e); return false; }
    }

    private String getInnerXml(org.xmlpull.v1.XmlPullParser xpp) throws Exception {
        StringBuilder sb = new StringBuilder();
        int depth = 1;
        while (depth > 0) {
            int type = xpp.next();
            if (type == org.xmlpull.v1.XmlPullParser.END_TAG)       { depth--; if (depth > 0) sb.append("</").append(xpp.getName()).append(">"); }
            else if (type == org.xmlpull.v1.XmlPullParser.START_TAG) { depth++; sb.append("<").append(xpp.getName()); for (int i = 0; i < xpp.getAttributeCount(); i++) sb.append(" ").append(xpp.getAttributeName(i)).append("=\"").append(xpp.getAttributeValue(i)).append("\""); sb.append(">"); }
            else if (type == org.xmlpull.v1.XmlPullParser.TEXT)      { sb.append(xpp.getText()); }
            else if (type == org.xmlpull.v1.XmlPullParser.CDSECT)    { sb.append("<![CDATA[").append(xpp.getText()).append("]]>"); }
            else if (type == org.xmlpull.v1.XmlPullParser.ENTITY_REF){ sb.append("&").append(xpp.getName()).append(";"); }
            else if (type == org.xmlpull.v1.XmlPullParser.END_DOCUMENT) { break; }
        }
        return sb.toString();
    }

    // ─────────────────────────────────────────────
    //  استيراد / تصدير / ترجمة تلقائية
    // ─────────────────────────────────────────────
    private void performImport(android.net.Uri uri) {
        if (lastOpenedConfig == null) { Toast.makeText(this, R.string.msg_select_config_first, Toast.LENGTH_SHORT).show(); return; }
        View pv = LayoutInflater.from(this).inflate(R.layout.dialog_loading, null);
        AlertDialog pd = new AlertDialog.Builder(this).setView(pv).setCancelable(false).create();
        pd.show();
        TaskScheduler.submit(new TaskScheduler.Task("Import Translation", TaskScheduler.Priority.HIGH, "ArscEditor") {
            @Override public void onExecute() throws Exception {
                File temp = File.createTempFile("import_", ".txt", getCacheDir());
                try (InputStream in = getContentResolver().openInputStream(uri);
                     java.io.FileOutputStream out = new java.io.FileOutputStream(temp)) {
                    byte[] buf = new byte[8192]; int len;
                    while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
                }
                String res = ManualTranslationHelper.INSTANCE.importArscTranslation(
                        lastOpenedConfig, temp, (Map) viewModel.getModifiedStrings());
                temp.delete();
                runOnUiThread(() -> {
                    pd.dismiss();
                    Toast.makeText(ArscEditorActivity.this, res, Toast.LENGTH_LONG).show();
                    ArscViewModel.LoadState state = viewModel.getLoadState().getValue();
                    if (state instanceof ArscViewModel.LoadState.Success) {
                        ArscViewModel.LoadState.Success s = (ArscViewModel.LoadState.Success) state;
                        notifyFragments(s.getPackageName(), s.getPackages(), s.getStringPool());
                    }
                });
            }
            @Override public void onError(Exception e) { runOnUiThread(() -> { pd.dismiss(); Toast.makeText(ArscEditorActivity.this, e.getMessage(), Toast.LENGTH_SHORT).show(); }); }
        }.bind(this));
    }

    private void performExport() {
        if (lastOpenedConfig == null) { Toast.makeText(this, R.string.msg_select_config_first, Toast.LENGTH_SHORT).show(); return; }
        TaskScheduler.submit(new TaskScheduler.Task("Export Translation", TaskScheduler.Priority.HIGH, "ArscEditor") {
            @Override public void onExecute() throws Exception {
                File file = ManualTranslationHelper.INSTANCE.exportArscConfig(ArscEditorActivity.this, lastOpenedConfig);
                runOnUiThread(() -> { if (file != null) Toast.makeText(ArscEditorActivity.this, "Exported: " + file.getAbsolutePath(), Toast.LENGTH_LONG).show(); });
            }
        }.bind(this));
    }

    private void performAutoTranslate() {
        if (lastOpenedConfig == null) { Toast.makeText(this, R.string.msg_select_config_first, Toast.LENGTH_SHORT).show(); return; }
        View pv = LayoutInflater.from(this).inflate(R.layout.dialog_loading, null);
        AlertDialog pd = new AlertDialog.Builder(this).setView(pv).setCancelable(false).create();
        pd.show();
        TaskScheduler.submit(new TaskScheduler.Task("Auto Translate", TaskScheduler.Priority.HIGH, "ArscEditor") {
            @Override public void onExecute() throws Exception {
                int count = ManualTranslationHelper.INSTANCE.autoTranslateFromMemory(
                        lastOpenedConfig, (Map) viewModel.getModifiedStrings());
                runOnUiThread(() -> {
                    pd.dismiss();
                    if (count > 0) {
                        Toast.makeText(ArscEditorActivity.this, "Translated " + count, Toast.LENGTH_SHORT).show();
                        ArscViewModel.LoadState state = viewModel.getLoadState().getValue();
                        if (state instanceof ArscViewModel.LoadState.Success) {
                            ArscViewModel.LoadState.Success s = (ArscViewModel.LoadState.Success) state;
                            notifyFragments(s.getPackageName(), s.getPackages(), s.getStringPool());
                        }
                    } else {
                        Toast.makeText(ArscEditorActivity.this, "No matches", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }.bind(this));
    }

    private void performBatchApkUpdate(Map<String, String> buildMap) {
        View pv = LayoutInflater.from(this).inflate(R.layout.dialog_loading, null);
        ((TextView) pv.findViewById(R.id.loadingText)).setText(R.string.processing);
        AlertDialog pd = new AlertDialog.Builder(this).setView(pv).setCancelable(false).create();
        pd.show();
        TaskScheduler.submit(new TaskScheduler.Task("Surgical APK Update", TaskScheduler.Priority.CRITICAL, "ArscEditor") {
            @Override public void onExecute() throws Exception {
                for (Map.Entry<String, String> entry : buildMap.entrySet()) {
                    String[] parts = entry.getKey().split("!", 2);
                    File apkFile = new File(parts[0]);
                    String entryName = parts[1];
                    arscRepository.updateArscInApkSync(apkFile, entryName, new File(entry.getValue()), null);
                }
                runOnUiThread(() -> { pd.dismiss(); Toast.makeText(ArscEditorActivity.this, R.string.save_success, Toast.LENGTH_SHORT).show(); });
            }
            @Override public void onError(Exception e) { runOnUiThread(() -> { pd.dismiss(); Toast.makeText(ArscEditorActivity.this, "Update failed: " + e.getMessage(), Toast.LENGTH_LONG).show(); }); }
        }.bind(this));
    }

    // ─────────────────────────────────────────────
    //  Exit confirmation
    // ─────────────────────────────────────────────
    private void showExitConfirmation() {
        new AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle(R.string.unsaved_changes)
                .setMessage(R.string.msg_save_before_exit)
                .setPositiveButton(R.string.save, (d, w) -> performSave(true))
                .setNegativeButton(R.string.exit_without_saving, (d, w) -> finish())
                .setNeutralButton(R.string.cancel, null).show();
    }

    // ─────────────────────────────────────────────
    //  إشعار تغيير entry فردي في RecyclerViews
    // ─────────────────────────────────────────────
    private void notifyEntryChanged(ArscEntry entry) {
        for (Fragment f : getSupportFragmentManager().getFragments()) {
            if (f instanceof ExplorerFragment) {
                int pos = ((ExplorerFragment) f).flatList.indexOf(entry);
                if (pos != -1) ((ExplorerFragment) f).adapter.notifyItemChanged(pos);
            } else if (f instanceof SearchFragment) {
                int pos = ((SearchFragment) f).results.indexOf(entry);
                if (pos != -1) ((SearchFragment) f).adapter.notifyItemChanged(pos);
            }
        }
    }

    // ─────────────────────────────────────────────
    //  typeName helper
    // ─────────────────────────────────────────────
    public static String typeName(android.content.Context ctx, int t) {
        switch (t) {
            case 0x03: return ctx.getString(R.string.type_string);
            case 0x05: return "DIMENSION";
            case 0x10: return ctx.getString(R.string.type_int_dec);
            case 0x11: return ctx.getString(R.string.type_int_hex);
            case 0x12: return ctx.getString(R.string.type_boolean);
            case 0x1C: return ctx.getString(R.string.type_color_argb);
            case 0x1D: return ctx.getString(R.string.type_color_rgb);
            case 0x01: return "REFERENCE";
            case 0x02: return "ATTRIBUTE";
            default:   return "0x" + Integer.toHexString(t);
        }
    }

    // ─────────────────────────────────────────────
    //  Marker classes
    // ─────────────────────────────────────────────
    public static class TypeInfoMarker    { public final ArscType    parent; public TypeInfoMarker(ArscType p)    { this.parent = p; } }
    public static class PackageInfoMarker { public final ArscPackage parent; public PackageInfoMarker(ArscPackage p) { this.parent = p; } }
    public static class PackageHeader     { public final String name; public final int id; public PackageHeader(String n, int i) { this.name = n; this.id = i; } }

    public interface ItemClickListener { void onClick(Object item); void onLongClick(Object item, View v); }
    public interface SelectionProvider  { boolean isSelectionMode(); boolean isSelected(ArscConfig config); }

    // ─────────────────────────────────────────────
    //  ArscAdapter (محسّن — إصلاح لون المعدّل فقط)
    // ─────────────────────────────────────────────
    public class ArscAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final ItemClickListener listener;
        private SelectionProvider selectionProvider;
        private final AsyncListDiffer<Object> mDiffer = new AsyncListDiffer<>(this, new DiffUtil.ItemCallback<Object>() {
            @Override public boolean areItemsTheSame(@NonNull Object o, @NonNull Object n) {
                if (o instanceof ArscType   && n instanceof ArscType)   return ((ArscType)   o).id == ((ArscType)   n).id;
                if (o instanceof ArscConfig && n instanceof ArscConfig) return ((ArscConfig) o).name.equals(((ArscConfig) n).name);
                if (o instanceof ArscEntry  && n instanceof ArscEntry)  return ((ArscEntry)  o).resourceId() == ((ArscEntry) n).resourceId();
                return o.equals(n);
            }
            @Override public boolean areContentsTheSame(@NonNull Object o, @NonNull Object n) {
                if (o instanceof ArscEntry && n instanceof ArscEntry) {
                    ArscEntry oe = (ArscEntry) o, ne = (ArscEntry) n;
                    return Objects.equals(oe.value, ne.value) && oe.rawDataType == ne.rawDataType;
                }
                return true;
            }
        });

        public ArscAdapter(ItemClickListener listener) { this.listener = listener; }
        public void submitList(List<Object> list) { mDiffer.submitList(new ArrayList<>(list)); }
        public void setSelectionProvider(SelectionProvider sp) { this.selectionProvider = sp; }

        @Override public int getItemViewType(int pos) {
            Object o = mDiffer.getCurrentList().get(pos);
            if (o instanceof PackageHeader)     return 4;
            if (o instanceof ArscType)          return 0;
            if (o instanceof ArscConfig)        return 1;
            if (o instanceof ArscEntry)         return 2;
            if (o instanceof TypeInfoMarker)    return 3;
            if (o instanceof PackageInfoMarker) return 5;
            return 2;
        }

        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int vt) {
            LayoutInflater inf = LayoutInflater.from(parent.getContext());
            if (vt == 4) return new PackageVH(inf.inflate(R.layout.item_arsc_package_header, parent, false));
            if (vt == 5) return new RecyclerView.ViewHolder(inf.inflate(R.layout.item_arsc_package_info, parent, false)) {};
            if (vt == 0) return new TypeVH(inf.inflate(R.layout.item_arsc_type, parent, false));
            if (vt == 1) return new TypeVH(inf.inflate(R.layout.item_arsc_config, parent, false));
            if (vt == 3) return new RecyclerView.ViewHolder(inf.inflate(R.layout.item_arsc_info, parent, false)) {};
            return new EntryVH(inf.inflate(R.layout.item_arsc_entry, parent, false));
        }

        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int pos) {
            Object o = mDiffer.getCurrentList().get(pos);
            if (h instanceof PackageVH) {
                PackageVH v = (PackageVH) h; PackageHeader ph = (PackageHeader) o;
                v.name.setText(ph.name); v.id.setText(String.format("ID: 0x%02X", ph.id));
            } else if (h instanceof TypeVH) {
                TypeVH v = (TypeVH) h;
                if (o instanceof ArscType) {
                    ArscType t = (ArscType) o;
                    v.name.setText(t.name); v.badge.setText(String.format("0x%02X", t.id));
                    v.arrow.setRotation(t.isExpanded ? 90 : 0);
                } else if (o instanceof ArscConfig) {
                    ArscConfig c = (ArscConfig) o;
                    v.name.setText(c.name); v.badge.setText(String.valueOf(c.entries.size()));
                    v.arrow.setVisibility(View.GONE);
                    boolean sel = selectionProvider != null && selectionProvider.isSelected(c);
                    v.itemView.setBackgroundColor(sel ? 0x33009688 : Color.TRANSPARENT);
                }
            } else if (h instanceof EntryVH) {
                EntryVH v = (EntryVH) h; ArscEntry e = (ArscEntry) o;
                v.name.setText(e.name);

                // ── عرض القيمة بشكل ذكي ──
                String displayVal = getSmartDisplayValue(e);
                v.value.setText(displayVal);

                // ── أيقونة النوع ──
                v.icon.setText(getTypeIcon(e.rawDataType));

                // ── لون خاص بالنوع REFERENCE ──
                if (e.rawDataType == 0x01) {
                    v.icon.setTextColor(0xFFFF9800); // برتقالي
                } else if (e.rawDataType == 0x1C || e.rawDataType == 0x1D) {
                    // عرض مربع اللون
                    v.icon.setTextColor(e.rawDataValue | 0xFF000000);
                    v.icon.setText("■");
                } else {
                    v.icon.setTextColor(0xFF4FC3F7); // أزرق
                }

                // ✅ إصلاح: تلوين الاسم بالأخضر فقط إذا كان هذا المورد معدّلاً فعلياً
                boolean isThisEntryModified = (e.rawDataType == 0x03)
                        ? viewModel.getModifiedStrings().containsKey(e.rawDataValue)
                        : false; // لأنواع أخرى، isModified لا يكفي لتحديد entry بعينه
                v.name.setTextColor(isThisEntryModified ? 0xFF00C853 : 0xFFCDD2E8);

                v.cbSelect.setVisibility(selectionProvider != null && selectionProvider.isSelectionMode()
                        ? View.VISIBLE : View.GONE);
            }
            h.itemView.setOnClickListener(v -> listener.onClick(o));
            h.itemView.setOnLongClickListener(v -> { listener.onLongClick(o, v); return true; });
        }

        @Override public int getItemCount() { return mDiffer.getCurrentList().size(); }

        private String getTypeIcon(int rawType) {
            switch (rawType) {
                case 0x03: return "S";
                case 0x10: return "#";
                case 0x11: return "0x";
                case 0x12: return "B";
                case 0x1C:
                case 0x1D: return "■";
                case 0x01: return "@";
                case 0x05: return "D";
                default:   return "?";
            }
        }

        public class TypeVH    extends RecyclerView.ViewHolder { TextView name, badge; View arrow; TypeVH(View v)    { super(v); name = v.findViewById(R.id.tvTypeName); badge = v.findViewById(R.id.tvTypeId); arrow = v.findViewById(R.id.ivArrow); } }
        public class PackageVH extends RecyclerView.ViewHolder { TextView name, id;     PackageVH(View v)  { super(v); name = v.findViewById(R.id.tvPackageName); id = v.findViewById(R.id.tvPackageId); } }
        public class EntryVH   extends RecyclerView.ViewHolder { TextView name, value, icon; CheckBox cbSelect; EntryVH(View v) { super(v); name = v.findViewById(R.id.tvEntryName); value = v.findViewById(R.id.tvEntryValue); icon = v.findViewById(R.id.tvIcon); cbSelect = v.findViewById(R.id.cbSelect); } }
    }

    // ─────────────────────────────────────────────
    //  ExplorerFragment
    // ─────────────────────────────────────────────
    public static class ExplorerFragment extends Fragment implements SelectionProvider {
        public TextView tvPkg; public RecyclerView rv; public EditText etSearch; public ArscAdapter adapter;
        public final List<Object> flatList = new ArrayList<>();
        public final List<ArscPackage> allPackages = new ArrayList<>();
        public String pkgName = ""; public String query = ""; public ArscConfig currentConfig = null;
        public boolean isSelectionMode = false;
        public final java.util.Set<ArscConfig> selectedConfigs = new java.util.HashSet<>();
        public View selectionControls;

        @Override public boolean isSelectionMode() { return isSelectionMode; }
        @Override public boolean isSelected(ArscConfig c) { return selectedConfigs.contains(c); }

        @Nullable @Override public View onCreateView(@NonNull LayoutInflater inf, @Nullable ViewGroup container, @Nullable Bundle saved) {
            View v = inf.inflate(R.layout.fragment_arsc_explorer, container, false);
            tvPkg = v.findViewById(R.id.tvPackageName);
            rv = v.findViewById(R.id.rvTypes);
            etSearch = v.findViewById(R.id.etSearch);
            selectionControls = v.findViewById(R.id.selectionControls);

            // ── Select All ──
            v.findViewById(R.id.fabSelectAll).setOnClickListener(v1 -> {
                for (ArscPackage p : allPackages)
                    for (ArscType t : p.types.values())
                        selectedConfigs.addAll(t.configs);
                // استخدام submitList بدلاً من notifyDataSetChanged ✅
                updateList();
            });

            // ── Cancel Selection ──
            v.findViewById(R.id.fabCancelSelection).setOnClickListener(v1 -> {
                isSelectionMode = false; selectedConfigs.clear();
                selectionControls.setVisibility(View.GONE);
                updateList(); // ✅
            });

            // ── Delete Selected ──
            View fabDelete = v.findViewById(R.id.fabDelete);
            if (fabDelete != null) {
                fabDelete.setOnClickListener(v1 -> {
                    ArscEditorActivity act = (ArscEditorActivity) getActivity();
                    if (act == null || selectedConfigs.isEmpty()) return;
                    // تأكيد الحذف
                    List<ArscEntry> toDelete = new ArrayList<>();
                    for (ArscConfig cfg : selectedConfigs) toDelete.addAll(cfg.entries);
                    new AlertDialog.Builder(act, R.style.CustomAlertDialog)
                            .setTitle(R.string.delete)
                            .setMessage("Delete " + toDelete.size() + " entries from " + selectedConfigs.size() + " configs?")
                            .setPositiveButton(R.string.delete, (d, w) -> {
                                for (ArscEntry e : toDelete) act.performDeleteResource(e);
                                isSelectionMode = false; selectedConfigs.clear();
                                selectionControls.setVisibility(View.GONE);
                            })
                            .setNegativeButton(R.string.cancel, null).show();
                });
            }

            rv.setLayoutManager(new LinearLayoutManager(getContext()));
            adapter = ((ArscEditorActivity) getActivity()).new ArscAdapter(new ItemClickListener() {
                @Override public void onClick(Object item) {
                    if (isSelectionMode && item instanceof ArscConfig) {
                        if (selectedConfigs.contains(item)) selectedConfigs.remove(item);
                        else selectedConfigs.add((ArscConfig) item);
                        if (selectedConfigs.isEmpty()) { isSelectionMode = false; selectionControls.setVisibility(View.GONE); }
                        updateList(); return; // ✅ submitList
                    }
                    if (item instanceof ArscType)          { ((ArscType) item).isExpanded = !((ArscType) item).isExpanded; updateList(); }
                    else if (item instanceof ArscConfig)   showConfigChoiceDialog((ArscConfig) item);
                    else if (item instanceof ArscEntry)    ((ArscEditorActivity) getActivity()).showEditDialog((ArscEntry) item);
                    else if (item instanceof TypeInfoMarker)    ((ArscEditorActivity) getActivity()).generateTypeInfoXml(((TypeInfoMarker) item).parent);
                    else if (item instanceof PackageInfoMarker) ((ArscEditorActivity) getActivity()).openPackageInfoEditor(((PackageInfoMarker) item).parent);
                }
                @Override public void onLongClick(Object item, View v) {
                    if (item instanceof ArscConfig) {
                        isSelectionMode = true; selectedConfigs.add((ArscConfig) item);
                        selectionControls.setVisibility(View.VISIBLE);
                        updateList(); // ✅
                    }
                }
            });
            adapter.setSelectionProvider(this);
            rv.setAdapter(adapter);

            // ── Search ──
            etSearch.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { query = s.toString().toLowerCase(); updateList(); }
                @Override public void afterTextChanged(Editable s) {}
            });

            // ── Nav Up ──
            v.findViewById(R.id.btnNavUp).setOnClickListener(v1 -> { if (currentConfig != null) { currentConfig = null; updateList(); } });

            return v;
        }

        public void onDataLoaded(String pkg, List<ArscPackage> packages) {
            this.pkgName = pkg;
            this.allPackages.clear();
            this.allPackages.addAll(packages);
            updateList();
        }

        private void showConfigChoiceDialog(ArscConfig config) {
            List<String> options = new ArrayList<>();
            options.add(getString(R.string.list_view));
            options.add(getString(R.string.xml_editor));
            if (config.parent.name.matches("(?i)layout|drawable|menu|anim|xml|navigation|raw"))
                options.add(getString(R.string.go_to_file));
            new AlertDialog.Builder(getContext(), R.style.CustomAlertDialog)
                    .setTitle(config.parent.name + "/" + config.name)
                    .setItems(options.toArray(new String[0]), (d, which) -> {
                        if (which == 0) {
                            currentConfig = config;
                            ((ArscEditorActivity) getActivity()).lastOpenedConfig = currentConfig;
                            updateList();
                        } else if (which == 1) {
                            if (config.parent.name.matches("(?i)layout|drawable|menu|anim|xml|navigation|raw")) {
                                if (!config.entries.isEmpty()) ((ArscEditorActivity) getActivity()).openXmlEditor(config.entries.get(0));
                            } else {
                                ((ArscEditorActivity) getActivity()).generateAndOpenXml(config);
                            }
                        } else if (which == 2) {
                            if (!config.entries.isEmpty()) ((ArscEditorActivity) getActivity()).goToInExplorer(config.entries.get(0));
                        }
                    }).show();
        }

        private void updateList() {
            flatList.clear();
            if (currentConfig != null) {
                tvPkg.setText(currentConfig.parent.parent.name + " › " + currentConfig.parent.name + " › " + currentConfig.name);
                View btnUp = getView() != null ? getView().findViewById(R.id.btnNavUp) : null;
                if (btnUp != null) btnUp.setVisibility(View.VISIBLE);
                for (ArscEntry e : currentConfig.entries) {
                    if (query.isEmpty() || e.name.toLowerCase().contains(query)) flatList.add(e);
                }
            } else {
                tvPkg.setText(R.string.tab_explorer);
                View btnUp = getView() != null ? getView().findViewById(R.id.btnNavUp) : null;
                if (btnUp != null) btnUp.setVisibility(View.GONE);
                for (ArscPackage p : allPackages) {
                    flatList.add(new PackageHeader(p.name, p.id));
                    for (ArscType t : p.types.values()) {
                        if (query.isEmpty() || t.name.toLowerCase().contains(query)) {
                            flatList.add(t);
                            if (t.isExpanded) {
                                flatList.add(new TypeInfoMarker(t));
                                for (ArscConfig c : t.configs) flatList.add(c);
                            }
                        }
                    }
                    flatList.add(new PackageInfoMarker(p));
                }
            }
            View root = getView();
            if (root != null) root.findViewById(R.id.emptyState).setVisibility(flatList.isEmpty() ? View.VISIBLE : View.GONE);
            // ✅ submitList فقط — بدون notifyDataSetChanged
            adapter.submitList(new ArrayList<>(flatList));
        }
    }

    // ─────────────────────────────────────────────
    //  StringsFragment
    // ─────────────────────────────────────────────
    public static class StringsFragment extends Fragment {
        public RecyclerView rv; public EditText etSearch; public String query = "";
        public static class StringItem { public final String text; public final int index; StringItem(String text, int index) { this.text = text; this.index = index; } }
        public final List<StringItem> allStrings = new ArrayList<>();
        public final List<StringItem> filtered = new ArrayList<>();

        @Nullable @Override public View onCreateView(@NonNull LayoutInflater inf, @Nullable ViewGroup container, @Nullable Bundle saved) {
            View v = inf.inflate(R.layout.fragment_arsc_strings, container, false);
            rv = v.findViewById(R.id.recyclerView);
            etSearch = v.findViewById(R.id.etSearch);
            rv.setLayoutManager(new LinearLayoutManager(getContext()));
            etSearch.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { query = s.toString().toLowerCase(); filter(); }
                @Override public void afterTextChanged(Editable s) {}
            });
            return v;
        }

        public void onDataLoaded(List<String> strings) {
            allStrings.clear();
            for (int i = 0; i < strings.size(); i++) allStrings.add(new StringItem(strings.get(i), i));
            filter();
        }

        private void filter() {
            filtered.clear();
            for (StringItem item : allStrings)
                if (query.isEmpty() || item.text.toLowerCase().contains(query)) filtered.add(item);
            rv.setAdapter(new StringAdapter());
        }

        class StringAdapter extends RecyclerView.Adapter<StringVH> {
            @NonNull @Override public StringVH onCreateViewHolder(@NonNull ViewGroup p, int vt) { return new StringVH(LayoutInflater.from(p.getContext()).inflate(R.layout.item_arsc_string_row, p, false)); }
            @Override public void onBindViewHolder(@NonNull StringVH h, int pos) {
                StringItem item = filtered.get(pos);
                h.tv.setText(item.text);
                h.idx.setText(String.valueOf(item.index));
                ArscEditorActivity act = (ArscEditorActivity) getActivity();
                boolean modified = act != null && act.viewModel.getModifiedStrings().containsKey(item.index);
                h.tv.setTextColor(modified ? 0xFF00C853 : 0xFFCDD2E8);
                h.itemView.setOnClickListener(v -> { if (act != null) act.showStringPoolEditDialog(item); });
            }
            @Override public int getItemCount() { return filtered.size(); }
        }
        class StringVH extends RecyclerView.ViewHolder { TextView tv, idx; StringVH(View v) { super(v); tv = v.findViewById(R.id.tvString); idx = v.findViewById(R.id.tvIndex); } }
    }

    // ─────────────────────────────────────────────
    //  SearchFragment (محسّن — thread-safe + فلتر نوع + حد أعلى)
    // ─────────────────────────────────────────────
    public static class SearchFragment extends Fragment {
        public RecyclerView rv; public EditText etSearch; public ArscAdapter adapter;
        public final List<ArscEntry> results = new ArrayList<>();
        // نسخة مجمّدة (thread-safe) من الأنواع
        private List<ArscType> frozenTypes = new ArrayList<>();
        private String activeTypeFilter = null; // null = الكل

        @Nullable @Override public View onCreateView(@NonNull LayoutInflater inf, @Nullable ViewGroup container, @Nullable Bundle saved) {
            View v = inf.inflate(R.layout.fragment_arsc_search, container, false);
            rv = v.findViewById(R.id.recyclerView);
            etSearch = v.findViewById(R.id.etSearch);
            rv.setLayoutManager(new LinearLayoutManager(getContext()));

            adapter = ((ArscEditorActivity) getActivity()).new ArscAdapter(new ItemClickListener() {
                @Override public void onClick(Object item) { ((ArscEditorActivity) getActivity()).showEditDialog((ArscEntry) item); }
                @Override public void onLongClick(Object item, View v) {}
            });
            rv.setAdapter(adapter);

            etSearch.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { performSearch(s.toString().toLowerCase()); }
                @Override public void afterTextChanged(Editable s) {}
            });

            // ── فلتر النوع ──
            View chipAll    = v.findViewById(R.id.chipAll);
            View chipStr    = v.findViewById(R.id.chipString);
            View chipColor  = v.findViewById(R.id.chipColor);
            View chipDimen  = v.findViewById(R.id.chipDimen);
            View chipBool   = v.findViewById(R.id.chipBool);

            if (chipAll   != null) chipAll.setOnClickListener(cv   -> { activeTypeFilter = null;   refreshChips(v, null);   performSearch(etSearch.getText().toString().toLowerCase()); });
            if (chipStr   != null) chipStr.setOnClickListener(cv   -> { activeTypeFilter = "string";  refreshChips(v, "string"); performSearch(etSearch.getText().toString().toLowerCase()); });
            if (chipColor != null) chipColor.setOnClickListener(cv -> { activeTypeFilter = "color";   refreshChips(v, "color");  performSearch(etSearch.getText().toString().toLowerCase()); });
            if (chipDimen != null) chipDimen.setOnClickListener(cv -> { activeTypeFilter = "dimen";   refreshChips(v, "dimen");  performSearch(etSearch.getText().toString().toLowerCase()); });
            if (chipBool  != null) chipBool.setOnClickListener(cv  -> { activeTypeFilter = "bool";    refreshChips(v, "bool");   performSearch(etSearch.getText().toString().toLowerCase()); });

            return v;
        }

        private void refreshChips(View root, String active) {
            int activeColor  = 0xFF4FC3F7;
            int inactiveColor = 0xFF2E3350;
            View[] chips = {
                root.findViewById(R.id.chipAll),
                root.findViewById(R.id.chipString),
                root.findViewById(R.id.chipColor),
                root.findViewById(R.id.chipDimen),
                root.findViewById(R.id.chipBool)
            };
            String[] keys = { null, "string", "color", "dimen", "bool" };
            for (int i = 0; i < chips.length; i++) {
                if (chips[i] == null) continue;
                boolean isActive = Objects.equals(active, keys[i]);
                chips[i].setBackgroundColor(isActive ? activeColor : inactiveColor);
            }
        }

        public void onDataLoaded(List<ArscType> types) {
            // نسخة مجمّدة آمنة للـ threads
            frozenTypes = new ArrayList<>(types);
        }

        private void performSearch(String q) {
            if (q.length() < 1) { results.clear(); adapter.submitList(new ArrayList<>()); return; }
            TaskScheduler.cancelByTag("ArscSearch");
            // نسخة محلية آمنة
            final List<ArscType> snapshot = new ArrayList<>(frozenTypes);
            final String filterType = activeTypeFilter;
            TaskScheduler.submit(new TaskScheduler.Task("Search ARSC", TaskScheduler.Priority.HIGH, "ArscSearch") {
                private final List<ArscEntry> temp = new ArrayList<>();
                @Override public void onExecute() throws Exception {
                    boolean isIdSearch = q.startsWith("0x") && q.length() > 2;
                    for (ArscType t : snapshot) {
                        if (isCancelled()) return;
                        // تطبيق فلتر النوع
                        if (filterType != null && !t.name.equalsIgnoreCase(filterType)) continue;
                        for (ArscConfig c : new ArrayList<>(t.configs)) {
                            for (ArscEntry e : new ArrayList<>(c.entries)) {
                                boolean match;
                                if (isIdSearch) {
                                    // بحث بـ Resource ID
                                    match = String.format("0x%08x", e.resourceId()).contains(q);
                                } else {
                                    match = e.name.toLowerCase().contains(q)
                                            || (e.value != null && e.value.toLowerCase().contains(q));
                                }
                                if (match) { temp.add(e); if (temp.size() >= 2000) break; }
                            }
                            if (temp.size() >= 2000) break;
                        }
                        if (temp.size() >= 2000) break;
                    }
                    Fragment self = SearchFragment.this;
                    if (self.getActivity() != null) {
                        self.getActivity().runOnUiThread(() -> {
                            results.clear(); results.addAll(temp);
                            adapter.submitList(new ArrayList<>(results));
                        });
                    }
                }
            }.bind(this));
        }
    }

    // ─────────────────────────────────────────────
    //  ViewPager Adapter
    // ─────────────────────────────────────────────
    private class ArscPagerAdapter extends FragmentStateAdapter {
        public ArscPagerAdapter(@NonNull ArscEditorActivity fa) { super(fa); }
        @NonNull @Override public Fragment createFragment(int pos) {
            if (pos == 1) return new SearchFragment();
            if (pos == 2) return new StringsFragment();
            return new ExplorerFragment();
        }
        @Override public int getItemCount() { return 3; }
    }
}
