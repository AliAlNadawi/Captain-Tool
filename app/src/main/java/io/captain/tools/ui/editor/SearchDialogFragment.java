package io.captain.tools.ui.editor;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AutoCompleteTextView;
import android.widget.CheckBox;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;

import java.util.ArrayList;
import java.util.List;

import io.captain.tools.R;
import io.captain.tools.core.dex.DexParser;
import io.captain.tools.model.DexSearchOptions;
import io.captain.tools.model.HistoryItem;
import io.captain.tools.viewmodel.DexViewModel;

import dagger.hilt.android.AndroidEntryPoint;

@AndroidEntryPoint
public class SearchDialogFragment extends DialogFragment {

    public interface OnSearchListener {
        void onSearch(String query, DexSearchOptions options);
    }

    private OnSearchListener listener;

    public void setOnSearchListener(OnSearchListener listener) {
        this.listener = listener;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_dex_search, null);
        AutoCompleteTextView etQuery = v.findViewById(R.id.etSearchQuery);
        CheckBox cbMatchCase = v.findViewById(R.id.cbMatchCase);
        CheckBox cbRegex = v.findViewById(R.id.cbRegex);
        CheckBox cbExact = v.findViewById(R.id.cbExactMatch);
        CheckBox cbFragments = v.findViewById(R.id.cbSearchInFragments);
        CheckBox cbSkipUnimportant = v.findViewById(R.id.cbSkipUnimportant);

        // --- SMART UI INTERACTIVITY (REFINED) ---
        
        // Initial State
        cbFragments.setEnabled(cbExact.isChecked() && !cbRegex.isChecked());
        
        // 1. Exact Match Listener
        cbExact.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                // If Exact is turned ON, turn OFF Regex
                cbRegex.setChecked(false);
                cbFragments.setEnabled(true);
            } else {
                cbFragments.setEnabled(false);
                cbFragments.setChecked(false);
            }
        });

        // 2. Regex Listener
        cbRegex.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                // If Regex is turned ON, turn OFF Exact and Fragments
                cbExact.setChecked(false);
                cbFragments.setEnabled(false);
                cbFragments.setChecked(false);
            }
        });

        // 3. Fragments Dependency (Final Safety Check)
        cbFragments.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked && !cbExact.isChecked()) {
                cbFragments.setChecked(false); // Should not happen with enabled logic but for safety
            }
        });

        DexViewModel viewModel = new ViewModelProvider(requireActivity()).get(DexViewModel.class);
        List<HistoryItem> history = new ArrayList<>();
        if (viewModel.historyItems.getValue() != null) {
            for (HistoryItem item : viewModel.historyItems.getValue()) {
                if (item.type == HistoryItem.TYPE_SEARCH) history.add(item);
            }
        }

        HistoryDropdownAdapter historyAdapter = new HistoryDropdownAdapter(requireContext(), history, item -> {
            viewModel.removeHistoryItemByTitle(item.title);
            history.remove(item);
            // Re-show dropdown after deletion so it stays open
            etQuery.post(() -> {
                if (!history.isEmpty()) {
                    etQuery.showDropDown();
                }
            });
        });
        etQuery.setAdapter(historyAdapter);
        etQuery.setThreshold(1);
        
        v.findViewById(R.id.btnShowHistory).setOnClickListener(v1 -> {
            if (!history.isEmpty()) {
                etQuery.showDropDown();
            } else {
                Toast.makeText(requireContext(), R.string.no_history, Toast.LENGTH_SHORT).show();
            }
        });

        etQuery.setOnItemClickListener((parent, view, position, id) -> {
            HistoryItem selected = (HistoryItem) parent.getItemAtPosition(position);
            etQuery.setText(selected.title);
            etQuery.setSelection(selected.title.length());
        });
        
        android.widget.Spinner spinnerType = v.findViewById(R.id.spinnerSearchType);
        String[] types = {
            getString(R.string.search_type_deep),
            getString(R.string.search_type_classes), 
            getString(R.string.search_type_methods), 
            getString(R.string.search_type_fields), 
            getString(R.string.search_type_strings)
        };
        android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item, types);
        spinnerType.setAdapter(adapter);

        AlertDialog dialog = new AlertDialog.Builder(requireContext(), R.style.CustomAlertDialog)
                .setView(v)
                .create();

        v.findViewById(R.id.btnClear).setOnClickListener(view -> dialog.dismiss());
        v.findViewById(R.id.btnDoSearch).setOnClickListener(view -> {
            String query = etQuery.getText().toString();
            if (!query.isEmpty() && listener != null) {
                int typePos = spinnerType.getSelectedItemPosition();
                
                DexSearchOptions options = new DexSearchOptions(
                    query,
                    (typePos == 0), // smali (Deep Search covers everything)
                    (typePos == 0 || typePos == 1), // classes
                    (typePos == 0 || typePos == 2), // methods
                    (typePos == 0 || typePos == 3), // fields
                    (typePos == 0 || typePos == 4), // strings
                    false, // excludeLibs
                    cbSkipUnimportant.isChecked(),
                    false, // skipLargeFiles
                    false, // skipLargeStrings
                    cbMatchCase.isChecked(),
                    cbExact.isChecked(),
                    cbFragments.isChecked(),
                    cbRegex.isChecked(),
                    false // incremental
                );
                
                listener.onSearch(query, options);
            }
            dialog.dismiss();
        });

        return dialog;
    }
}

