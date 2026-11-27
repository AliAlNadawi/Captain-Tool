package io.captain.tools.ui.apps.details;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import java.util.ArrayList;
import java.util.List;

import io.captain.tools.R;
import io.captain.tools.util.security.SigUtils;

public class AppSignaturesFragment extends Fragment {
    private static final String ARG_PACKAGE_NAME = "arg_package_name";

    private String packageName;
    private SwipeRefreshLayout swipeRefresh;
    private RecyclerView recyclerView;

    public static AppSignaturesFragment newInstance(String packageName) {
        AppSignaturesFragment fragment = new AppSignaturesFragment();
        Bundle args = new Bundle();
        args.putString(ARG_PACKAGE_NAME, packageName);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            packageName = getArguments().getString(ARG_PACKAGE_NAME);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.pager_app_details, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        swipeRefresh = view.findViewById(R.id.swipe_refresh);
        recyclerView = view.findViewById(R.id.scrollView);

        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        
        loadSignatures();

        swipeRefresh.setOnRefreshListener(this::loadSignatures);
    }

    private void loadSignatures() {
        swipeRefresh.setRefreshing(true);
        List<String> signatures = SigUtils.getSignatures(requireContext(), packageName);

        SignatureAdapter adapter = new SignatureAdapter(signatures);
        recyclerView.setAdapter(adapter);
        swipeRefresh.setRefreshing(false);
    }

    private class SignatureAdapter extends RecyclerView.Adapter<SignatureViewHolder> {
        private final List<String> items;

        SignatureAdapter(List<String> items) {
            this.items = items;
        }

        @NonNull
        @Override
        public SignatureViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new SignatureViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_app_info_detail, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull SignatureViewHolder holder, int position) {
            String item = items.get(position);
            holder.tvTitle.setText("Certificate #" + (position + 1));
            holder.tvValue.setText(item);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static class SignatureViewHolder extends RecyclerView.ViewHolder {
        final TextView tvTitle, tvValue;

        SignatureViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvTitle);
            tvValue = itemView.findViewById(R.id.tvValue);
        }
    }
}