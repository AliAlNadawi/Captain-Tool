package io.captain.tools.ui.editor;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

import dagger.hilt.android.AndroidEntryPoint;
import io.captain.tools.R;
import io.captain.tools.model.KeywordModel;
import io.captain.tools.model.SearchProfile;
import io.captain.tools.ui.common.ExplorerActivity;
import io.captain.tools.util.DialogHelper;
import io.captain.tools.util.SubscriptionManager;
import io.captain.tools.viewmodel.DexViewModel;

/**
 * Fragment for Multi-Keyword Intelligence Search.
 * Enhanced with Custom Profiles, Import/Export via Explorer, and Last Report Viewing.
 */
@AndroidEntryPoint
public class DexMultiSearchFragment extends Fragment {

    private DexViewModel viewModel;
    private EditText etKeyword;
    
    private CheckBox cbSmali, cbStrings, cbCase, cbRegex, cbSkipLibs, cbExactMatch;
    private TextView tvKeywordSummary;
    private View layoutProgress;
    private TextView tvStatus, tvStats;
    private LinearProgressIndicator progressBar;
    private MaterialButton btnRun;
    private View btnManage, btnBulk;

    // New Profile & File Operation Controls
    private View btnSaveProfile, btnLoadProfile;
    private View btnExportKeywords, btnImportKeywords;

    // Open Last Report Controls
    private View cardLastReport;
    private View btnOpenLastReport;

    // Activity Result Launchers for Explorer Picker
    private ActivityResultLauncher<Intent> importExplorerLauncher;
    private ActivityResultLauncher<Intent> exportExplorerLauncher;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setupExplorerLaunchers();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_dex_multi_search, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(DexViewModel.class);

        initViews(view);
        setupListeners();
        observeViewModel();
    }

    @Override
    public void onResume() {
        super.onResume();
        checkLastReportAvailability();
    }

    private void setupExplorerLaunchers() {
        // Launcher for Importing (.json or .txt) via Explorer
        importExplorerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    String path = result.getData().getStringExtra("selected_path");
                    if (path == null) path = result.getData().getStringExtra("selectedPath");
                    if (path != null) {
                        handleImportFromFile(new File(path));
                    }
                }
            }
        );

        // Launcher for Exporting (selecting destination directory) via Explorer
        exportExplorerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    String path = result.getData().getStringExtra("selected_path");
                    if (path == null) path = result.getData().getStringExtra("selectedPath");
                    if (path != null) {
                        handleExportToDirectory(new File(path));
                    }
                }
            }
        );
    }

    private void initViews(View v) {
        etKeyword = v.findViewById(R.id.etKeyword);
        ImageButton btnAdd = v.findViewById(R.id.btnAddKeyword);

        cbSmali = v.findViewById(R.id.cbSearchSmali);
        cbStrings = v.findViewById(R.id.cbStringsOnly);
        cbCase = v.findViewById(R.id.cbCaseSensitive);
        cbRegex = v.findViewById(R.id.cbRegex);
        cbSkipLibs = v.findViewById(R.id.cbSkipLibs);
        cbExactMatch = v.findViewById(R.id.cbExactMatch);

        tvKeywordSummary = v.findViewById(R.id.tvKeywordSummary);

        layoutProgress = v.findViewById(R.id.layoutProgress);
        tvStatus = v.findViewById(R.id.tvScanStatus);
        tvStats = v.findViewById(R.id.tvFoundStats);
        progressBar = v.findViewById(R.id.scanProgressBar);
        btnRun = v.findViewById(R.id.btnRunScan);
        btnManage = v.findViewById(R.id.btnManageKeywords);
        btnBulk = v.findViewById(R.id.btnBulkAdd);

        // Profiles & File Ops
        btnSaveProfile = v.findViewById(R.id.btnSaveProfile);
        btnLoadProfile = v.findViewById(R.id.btnLoadProfile);
        btnExportKeywords = v.findViewById(R.id.btnExportKeywords);
        btnImportKeywords = v.findViewById(R.id.btnImportKeywords);

        // Open Last Report
        cardLastReport = v.findViewById(R.id.cardLastReport);
        btnOpenLastReport = v.findViewById(R.id.btnOpenLastReport);

        btnAdd.setOnClickListener(view -> addKeywordFromInput());
        btnManage.setOnClickListener(v1 -> showKeywordManagerDialog());
        btnBulk.setOnClickListener(v1 -> showBulkAddDialog());

        if (btnSaveProfile != null) btnSaveProfile.setOnClickListener(v1 -> showSaveProfileDialog());
        if (btnLoadProfile != null) btnLoadProfile.setOnClickListener(v1 -> showLoadProfileDialog());
        if (btnExportKeywords != null) btnExportKeywords.setOnClickListener(v1 -> startExportExplorer());
        if (btnImportKeywords != null) btnImportKeywords.setOnClickListener(v1 -> startImportExplorer());

        checkLastReportAvailability();
    }

    private void setupListeners() {
        etKeyword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                addKeywordFromInput();
                return true;
            }
            return false;
        });

        cbSmali.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked && cbStrings.isChecked()) {
                cbStrings.setChecked(false);
            }
        });

        cbStrings.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked && cbSmali.isChecked()) {
                cbSmali.setChecked(false);
            }
        });

        btnRun.setOnClickListener(v -> {
            boolean isScanning = Boolean.TRUE.equals(viewModel.isAnalysisActive.getValue());
            if (isScanning) {
                viewModel.cancelSearch();
                Toast.makeText(getContext(), "Scan stopped. Showing partial results.", Toast.LENGTH_SHORT).show();
                return;
            }


            
            List<KeywordModel> kwList = viewModel.customKeywords.getValue();
            if (kwList == null || kwList.isEmpty()) {
                Toast.makeText(getContext(), "Please add at least one keyword", Toast.LENGTH_SHORT).show();
                return;
            }
            startMultiSearch();
        });
    }

    private void checkLastReportAvailability() {
        if (cardLastReport == null || btnOpenLastReport == null) return;
        List<File> reports = viewModel.getLastReportFiles();
        if (reports != null && !reports.isEmpty()) {
            cardLastReport.setVisibility(View.VISIBLE);
            btnOpenLastReport.setOnClickListener(v -> openReportsInEditor(reports));
        } else {
            cardLastReport.setVisibility(View.GONE);
        }
    }

    private void addKeywordFromInput() {
        String text = etKeyword.getText().toString().trim();
        if (!text.isEmpty()) {
            viewModel.addCustomKeyword(text, 1); // 1: Normal
            etKeyword.setText("");
        }
    }

    private void showSaveProfileDialog() {
        List<KeywordModel> kwList = viewModel.customKeywords.getValue();
        if (kwList == null || kwList.isEmpty()) {
            Toast.makeText(getContext(), "Add keywords first before saving profile", Toast.LENGTH_SHORT).show();
            return;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext(), R.style.CustomAlertDialog);
        builder.setTitle("Save Search Profile");

        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(50, 30, 50, 10);

        final EditText input = new EditText(getContext());
        input.setHint("Profile Name (e.g. Licensing_Checks)");
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(0xFF777777);
        input.setPadding(24, 24, 24, 24);
        input.setBackgroundColor(0xFF1C2733);
        layout.addView(input);

        builder.setView(layout);
        builder.setPositiveButton("Save", (dialog, which) -> {
            String name = input.getText().toString().trim();
            if (!name.isEmpty()) {
                viewModel.saveSearchProfile(name);
                Toast.makeText(getContext(), "Profile saved: " + name, Toast.LENGTH_SHORT).show();
            }
        });
        builder.setNegativeButton(R.string.cancel, null);
        builder.show();
    }

    private void showLoadProfileDialog() {
        List<SearchProfile> profiles = viewModel.getSavedProfiles();
        if (profiles.isEmpty()) {
            Toast.makeText(getContext(), "No saved profiles found", Toast.LENGTH_SHORT).show();
            return;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View view = getLayoutInflater().inflate(R.layout.dialog_keyword_manager, null);
        dialog.setContentView(view);

        TextView tvTitle = view.findViewById(R.id.etFilterKeywords);
        if (tvTitle != null) tvTitle.setHint("Select profile to load...");

        RecyclerView rv = view.findViewById(R.id.rvKeywords);
        rv.setLayoutManager(new LinearLayoutManager(getContext()));

        ProfileAdapter adapter = new ProfileAdapter(profiles, profile -> {
            viewModel.applyProfile(profile);
            Toast.makeText(getContext(), "Loaded profile: " + profile.getName(), Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        }, profile -> {
            viewModel.deleteSearchProfile(profile.getName());
            Toast.makeText(getContext(), "Deleted profile: " + profile.getName(), Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });

        rv.setAdapter(adapter);
        view.findViewById(R.id.btnDone).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    // --- EXPLORER INTEGRATION FOR IMPORT & EXPORT ---

    private void startImportExplorer() {
        try {
            Intent intent = new Intent(requireContext(), ExplorerActivity.class);
            intent.putExtra(ExplorerActivity.EXTRA_MODE, ExplorerActivity.MODE_PICK_FILE);
            // Allow .json and .txt files
            intent.putExtra(ExplorerActivity.EXTRA_FILTER, "*/*");
            importExplorerLauncher.launch(intent);
        } catch (Exception e) {
            Toast.makeText(getContext(), "Error opening explorer: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void handleImportFromFile(File file) {
        if (!file.exists()) {
            Toast.makeText(getContext(), "Selected file does not exist", Toast.LENGTH_SHORT).show();
            return;
        }
        String name = file.getName().toLowerCase();
        if (!name.endsWith(".json") && !name.endsWith(".txt")) {
            Toast.makeText(getContext(), "Please select a .json or .txt file only", Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            String content = readFileToString(file);
            int count;
            if (name.endsWith(".json") || content.startsWith("[") || content.startsWith("{")) {
                count = viewModel.importKeywordsFromJson(content);
            } else {
                count = viewModel.importKeywordsFromTxt(content);
            }
            Toast.makeText(getContext(), "Successfully imported " + count + " keywords from " + file.getName(), Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(getContext(), "Failed to import file: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void startExportExplorer() {
        List<KeywordModel> kwList = viewModel.customKeywords.getValue();
        if (kwList == null || kwList.isEmpty()) {
            Toast.makeText(getContext(), "No keywords to export", Toast.LENGTH_SHORT).show();
            return;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext(), R.style.CustomAlertDialog);
        builder.setTitle("Export Keywords");
        builder.setItems(new CharSequence[]{"Save File (Choose Directory)", "Copy JSON to Clipboard", "Share Text List"}, (dialog, which) -> {
            if (which == 0) {
                try {
                    Intent intent = new Intent(requireContext(), ExplorerActivity.class);
                    intent.putExtra(ExplorerActivity.EXTRA_MODE, ExplorerActivity.MODE_PICK_DIRECTORY);
                    exportExplorerLauncher.launch(intent);
                } catch (Exception e) {
                    Toast.makeText(getContext(), "Error opening explorer: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            } else if (which == 1) {
                copyToClipboardAndToast("JSON Export", viewModel.exportKeywordsToJson());
            } else {
                shareKeywordsText(viewModel.exportKeywordsToTxt());
            }
        });
        builder.show();
    }

    private void handleExportToDirectory(File dir) {
        if (!dir.exists() || !dir.isDirectory()) {
            Toast.makeText(getContext(), "Selected directory does not exist", Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            File exportFile = new File(dir, "multi_search_targets_" + System.currentTimeMillis() + ".json");
            String json = viewModel.exportKeywordsToJson();
            writeStringToFile(exportFile, json);
            Toast.makeText(getContext(), "Exported keywords to " + exportFile.getName(), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(getContext(), "Failed to export: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private String readFileToString(File file) throws Exception {
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            fis.read(data);
            return new String(data, "UTF-8");
        }
    }

    private void writeStringToFile(File file, String content) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes("UTF-8"));
        }
    }

    private void copyToClipboardAndToast(String label, String text) {
        ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = ClipData.newPlainText(label, text);
        if (clipboard != null) {
            clipboard.setPrimaryClip(clip);
            Toast.makeText(getContext(), label + " copied to clipboard", Toast.LENGTH_SHORT).show();
        }
    }

    private void shareKeywordsText(String text) {
        Intent sendIntent = new Intent();
        sendIntent.setAction(Intent.ACTION_SEND);
        sendIntent.putExtra(Intent.EXTRA_TEXT, text);
        sendIntent.setType("text/plain");
        startActivity(Intent.createChooser(sendIntent, "Share Keywords"));
    }

    private void showKeywordManagerDialog() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View view = getLayoutInflater().inflate(R.layout.dialog_keyword_manager, null);
        dialog.setContentView(view);

        RecyclerView rv = view.findViewById(R.id.rvKeywords);
        rv.setLayoutManager(new LinearLayoutManager(getContext()));

        List<KeywordModel> currentList = viewModel.customKeywords.getValue();
        if (currentList == null) currentList = new ArrayList<>();

        final List<KeywordModel> displayList = new ArrayList<>(currentList);

        KeywordManagerAdapter adapter = new KeywordManagerAdapter(displayList, kw -> {
            viewModel.removeCustomKeyword(kw.keyword);
            displayList.remove(kw);
        }, kw -> showImportancePicker(kw));

        rv.setAdapter(adapter);

        view.findViewById(R.id.btnDone).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void showBulkAddDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext(), R.style.CustomAlertDialog);
        
        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(60, 40, 60, 20);
        
        TextView title = new TextView(getContext());
        title.setText("BULK INTEL ADD");
        title.setTextColor(Color.WHITE);
        title.setTextSize(16);
        title.setPadding(0, 0, 0, 30);
        layout.addView(title);
        
        EditText input = new EditText(getContext());
        input.setHint("Paste keywords (one per line)...");
        input.setHintTextColor(0xFF555555);
        input.setTextColor(Color.WHITE);
        input.setPadding(30, 30, 30, 30);
        input.setMinLines(8);
        input.setGravity(Gravity.TOP);
        input.setBackgroundColor(0xFF1C2733);
        layout.addView(input);
        
        builder.setView(layout);
        builder.setPositiveButton("ADD ALL", (dialog, which) -> {
            String text = input.getText().toString();
            String[] lines = text.split("\n");
            int count = 0;
            for (String line : lines) {
                String kw = line.trim();
                if (!kw.isEmpty()) {
                    viewModel.addCustomKeyword(kw, 1);
                    count++;
                }
            }
            Toast.makeText(getContext(), "Added " + count + " intelligence targets", Toast.LENGTH_SHORT).show();
        });
        builder.setNegativeButton(R.string.cancel, null);
        builder.show();
    }

    private void showImportancePicker(KeywordModel kw) {
        BottomSheetDialog picker = new BottomSheetDialog(requireContext());
        View view = getLayoutInflater().inflate(R.layout.dialog_importance_picker, null);
        picker.setContentView(view);

        view.findViewById(R.id.cardCritical).setOnClickListener(v -> { viewModel.addCustomKeyword(kw.keyword, 4); picker.dismiss(); });
        view.findViewById(R.id.cardHigh).setOnClickListener(v -> { viewModel.addCustomKeyword(kw.keyword, 3); picker.dismiss(); });
        view.findViewById(R.id.cardMedium).setOnClickListener(v -> { viewModel.addCustomKeyword(kw.keyword, 2); picker.dismiss(); });
        view.findViewById(R.id.cardNormal).setOnClickListener(v -> { viewModel.addCustomKeyword(kw.keyword, 1); picker.dismiss(); });
        view.findViewById(R.id.cardLow).setOnClickListener(v -> { viewModel.addCustomKeyword(kw.keyword, 0); picker.dismiss(); });

        picker.show();
    }

    private void observeViewModel() {
        viewModel.isAnalysisActive.observe(getViewLifecycleOwner(), active -> {
            boolean isScanning = Boolean.TRUE.equals(active);
            btnRun.setEnabled(true);
            btnRun.setText(isScanning ? "STOP SCAN" : "RUN INTEL SCAN");
            btnRun.setBackgroundTintList(android.content.res.ColorStateList.valueOf(isScanning ? 0xFFB71C1C : 0xFF1B5E20));
            layoutProgress.setVisibility(isScanning ? View.VISIBLE : View.GONE);
            if (!isScanning) progressBar.setIndeterminate(false);
        });

        viewModel.analysisProgress.observe(getViewLifecycleOwner(), progress -> {
            if (progress != null && progress >= 0) {
                progressBar.setIndeterminate(false);
                progressBar.setProgress(progress);
            }
        });

        viewModel.searchFoundCount.observe(getViewLifecycleOwner(), count -> {
            if (count != null) {
                tvStats.setText("Found " + count + " targets across scanned files");
            }
        });

        viewModel.customKeywords.observe(getViewLifecycleOwner(), this::updateKeywordSummary);

        viewModel.analysisFinishedTrigger.observe(getViewLifecycleOwner(), triggered -> {
            if (Boolean.TRUE.equals(triggered)) {
                List<File> reports = viewModel.analysisReportFiles.getValue();
                if (reports != null && !reports.isEmpty()) {
                    openReportsInEditor(reports);
                }
                viewModel.clearAnalysisFinishedTrigger();
                checkLastReportAvailability();
            }
        });
    }

    private void updateKeywordSummary(List<KeywordModel> keywords) {
        int count = (keywords != null) ? keywords.size() : 0;
        tvKeywordSummary.setText("Configured Targets: " + count + " keywords");
    }

    private void openReportsInEditor(List<File> reports) {
        Intent intent = new Intent(getActivity(), TextEditorActivityV2.class);
        ArrayList<String> paths = new ArrayList<>();
        for (File f : reports) paths.add(f.getAbsolutePath());
        intent.putStringArrayListExtra("filePaths", paths);
        startActivity(intent);
    }

    private void startMultiSearch() {
        List<KeywordModel> kwList = viewModel.customKeywords.getValue();
        if (kwList == null || kwList.isEmpty()) {
            Toast.makeText(getContext(), "Add some keywords first", Toast.LENGTH_SHORT).show();
            return;
        }

        io.captain.tools.model.DexSearchOptions options = new io.captain.tools.model.DexSearchOptions(
                "", 
                cbSmali.isChecked(),
                false, 
                false, 
                false, 
                cbStrings.isChecked(),
                cbSkipLibs.isChecked(),
                false, 
                false, 
                false, 
                cbCase.isChecked(),
                cbExactMatch.isChecked(),
                false, 
                cbRegex.isChecked(),
                false 
        );

        List<String> keywordsOnly = new ArrayList<>();
        for (KeywordModel m : kwList) keywordsOnly.add(m.keyword);

        viewModel.executeMultiSearch(keywordsOnly, options);
        
        layoutProgress.setVisibility(View.VISIBLE);
        progressBar.setIndeterminate(true);
        tvStatus.setText("Initiating multi-threaded intel scan...");
    }

    // --- INNER ADAPTER FOR KEYWORD MANAGER ---
    private static class KeywordManagerAdapter extends RecyclerView.Adapter<KeywordManagerAdapter.VH> {
        private final List<KeywordModel> list;
        private final java.util.function.Consumer<KeywordModel> onDelete;
        private final java.util.function.Consumer<KeywordModel> onClick;

        KeywordManagerAdapter(List<KeywordModel> list, java.util.function.Consumer<KeywordModel> onDelete, java.util.function.Consumer<KeywordModel> onClick) {
            this.list = list;
            this.onDelete = onDelete;
            this.onClick = onClick;
        }

        @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            return new VH(LayoutInflater.from(p.getContext()).inflate(R.layout.item_keyword_advanced, p, false));
        }

        @Override public void onBindViewHolder(@NonNull VH h, int pos) {
            KeywordModel m = list.get(pos);
            h.tvText.setText(m.keyword);
            h.tvLevel.setText(m.getLevelName());
            h.tvLevel.setTextColor(m.getLevelColor());
            h.indicator.setBackgroundColor(m.getLevelColor());
            
            h.btnDelete.setOnClickListener(v -> {
                onDelete.accept(m);
                int currentPos = h.getBindingAdapterPosition();
                if (currentPos != RecyclerView.NO_POSITION) {
                    notifyItemRemoved(currentPos);
                }
            });
            h.itemView.setOnClickListener(v -> onClick.accept(m));
        }

        @Override public int getItemCount() { return list.size(); }

        static class VH extends RecyclerView.ViewHolder {
            TextView tvText, tvLevel;
            View indicator;
            ImageView btnDelete;
            VH(View v) {
                super(v);
                tvText = v.findViewById(R.id.tvKeywordText);
                tvLevel = v.findViewById(R.id.tvLevelName);
                indicator = v.findViewById(R.id.levelIndicator);
                btnDelete = v.findViewById(R.id.btnDelete);
            }
        }
    }

    // --- INNER ADAPTER FOR PROFILE MANAGER ---
    private static class ProfileAdapter extends RecyclerView.Adapter<ProfileAdapter.VH> {
        private final List<SearchProfile> profiles;
        private final java.util.function.Consumer<SearchProfile> onSelect;
        private final java.util.function.Consumer<SearchProfile> onDelete;

        ProfileAdapter(List<SearchProfile> profiles, java.util.function.Consumer<SearchProfile> onSelect, java.util.function.Consumer<SearchProfile> onDelete) {
            this.profiles = profiles;
            this.onSelect = onSelect;
            this.onDelete = onDelete;
        }

        @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            return new VH(LayoutInflater.from(p.getContext()).inflate(R.layout.item_keyword_advanced, p, false));
        }

        @Override public void onBindViewHolder(@NonNull VH h, int pos) {
            SearchProfile profile = profiles.get(pos);
            h.tvText.setText(profile.getName());
            h.tvLevel.setText(profile.getKeywords().size() + " keywords");
            h.tvLevel.setTextColor(0xFF03A9F4);
            h.indicator.setBackgroundColor(0xFF03A9F4);

            h.btnDelete.setOnClickListener(v -> onDelete.accept(profile));
            h.itemView.setOnClickListener(v -> onSelect.accept(profile));
        }

        @Override public int getItemCount() { return profiles.size(); }

        static class VH extends RecyclerView.ViewHolder {
            TextView tvText, tvLevel;
            View indicator;
            ImageView btnDelete;
            VH(View v) {
                super(v);
                tvText = v.findViewById(R.id.tvKeywordText);
                tvLevel = v.findViewById(R.id.tvLevelName);
                indicator = v.findViewById(R.id.levelIndicator);
                btnDelete = v.findViewById(R.id.btnDelete);
            }
        }
    }
}
