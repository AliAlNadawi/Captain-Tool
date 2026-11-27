package io.captain.tools.ui.dex;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.captain.tools.R;

public class EliteNavigationDialog extends BottomSheetDialogFragment {

    public interface OnElementSelectedListener {
        void onElementSelected(int line, String name);
        void onActionRequested(int actionType, String name, int startLine, int endLine);
    }

    public static final int ACTION_JAVA = 1;
    public static final int ACTION_FLOW = 2;

    private OnElementSelectedListener listener;
    private List<NavElement> allElements = new ArrayList<>();
    private List<NavElement> filteredElements = new ArrayList<>();
    private NavAdapter adapter;
    private String smaliCode;
    private int currentFilter = 0; // 0: All, 1: Methods, 2: Fields, 3: Strings

    public static EliteNavigationDialog newInstance(String smaliCode) {
        EliteNavigationDialog fragment = new EliteNavigationDialog();
        Bundle args = new Bundle();
        args.putString("smaliCode", smaliCode);
        fragment.setArguments(args);
        return fragment;
    }

    public void setOnElementSelectedListener(OnElementSelectedListener listener) {
        this.listener = listener;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            smaliCode = getArguments().getString("smaliCode");
            parseElements();
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = (BottomSheetDialog) super.onCreateDialog(savedInstanceState);
        dialog.setOnShowListener(d -> {
            View bottomSheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(bottomSheet);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                behavior.setSkipCollapsed(true);
            }
        });
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.dialog_elite_navigation_sheet, container, false);

        EditText etSearch = v.findViewById(R.id.etNavSearch);
        RecyclerView rv = v.findViewById(R.id.rvNavElements);
        ChipGroup chipGroup = v.findViewById(R.id.chipGroupFilter);
        TextView tvCount = v.findViewById(R.id.tvElementCount);

        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new NavAdapter();
        rv.setAdapter(adapter);

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                filter(s.toString());
                tvCount.setText(filteredElements.size() + " elements");
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        chipGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                currentFilter = 0;
            } else {
                int id = checkedIds.get(0);
                if (id == R.id.chipAll) currentFilter = 0;
                else if (id == R.id.chipMethods) currentFilter = 1;
                else if (id == R.id.chipFields) currentFilter = 2;
                else if (id == R.id.chipStrings) currentFilter = 3;
            }
            filter(etSearch.getText().toString());
            tvCount.setText(filteredElements.size() + " elements");
        });

        tvCount.setText(allElements.size() + " elements");
        
        return v;
    }

    private void parseElements() {
        allElements.clear();
        if (smaliCode == null) return;

        // Turbo Regex Parser
        Pattern p = Pattern.compile("^\\s*(\\.(method|field)|const-string).*$", Pattern.MULTILINE);
        Matcher m = p.matcher(smaliCode);
        
        String[] lines = smaliCode.split("\n");
        int lineCounter = 0;
        int lastIndex = 0;

        // Better approach for line counting in large files
        List<Integer> lineOffsets = new ArrayList<>();
        lineOffsets.add(0);
        for (int i = 0; i < smaliCode.length(); i++) {
            if (smaliCode.charAt(i) == '\n') lineOffsets.add(i + 1);
        }

        m = Pattern.compile("^\\.method\\s+(.*)\\s([a-zA-Z_$<>][a-zA-Z0-9_$<>]*)\\(", Pattern.MULTILINE).matcher(smaliCode);
        while (m.find()) {
            NavElement e = new NavElement();
            e.type = NavElement.TYPE_METHOD;
            e.name = m.group(2);
            e.desc = m.group(1);
            e.line = getLineAt(lineOffsets, m.start());
            
            // Find end of method
            int endMethod = smaliCode.indexOf(".end method", m.end());
            if (endMethod != -1) {
                e.endLine = getLineAt(lineOffsets, endMethod);
            }
            allElements.add(e);
        }

        m = Pattern.compile("^\\.field\\s+(.*)\\s([a-zA-Z0-9_$<>]+):(.*)$", Pattern.MULTILINE).matcher(smaliCode);
        while (m.find()) {
            NavElement e = new NavElement();
            e.type = NavElement.TYPE_FIELD;
            e.name = m.group(2);
            e.desc = m.group(3);
            e.line = getLineAt(lineOffsets, m.start());
            allElements.add(e);
        }

        m = Pattern.compile("const-string(?:/jumbo)?\\s+[vp]\\d+,\\s+\"((?:[^\"\\\\]|\\\\.)*)\"", Pattern.MULTILINE).matcher(smaliCode);
        while (m.find()) {
            NavElement e = new NavElement();
            e.type = NavElement.TYPE_STRING;
            e.name = m.group(1);
            e.desc = "String";
            e.line = getLineAt(lineOffsets, m.start());
            allElements.add(e);
        }
        
        filteredElements.addAll(allElements);
    }

    private int getLineAt(List<Integer> offsets, int index) {
        for (int i = 0; i < offsets.size(); i++) {
            if (offsets.get(i) > index) return i - 1;
        }
        return offsets.size() - 1;
    }

    private void filter(String q) {
        filteredElements.clear();
        String query = q.toLowerCase();
        for (NavElement e : allElements) {
            boolean typeMatch = (currentFilter == 0) || 
                               (currentFilter == 1 && e.type == NavElement.TYPE_METHOD) ||
                               (currentFilter == 2 && e.type == NavElement.TYPE_FIELD) ||
                               (currentFilter == 3 && e.type == NavElement.TYPE_STRING);
            
            if (typeMatch && (query.isEmpty() || e.name.toLowerCase().contains(query))) {
                filteredElements.add(e);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private class NavAdapter extends RecyclerView.Adapter<NavAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            return new VH(LayoutInflater.from(p.getContext()).inflate(R.layout.item_elite_nav, p, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int p) {
            NavElement e = filteredElements.get(p);
            h.name.setText(e.name);
            h.desc.setText(e.desc);
            
            int color;
            String typeChar;
            if (e.type == NavElement.TYPE_METHOD) {
                color = 0xFFD2A8FF; // Purple (Matches Instruction/Method)
                typeChar = "M";
            } else if (e.type == NavElement.TYPE_FIELD) {
                color = 0xFF7EE787; // Green (Matches Type/Field)
                typeChar = "F";
            } else {
                color = 0xFF79C0FF; // Light Blue (Matches String/Directive)
                typeChar = "S";
            }
            
            h.iconText.setText(typeChar);
            h.iconContainer.setBackgroundTintList(ColorStateList.valueOf(color));
            
            h.itemView.setOnClickListener(v -> {
                if (listener != null) listener.onElementSelected(e.line, e.name);
                dismiss();
            });

            h.itemView.setOnLongClickListener(v -> {
                if (e.type == NavElement.TYPE_METHOD && listener != null) {
                    androidx.appcompat.widget.PopupMenu popup = new androidx.appcompat.widget.PopupMenu(requireContext(), v);
                    popup.getMenu().add(0, 1, 0, "Smali to Java");
                    popup.getMenu().add(0, 2, 1, "Flowchart");
                    popup.setOnMenuItemClickListener(item -> {
                        if (item.getItemId() == 1) listener.onActionRequested(ACTION_JAVA, e.name, e.line, e.endLine);
                        else if (item.getItemId() == 2) listener.onActionRequested(ACTION_FLOW, e.name, e.line, e.endLine);
                        dismiss();
                        return true;
                    });
                    popup.show();
                }
                return true;
            });
        }

        @Override public int getItemCount() { return filteredElements.size(); }

        class VH extends RecyclerView.ViewHolder {
            TextView name, desc, iconText;
            View iconContainer;
            VH(View v) {
                super(v);
                name = v.findViewById(R.id.tvNavName);
                name.setTextColor(Color.WHITE); // Force high visibility
                desc = v.findViewById(R.id.tvNavDesc);
                desc.setTextColor(Color.parseColor("#BBBBBB")); // Subtle grey
                iconText = v.findViewById(R.id.tvNavIcon);
                iconContainer = v.findViewById(R.id.navIconContainer);
            }
        }
    }

    private static class NavElement {
        static final int TYPE_METHOD = 1;
        static final int TYPE_FIELD = 2;
        static final int TYPE_STRING = 3;
        int type;
        String name;
        String desc;
        int line;
        int endLine = -1;
    }
}
