package io.captain.tools.ui.editor;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;
import java.io.File;
import io.captain.tools.R;
import io.captain.tools.model.DexNode;
import io.captain.tools.model.AnalysisResult;
import io.captain.tools.model.KeywordModel;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.ImageView;
import io.captain.tools.viewmodel.DexViewModel;
import io.captain.tools.util.DialogHelper;
import io.captain.tools.ui.common.ExplorerActivity;
import io.captain.tools.ui.editor.TextEditorActivityV2;
import io.captain.tools.core.system.TaskScheduler;
import io.captain.tools.util.SubscriptionManager;

import dagger.hilt.android.AndroidEntryPoint;

@AndroidEntryPoint
public class DexSmartScanFragment extends Fragment {

    private DexViewModel viewModel;
    private AnalysisAdapter adapter;
    private com.google.android.material.button.MaterialButton btnSearchKeywords, btnManageKeywords, btnOpenLastReport;
    private TextView tvDensityScore, tvTotalMatches;
    private com.google.android.material.materialswitch.MaterialSwitch switchStrictMatch, switchSkipUnimportant;

    private androidx.appcompat.app.AlertDialog proProgressDialog;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_dex_smart_scan, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(DexViewModel.class);

        tvDensityScore = view.findViewById(R.id.tvRiskScore);
        tvTotalMatches = view.findViewById(R.id.tvTotalFinds);
        btnSearchKeywords = view.findViewById(R.id.btnSearchKeywords);
        btnManageKeywords = view.findViewById(R.id.btnManageKeywords);
        btnOpenLastReport = view.findViewById(R.id.btnOpenLastReport);
        switchStrictMatch = view.findViewById(R.id.switchStrictMatch);
        switchSkipUnimportant = view.findViewById(R.id.switchSkipUnimportant);
        
        RecyclerView rv = view.findViewById(R.id.rvSmartResults);
        rv.setLayoutManager(new LinearLayoutManager(getContext()));
        adapter = new AnalysisAdapter(new ArrayList<>(), result -> {
            if (getActivity() instanceof io.captain.tools.ui.dex.DexEliteEditorActivity) {
                ((io.captain.tools.ui.dex.DexEliteEditorActivity) getActivity()).openClassAtLine(result.classDescriptor, result.lineNumber, "");
            }
        });
        rv.setAdapter(adapter);

        btnSearchKeywords.setOnClickListener(v -> {

            
            List<KeywordModel> keywords = viewModel.customKeywords.getValue();
            if (keywords == null || keywords.isEmpty()) {
                Toast.makeText(getContext(), getString(R.string.no_history), Toast.LENGTH_SHORT).show();
                showKeywordChoiceDialog();
            } else {
                adapter.clear();
                viewModel.executeKeywordScan(switchStrictMatch.isChecked(), switchSkipUnimportant.isChecked());
            }
        });

        btnManageKeywords.setOnClickListener(v -> showKeywordChoiceDialog());

        observeViewModel();
        viewModel.loadCustomKeywords();
        
        btnOpenLastReport.setOnClickListener(v -> {
            List<File> reports = viewModel.analysisReportFiles.getValue();
            if (reports != null && !reports.isEmpty()) {
                openReports(reports);
            } else {
                Toast.makeText(getContext(), getString(R.string.no_report_msg), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showProRequirementDialog() {
        DialogHelper.showProLockDialog(requireContext(), R.string.pro_feature_title_lux, R.string.pro_feature_msg_lux);
    }

    private void openReports(List<File> reports) {
        Intent intent = new Intent(getContext(), TextEditorActivityV2.class);
        ArrayList<String> paths = new ArrayList<>();
        for (File f : reports) paths.add(f.getAbsolutePath());
        intent.putStringArrayListExtra("filePaths", paths);
        startActivity(intent);
    }

    private void observeViewModel() {
        viewModel.newAnalysisResults.observe(getViewLifecycleOwner(), results -> {
            if (results != null && !results.isEmpty() && !Boolean.TRUE.equals(viewModel.isAnalysisActive.getValue())) {
                adapter.addResults(results);
            }
        });

        viewModel.analysisSummary.observe(getViewLifecycleOwner(), summary -> {
            if (summary != null) {
                tvDensityScore.setText(String.valueOf(summary.riskScore));
                tvTotalMatches.setText(String.valueOf(summary.totalFound));
            }
        });

        viewModel.isAnalysisActive.observe(getViewLifecycleOwner(), active -> {
            boolean analyzing = Boolean.TRUE.equals(active);
            if (analyzing) {
                showProProgressDialog();
            } else {
                dismissProProgressDialog();
            }
            
            btnSearchKeywords.setEnabled(!analyzing);
            btnManageKeywords.setEnabled(!analyzing);
            btnOpenLastReport.setEnabled(!analyzing);
        });

        viewModel.analysisProgress.observe(getViewLifecycleOwner(), progress -> {
            if (progress != null && proProgressDialog != null && proProgressDialog.isShowing()) {
                com.google.android.material.progressindicator.LinearProgressIndicator bar = proProgressDialog.findViewById(R.id.proProgressBar);
                if (bar != null) bar.setProgress(progress);
            }
        });

        viewModel.searchFoundCount.observe(getViewLifecycleOwner(), count -> {
            if (count != null && proProgressDialog != null && proProgressDialog.isShowing()) {
                TextView tvCount = proProgressDialog.findViewById(R.id.tvFoundCount);
                if (tvCount != null) tvCount.setText(getString(R.string.targets_found_fmt, count));
            }
        });

        viewModel.analysisFinishedTrigger.observe(getViewLifecycleOwner(), triggered -> {
            if (Boolean.TRUE.equals(triggered)) {
                List<File> reports = viewModel.analysisReportFiles.getValue();
                if (reports != null && !reports.isEmpty()) {
                    openReports(reports);
                }
                viewModel.clearAnalysisFinishedTrigger();
            }
        });
    }

    private void showProProgressDialog() {
        if (proProgressDialog == null) {
            View v = getLayoutInflater().inflate(R.layout.dialog_search_progress_pro, null);
            proProgressDialog = new androidx.appcompat.app.AlertDialog.Builder(requireContext(), R.style.TransparentDialog)
                    .setView(v)
                    .setCancelable(false)
                    .create();
            
            v.findViewById(R.id.btnStopSearchPro).setOnClickListener(view -> viewModel.cancelSearch());
            
            TextView tvStatus = v.findViewById(R.id.tvScanningStatus);
            if (tvStatus != null) tvStatus.setText(getString(R.string.discovery_in_progress));
        }
        proProgressDialog.show();
        if (proProgressDialog.getWindow() != null) {
            proProgressDialog.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.90), android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void dismissProProgressDialog() {
        if (proProgressDialog != null && proProgressDialog.isShowing()) {
            proProgressDialog.dismiss();
        }
    }

    private void showKeywordChoiceDialog() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(60, 80, 60, 80);
        root.setBackgroundColor(0xFF121212);

        TextView title = new TextView(getContext());
        title.setText(getString(R.string.keyword_intelligence_title));
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, 60);
        root.addView(title);

        com.google.android.material.button.MaterialButton btnView = new com.google.android.material.button.MaterialButton(requireContext());
        btnView.setText(getString(R.string.view_manage_keywords));
        btnView.setIconResource(R.drawable.ic_folder);
        btnView.setCornerRadius(30);
        btnView.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF2C2C2E));
        btnView.setOnClickListener(v -> {
            dialog.dismiss();
            showKeywordManagerWindow();
        });
        root.addView(btnView);

        com.google.android.material.button.MaterialButton btnAdd = new com.google.android.material.button.MaterialButton(requireContext());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = 40;
        btnAdd.setLayoutParams(params);
        btnAdd.setText(getString(R.string.add_new_keywords));
        btnAdd.setIconResource(R.drawable.ic_add);
        btnAdd.setCornerRadius(30);
        btnAdd.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF2C2C2E));
        btnAdd.setOnClickListener(v -> {
            dialog.dismiss();
            showAddKeywordsDialog();
        });
        root.addView(btnAdd);

        dialog.setContentView(root);
        dialog.show();
    }

    private void showKeywordManagerWindow() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        View view = getLayoutInflater().inflate(R.layout.dialog_keyword_manager, null);
        dialog.setContentView(view);
        
        RecyclerView rv = view.findViewById(R.id.rvKeywords);
        rv.setLayoutManager(new LinearLayoutManager(getContext()));
        
        final List<KeywordModel> fullList = viewModel.customKeywords.getValue() != null ? 
                viewModel.customKeywords.getValue() : new ArrayList<>();
        final List<KeywordModel> filteredList = new ArrayList<>(fullList);
        
        java.util.Set<String> selectedKeywords = new java.util.HashSet<>();
        
        KeywordAdapter adapter = new KeywordAdapter(filteredList, kw -> {
            viewModel.removeCustomKeyword(kw.keyword);
            fullList.remove(kw);
            filteredList.remove(kw);
        }, kw -> {
            showImportancePicker(kw, null);
        });
        rv.setAdapter(adapter);

        EditText etFilter = view.findViewById(R.id.etFilterKeywords);
        etFilter.setHint(getString(R.string.search_filter_hint));
        etFilter.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String query = s.toString().toLowerCase();
                filteredList.clear();
                for (KeywordModel m : fullList) {
                    if (m.keyword.toLowerCase().contains(query)) filteredList.add(m);
                }
                adapter.notifyDataSetChanged();
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        
        view.findViewById(R.id.btnSelectAllKeywords).setOnClickListener(v -> {
            if (selectedKeywords.size() == filteredList.size()) {
                selectedKeywords.clear();
                adapter.setSelectionMode(false, selectedKeywords);
            } else {
                for (KeywordModel m : filteredList) selectedKeywords.add(m.keyword);
                adapter.setSelectionMode(true, selectedKeywords);
                showBulkActionsDialog(selectedKeywords, fullList, filteredList, () -> {
                    selectedKeywords.clear();
                    adapter.setSelectionMode(false, selectedKeywords);
                    adapter.notifyDataSetChanged();
                });
            }
        });

        view.findViewById(R.id.btnExportKeywords).setOnClickListener(v -> {
            StringBuilder sb = new StringBuilder();
            for (KeywordModel m : filteredList) sb.append(m.keyword).append("\n");
            Toast.makeText(getContext(), getString(R.string.keywords_copied_msg), Toast.LENGTH_SHORT).show();
            android.content.ClipboardManager clipboard = (android.content.ClipboardManager) requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            android.content.ClipData clip = android.content.ClipData.newPlainText("Keywords", sb.toString());
            clipboard.setPrimaryClip(clip);
        });
        
        view.findViewById(R.id.btnDone).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void showBulkActionsDialog(java.util.Set<String> selected, List<KeywordModel> full, List<KeywordModel> filtered, Runnable onDone) {
        BottomSheetDialog bulkDialog = new BottomSheetDialog(requireContext());
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(60, 60, 60, 80);
        root.setBackgroundColor(0xFF121212);

        TextView title = new TextView(getContext());
        title.setText(getString(R.string.bulk_actions_fmt, selected.size()));
        title.setTextColor(Color.WHITE);
        title.setTextSize(18);
        title.setPadding(0, 0, 0, 40);
        root.addView(title);

        com.google.android.material.button.MaterialButton btnDelete = new com.google.android.material.button.MaterialButton(requireContext());
        btnDelete.setText(getString(R.string.delete_selected_keywords));
        btnDelete.setIconResource(R.drawable.ic_delete);
        btnDelete.setCornerRadius(20);
        btnDelete.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF2C2C2E));
        btnDelete.setTextColor(0xFF888888);
        btnDelete.setOnClickListener(v -> {
            for (String k : selected) {
                viewModel.removeCustomKeyword(k);
                full.removeIf(m -> m.keyword.equals(k));
                filtered.removeIf(m -> m.keyword.equals(k));
            }
            Toast.makeText(getContext(), getString(R.string.deleted_successfully), Toast.LENGTH_SHORT).show();
            bulkDialog.dismiss();
            onDone.run();
        });
        root.addView(btnDelete);

        com.google.android.material.button.MaterialButton btnSetLevel = new com.google.android.material.button.MaterialButton(requireContext());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = 30;
        btnSetLevel.setLayoutParams(p);
        btnSetLevel.setText(getString(R.string.set_importance_all));
        btnSetLevel.setIconResource(R.drawable.ic_manage);
        btnSetLevel.setCornerRadius(20);
        btnSetLevel.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF2C2C2E));
        btnSetLevel.setOnClickListener(v -> {
            bulkDialog.dismiss();
            showImportancePicker(null, selected);
            onDone.run();
        });
        root.addView(btnSetLevel);

        bulkDialog.setContentView(root);
        bulkDialog.show();
    }

    private void showImportancePicker(KeywordModel singleKw, java.util.Set<String> bulkSet) {
        BottomSheetDialog picker = new BottomSheetDialog(requireContext());
        View view = getLayoutInflater().inflate(R.layout.dialog_importance_picker, null);
        picker.setContentView(view);

        java.util.function.Consumer<Integer> updateLogic = (level) -> {
            if (singleKw != null) {
                viewModel.addCustomKeyword(singleKw.keyword, level);
            } else if (bulkSet != null) {
                for (String k : bulkSet) viewModel.addCustomKeyword(k, level);
            }
            picker.dismiss();
            Toast.makeText(getContext(), getString(R.string.updated_importance_msg), Toast.LENGTH_SHORT).show();
        };

        view.findViewById(R.id.cardCritical).setOnClickListener(v -> updateLogic.accept(4));
        view.findViewById(R.id.cardHigh).setOnClickListener(v -> updateLogic.accept(3));
        view.findViewById(R.id.cardMedium).setOnClickListener(v -> updateLogic.accept(2));
        view.findViewById(R.id.cardNormal).setOnClickListener(v -> updateLogic.accept(1));
        view.findViewById(R.id.cardLow).setOnClickListener(v -> updateLogic.accept(0));

        picker.show();
    }

    private void showAddKeywordsDialog() {
        android.app.AlertDialog.Builder builder = new android.app.AlertDialog.Builder(getContext(), R.style.CustomAlertDialog);
        
        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(60, 40, 60, 20);
        
        TextView title = new TextView(getContext());
        title.setText(getString(R.string.add_new_keywords));
        title.setTextColor(Color.WHITE);
        title.setTextSize(18);
        title.setPadding(0, 0, 0, 30);
        layout.addView(title);
        
        EditText input = new EditText(getContext());
        input.setHint(getString(R.string.type_keywords_hint));
        input.setHintTextColor(0xFF555555);
        input.setTextColor(Color.WHITE);
        input.setPadding(40, 40, 40, 40);
        input.setMinLines(6);
        input.setGravity(Gravity.TOP);
        if (input.getBackground() == null) input.setBackgroundColor(0xFF1C2733);
        layout.addView(input);
        
        builder.setView(layout);
        
        builder.setPositiveButton(getString(R.string.add_all), (dialog, which) -> {
            String text = input.getText().toString();
            String[] lines = text.split("\n");
            int count = 0;
            for (String line : lines) {
                if (!line.trim().isEmpty()) {
                    viewModel.addCustomKeyword(line.trim(), 1); 
                    count++;
                }
            }
            Toast.makeText(getContext(), getString(R.string.added_keywords_msg, count), Toast.LENGTH_SHORT).show();
        });
        
        builder.setNegativeButton(getString(R.string.cancel), null);
        
        android.app.AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setTextColor(0xFF888888);
            dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).setTextColor(0xFF888888);
        });
        dialog.show();
    }

    private static class KeywordAdapter extends RecyclerView.Adapter<KeywordAdapter.VH> {
        private final List<KeywordModel> list;
        private final java.util.function.Consumer<KeywordModel> onDelete;
        private final java.util.function.Consumer<KeywordModel> onLongClick;
        private boolean selectionMode = false;
        private java.util.Set<String> selectedSet = new java.util.HashSet<>();

        KeywordAdapter(List<KeywordModel> list, java.util.function.Consumer<KeywordModel> onDelete, java.util.function.Consumer<KeywordModel> onLongClick) {
            this.list = list;
            this.onDelete = onDelete;
            this.onLongClick = onLongClick;
        }

        void setSelectionMode(boolean active, java.util.Set<String> set) {
            this.selectionMode = active;
            this.selectedSet = set;
            notifyDataSetChanged();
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
            
            h.checkBox.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
            h.checkBox.setChecked(selectedSet.contains(m.keyword));
            
            h.btnDelete.setOnClickListener(v -> {
                int p = h.getBindingAdapterPosition();
                if (p != RecyclerView.NO_POSITION) {
                    onDelete.accept(list.get(p));
                    notifyItemRemoved(p);
                }
            });
            h.itemView.setOnLongClickListener(v -> {
                onLongClick.accept(m);
                return true;
            });
        }

        @Override public int getItemCount() { return list.size(); }

        static class VH extends RecyclerView.ViewHolder {
            TextView tvText, tvLevel;
            View indicator;
            ImageView btnDelete;
            android.widget.CheckBox checkBox;
            VH(View v) {
                super(v);
                tvText = v.findViewById(R.id.tvKeywordText);
                tvLevel = v.findViewById(R.id.tvLevelName);
                indicator = v.findViewById(R.id.levelIndicator);
                btnDelete = v.findViewById(R.id.btnDelete);
                checkBox = v.findViewById(R.id.cbSelect);
            }
        }
    }

    private static class AnalysisAdapter extends RecyclerView.Adapter<AnalysisAdapter.VH> {
        private final List<AnalysisResult> list;
        private final java.util.function.Consumer<AnalysisResult> listener;

        AnalysisAdapter(List<AnalysisResult> list, java.util.function.Consumer<AnalysisResult> listener) {
            this.list = list;
            this.listener = listener;
        }

        void addResults(List<AnalysisResult> results) {
            int start = list.size();
            list.addAll(results);
            notifyItemRangeInserted(start, results.size());
        }

        void clear() {
            int size = list.size();
            list.clear();
            notifyItemRangeRemoved(0, size);
        }

        @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            return new VH(LayoutInflater.from(p.getContext()).inflate(R.layout.item_analysis_result, p, false));
        }

        @Override public void onBindViewHolder(@NonNull VH h, int pos) {
            AnalysisResult r = list.get(pos);
            h.tvCategory.setText(r.category.name());
            h.tvScore.setText("+" + r.score);
            h.tvClass.setText(r.classDescriptor);
            h.tvMethod.setText(r.methodName != null ? r.methodName : "Class Level");
            h.tvSnippet.setText(r.snippet);
            h.tvInstruction.setText(r.aiInstruction);
            h.itemView.setOnClickListener(v -> listener.accept(r));
        }

        @Override public int getItemCount() { return list.size(); }

        static class VH extends RecyclerView.ViewHolder {
            TextView tvCategory, tvScore, tvClass, tvMethod, tvSnippet, tvInstruction;
            VH(View v) {
                super(v);
                tvCategory = v.findViewById(R.id.tvCategory);
                tvScore = v.findViewById(R.id.tvScore);
                tvClass = v.findViewById(R.id.tvClassDescriptor);
                tvMethod = v.findViewById(R.id.tvMethodName);
                tvSnippet = v.findViewById(R.id.tvSnippet);
                tvInstruction = v.findViewById(R.id.tvInstruction);
            }
        }
    }
}
