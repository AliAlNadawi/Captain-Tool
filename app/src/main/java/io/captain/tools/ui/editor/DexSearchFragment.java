package io.captain.tools.ui.editor;

import android.os.Bundle;
import android.text.SpannableString;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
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
import io.captain.tools.R;
import io.captain.tools.model.DexNode;
import io.captain.tools.model.DexSearchOptions;
import io.captain.tools.model.DexSearchResult;
import io.captain.tools.model.DexTreeNode;
import io.captain.tools.model.HistoryItem;
import io.captain.tools.viewmodel.DexViewModel;
import io.captain.tools.ui.common.ExplorerActivity;

import dagger.hilt.android.AndroidEntryPoint;

@AndroidEntryPoint
public class DexSearchFragment extends Fragment implements SearchPageAdapter.OnSearchInteractionListener {

    private DexViewModel viewModel;
    private RecyclerView rvSearch;
    private SearchPageAdapter adapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_dex_search, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(DexViewModel.class);
        
        initViews(view);
        observeViewModel();
    }

    private io.captain.tools.ui.dialog.AlertProgress progressDialog;

    private void initViews(View view) {
        rvSearch = view.findViewById(R.id.rvSearchPage);
        rvSearch.setLayoutManager(new LinearLayoutManager(getContext()));
        
        adapter = new SearchPageAdapter(
                viewModel.getUiState().treeSearchResults,
                viewModel.getUiState().lastSearchQuery,
                Boolean.TRUE.equals(viewModel.isSearchActive.getValue()),
                this
        );
        rvSearch.setAdapter(adapter);
    }

    private void observeViewModel() {
        viewModel.isSearchActive.observe(getViewLifecycleOwner(), active -> {
            boolean isSearching = Boolean.TRUE.equals(active);
            adapter.updateState(viewModel.getUiState().lastSearchQuery, isSearching, null);
            
            if (isSearching) {
                showProProgressDialog();
            } else {
                dismissProProgressDialog();
            }
        });

        viewModel.searchProgress.observe(getViewLifecycleOwner(), progress -> {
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

        viewModel.treeSearchResults.observe(getViewLifecycleOwner(), results -> {
            adapter.updateState(viewModel.getUiState().lastSearchQuery, false, results);
        });

        viewModel.exportStatus.observe(getViewLifecycleOwner(), status -> {
            if (status != null && status.startsWith("Exported to:")) {
                Toast.makeText(getContext(), status, Toast.LENGTH_LONG).show();
            }
        });
    }

    private androidx.appcompat.app.AlertDialog proProgressDialog;

    private void showProProgressDialog() {
        if (proProgressDialog == null) {
            View v = getLayoutInflater().inflate(R.layout.dialog_search_progress_pro, null);
            proProgressDialog = new androidx.appcompat.app.AlertDialog.Builder(requireContext(), R.style.TransparentDialog)
                    .setView(v)
                    .setCancelable(false)
                    .create();
            
            v.findViewById(R.id.btnStopSearchPro).setOnClickListener(view -> viewModel.cancelSearch());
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

    @Override public void onNewSearchRequested() {
        SearchDialogFragment dialog = new SearchDialogFragment();
        dialog.setOnSearchListener((query, options) -> {
            viewModel.addHistoryItem(query, "Deep Search", HistoryItem.TYPE_SEARCH);
            viewModel.getUiState().lastSearchQuery = query;
            viewModel.getUiState().treeSearchResults.clear();
            viewModel.getUiState().isSearching = true;
            adapter.updateState(query, true, null);
            
            viewModel.executeSearch(query, options);
        });
        dialog.show(getChildFragmentManager(), "search_dialog");
    }

    @Override public void onClearResultsRequested() {
        viewModel.getUiState().treeSearchResults.clear();
        viewModel.getUiState().isSearching = false;
        adapter.updateState("", false, null);
    }
    @Override public void onResultClicked(DexSearchResult result, int lineNumber) {
        if (result == null) {
            Toast.makeText(getContext(), "Error: Search result data is missing", Toast.LENGTH_SHORT).show();
            return;
        }
        if (getActivity() instanceof io.captain.tools.ui.dex.DexEliteEditorActivity) {
            ((io.captain.tools.ui.dex.DexEliteEditorActivity) getActivity()).openClassAtLine(result.classDescriptor, lineNumber, adapter.lastSearchQuery);
        }
    }

    @Override public CharSequence buildHighlightedText(String text, String query) {
        if (query == null || query.isEmpty() || text == null) return text;
        
        String lowerText = text.toLowerCase();
        String lowerQuery = query.toLowerCase();
        int start = lowerText.indexOf(lowerQuery);
        
        if (start == -1) return text;

        // --- SMART TRUNCATION LOGIC ---
        int contextBuffer = 30; // Number of characters to show around the query
        int textLength = text.length();
        
        int displayStart = Math.max(0, start - contextBuffer);
        int displayEnd = Math.min(textLength, start + query.length() + contextBuffer);
        
        StringBuilder sb = new StringBuilder();
        if (displayStart > 0) sb.append("...");
        sb.append(text.substring(displayStart, displayEnd));
        if (displayEnd < textLength) sb.append("...");
        
        String visibleText = sb.toString();
        SpannableString ss = new SpannableString(visibleText);
        
        // Find position of query in the NEW truncated string
        String lowerVisible = visibleText.toLowerCase();
        int highlightStart = lowerVisible.indexOf(lowerQuery);
        
        if (highlightStart != -1) {
            int highlightEnd = highlightStart + query.length();
            // Professional Elite Highlight: Gold Background + Black Text for perfect contrast
            ss.setSpan(new BackgroundColorSpan(0xFFFFD700), highlightStart, highlightEnd, 0); 
            ss.setSpan(new ForegroundColorSpan(0xFF000000), highlightStart, highlightEnd, 0);
        }

        return ss;
    }
}
