package io.captain.tools.ui.editor;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.captain.tools.R;

public class MethodsDialogFragment extends DialogFragment {

    public interface OnMethodSelectedListener {
        void onMethodSelected(int line);
    }

    private OnMethodSelectedListener listener;
    private List<MethodInfo> methods;
    private String smaliCode;

    public static MethodsDialogFragment newInstance(String smaliCode) {
        MethodsDialogFragment fragment = new MethodsDialogFragment();
        Bundle args = new Bundle();
        args.putString("smaliCode", smaliCode);
        fragment.setArguments(args);
        return fragment;
    }

    public void setOnMethodSelectedListener(OnMethodSelectedListener listener) {
        this.listener = listener;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            smaliCode = getArguments().getString("smaliCode");
            methods = extractMethods(smaliCode);
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        return super.onCreateDialog(savedInstanceState);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.dialog_modern_alert, container, false);

        ((TextView) v.findViewById(R.id.tvAlertTitle)).setText(getString(R.string.methods_list_title, (methods != null ? methods.size() : 0)));
        v.findViewById(R.id.tvAlertMessage).setVisibility(View.GONE);

        ViewGroup root = (ViewGroup) v.findViewById(R.id.tvAlertMessage).getParent();

        EditText etSearch = new EditText(requireContext());
        etSearch.setHint(R.string.search_method_hint);
        etSearch.setTextColor(0xFFEEEEEE);
        etSearch.setHintTextColor(0xFF888888);
        etSearch.setBackgroundResource(R.drawable.bg_search_box);
        etSearch.setPadding(30, 20, 30, 20);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(40, 0, 40, 20);
        root.addView(etSearch, root.indexOfChild(v.findViewById(R.id.tvAlertMessage)) + 1, lp);

        RecyclerView rv = new RecyclerView(requireContext());
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        
        MethodAdapter adapter = new MethodAdapter(methods);
        rv.setAdapter(adapter);

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { adapter.filter(s.toString()); }
            @Override public void afterTextChanged(Editable s) {}
        });

        LinearLayout.LayoutParams rvParams = new LinearLayout.LayoutParams(-1, (int) (getResources().getDisplayMetrics().heightPixels * 0.45));
        rvParams.setMargins(20, 0, 20, 0);
        root.addView(rv, root.indexOfChild(etSearch) + 1, rvParams);

        v.findViewById(R.id.btnPositive).setVisibility(View.GONE);
        v.findViewById(R.id.btnNeutral).setVisibility(View.GONE);
        v.findViewById(R.id.btnNegative).setOnClickListener(view -> dismiss());
        ((MaterialButton) v.findViewById(R.id.btnNegative)).setText(R.string.close);

        return v;
    }

    private List<MethodInfo> extractMethods(String text) {
        List<MethodInfo> list = new ArrayList<>();
        if (text == null) return list;
        Pattern p = Pattern.compile("^\\.method\\s+(.*)\\s([a-zA-Z_$<>][a-zA-Z0-9_$<>]*)\\(", Pattern.MULTILINE);
        Matcher m = p.matcher(text);
        while (m.find()) {
            MethodInfo info = new MethodInfo();
            info.access = m.group(1);
            info.name = m.group(2);
            int offset = m.start();
            int lineCount = 0;
            for (int j = 0; j < offset; j++) if (text.charAt(j) == '\n') lineCount++;
            info.line = lineCount;
            list.add(info);
        }
        return list;
    }

    private class MethodAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final List<MethodInfo> original;
        private final List<MethodInfo> filtered;

        MethodAdapter(List<MethodInfo> methods) {
            this.original = methods;
            this.filtered = new ArrayList<>(methods);
        }

        void filter(String q) {
            filtered.clear();
            for (MethodInfo i : original) if (i.name.toLowerCase().contains(q.toLowerCase())) filtered.add(i);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            TextView tv = new TextView(p.getContext());
            tv.setLayoutParams(new ViewGroup.LayoutParams(-1, -2));
            tv.setPadding(50, 35, 50, 35);
            tv.setTextColor(0xFFEEEEEE);
            tv.setTextSize(14);
            tv.setBackgroundResource(R.drawable.ripple_item_dark);
            return new RecyclerView.ViewHolder(tv) {};
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int p) {
            TextView tv = (TextView) h.itemView;
            MethodInfo info = filtered.get(p);
            tv.setText(info.name);
            int iconRes = info.access.contains("private") ? android.R.drawable.ic_lock_lock : R.drawable.bg_class_icon;
            android.graphics.drawable.Drawable icon = ContextCompat.getDrawable(requireContext(), iconRes);
            if (icon != null) {
                int s = (int) (18 * getResources().getDisplayMetrics().density);
                icon.setBounds(0, 0, s, s);
                tv.setCompoundDrawables(icon, null, null, null);
                tv.setCompoundDrawablePadding(25);
            }
            tv.setOnClickListener(view -> {
                if (listener != null) listener.onMethodSelected(info.line);
                dismiss();
            });
        }

        @Override public int getItemCount() { return filtered.size(); }
    }

    private static class MethodInfo {
        String name;
        String access;
        int line;
    }
}
