package io.captain.tools.ui.editor;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import io.captain.tools.R;
import io.captain.tools.model.DexSearchResult;
import io.captain.tools.model.DexTreeNode;

/**
 * Redesigned Search Adapter (Tree-aware for Stability).
 */
public class SearchPageAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public static final int TYPE_FUNC = 1;
    public static final int TYPE_PACKAGE = 2;
    public static final int TYPE_CLASS = 3;
    public static final int TYPE_SNIPPET = 4;

    private final List<DexTreeNode> treeResults;
    private final List<Object> visibleItems = new ArrayList<>();
    public String lastSearchQuery;
    private boolean isSearching;
    private final OnSearchInteractionListener listener;

    public interface OnSearchInteractionListener {
        void onNewSearchRequested();
        void onClearResultsRequested();
        void onResultClicked(DexSearchResult result, int lineNumber);
        CharSequence buildHighlightedText(String text, String query);
    }

    public SearchPageAdapter(List<DexTreeNode> treeResults,
                             String lastSearchQuery,
                             boolean isSearching,
                             OnSearchInteractionListener listener) {
        this.treeResults = treeResults;
        this.lastSearchQuery = lastSearchQuery;
        this.isSearching = isSearching;
        this.listener = listener;
        rebuildVisibleList();
    }

    public void updateState(String query, boolean searching, List<DexTreeNode> newResults) {
        this.lastSearchQuery = query;
        this.isSearching = searching;
        if (newResults != null) {
            this.treeResults.clear();
            this.treeResults.addAll(newResults);
        }
        rebuildVisibleList();
        notifyDataSetChanged();
    }

    private void rebuildVisibleList() {
        visibleItems.clear();
        if (isSearching) return;
        
        // Add functions at top
        visibleItems.add(new FuncItem("New Search", android.R.drawable.ic_menu_search, 0));
        visibleItems.add(new FuncItem("Clear Results", android.R.drawable.ic_menu_close_clear_cancel, 1));

        for (DexTreeNode node : treeResults) {
            addNodeRecursive(node);
        }
    }

    private void addNodeRecursive(DexTreeNode node) {
        visibleItems.add(node);
        if (node.isExpanded) {
            for (DexTreeNode child : node.children) {
                addNodeRecursive(child);
            }
        }
    }

    private static class FuncItem {
        String title; int icon; int id;
        FuncItem(String t, int i, int id) { title = t; icon = i; this.id = id; }
    }

    @Override
    public int getItemViewType(int pos) {
        Object item = visibleItems.get(pos);
        if (item instanceof FuncItem) return TYPE_FUNC;
        DexTreeNode node = (DexTreeNode) item;
        if (node.isDirectory) return TYPE_PACKAGE;
        if (node.isSnippet) return TYPE_SNIPPET;
        return TYPE_CLASS;
    }

    @Override
    public int getItemCount() {
        return visibleItems.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        switch (viewType) {
            case TYPE_FUNC:
                return new FuncVH(inf.inflate(R.layout.item_search_function, parent, false));
            case TYPE_PACKAGE:
                return new PackageVH(inf.inflate(R.layout.item_dex_node, parent, false));
            case TYPE_CLASS:
                return new ClassVH(inf.inflate(R.layout.item_dex_node, parent, false));
            default:
                return new SnippetVH(inf.inflate(R.layout.item_dex_search_result, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int pos) {
        Object item = visibleItems.get(pos);
        if (holder instanceof FuncVH) {
            FuncItem fi = (FuncItem) item;
            FuncVH h = (FuncVH) holder;
            h.tv.setText(fi.title);
            h.img.setImageResource(fi.icon);
            h.itemView.setOnClickListener(v -> {
                if (fi.id == 0) listener.onNewSearchRequested();
                else listener.onClearResultsRequested();
            });
        } else if (holder instanceof PackageVH) {
            DexTreeNode node = (DexTreeNode) item;
            PackageVH h = (PackageVH) holder;
            h.tvName.setText(node.name);
            h.imgIcon.setImageResource(R.drawable.ic_folder);
            h.itemView.setPadding(node.depth * 40, h.itemView.getPaddingTop(), h.itemView.getPaddingRight(), h.itemView.getPaddingBottom());
            h.itemView.setOnClickListener(v -> toggleNode(node));
        } else if (holder instanceof ClassVH) {
            DexTreeNode node = (DexTreeNode) item;
            ClassVH h = (ClassVH) holder;
            h.tvName.setText(node.name);
            h.imgIcon.setImageResource(R.drawable.ic_class);
            h.itemView.setPadding(node.depth * 40, h.itemView.getPaddingTop(), h.itemView.getPaddingRight(), h.itemView.getPaddingBottom());
            h.itemView.setOnClickListener(v -> toggleNode(node));
        } else if (holder instanceof SnippetVH) {
            DexTreeNode node = (DexTreeNode) item;
            SnippetVH h = (SnippetVH) holder;
            h.tvSnippet.setText(listener.buildHighlightedText(node.name, lastSearchQuery));
            h.tvDexName.setText("Line " + node.lineNumber);
            h.tvMethodName.setVisibility(View.GONE);
            h.tvClassDescriptor.setVisibility(View.GONE);
            h.itemView.setPadding(node.depth * 40, h.itemView.getPaddingTop(), h.itemView.getPaddingRight(), h.itemView.getPaddingBottom());
            h.itemView.setOnClickListener(v -> listener.onResultClicked(node.searchResult, node.lineNumber));
        }
    }

    private void toggleNode(DexTreeNode node) {
        node.isExpanded = !node.isExpanded;
        rebuildVisibleList();
        notifyDataSetChanged();
    }

    public static class FuncVH extends RecyclerView.ViewHolder {
        public TextView tv; public ImageView img;
        public FuncVH(View v) { super(v); tv = v.findViewById(R.id.tvFuncTitle); img = v.findViewById(R.id.imgFuncIcon); }
    }

    public static class PackageVH extends RecyclerView.ViewHolder {
        public TextView tvName; public ImageView imgIcon;
        public PackageVH(View v) {
            super(v);
            tvName = v.findViewById(R.id.tvNodeName);
            imgIcon = v.findViewById(R.id.imgNodeIcon);
        }
    }

    public static class ClassVH extends RecyclerView.ViewHolder {
        public TextView tvName; public ImageView imgIcon;
        public ClassVH(View v) {
            super(v);
            tvName = v.findViewById(R.id.tvNodeName);
            imgIcon = v.findViewById(R.id.imgNodeIcon);
        }
    }

    public static class SnippetVH extends RecyclerView.ViewHolder {
        public TextView tvClassDescriptor, tvSnippet, tvMethodName, tvDexName;
        public SnippetVH(View v) {
            super(v);
            tvClassDescriptor = v.findViewById(R.id.tvClassDescriptor);
            tvSnippet = v.findViewById(R.id.tvSnippet);
            tvMethodName = v.findViewById(R.id.tvMethodName);
            tvDexName = v.findViewById(R.id.tvDexName);
        }
    }
}
