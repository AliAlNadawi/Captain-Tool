package io.captain.tools.ui.apps.details;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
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

public class AppTrackersFragment extends Fragment {
    private static final String ARG_PACKAGE_NAME = "arg_package_name";

    private String packageName;
    private SwipeRefreshLayout swipeRefresh;
    private RecyclerView recyclerView;
    private TextView tvSummary;

    public static AppTrackersFragment newInstance(String packageName) {
        AppTrackersFragment fragment = new AppTrackersFragment();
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
        return inflater.inflate(R.layout.pager_app_details_trackers, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        swipeRefresh = view.findViewById(R.id.swipe_refresh);
        recyclerView = view.findViewById(R.id.scrollView);
        tvSummary = view.findViewById(R.id.tvSummary);

        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        
        loadTrackers();

        swipeRefresh.setOnRefreshListener(this::loadTrackers);
    }

    private void loadTrackers() {
        swipeRefresh.setRefreshing(true);
        List<TrackerItem> detectedTrackers = new ArrayList<>();
        
        String[] signatures = getResources().getStringArray(R.array.tracker_signatures);
        PackageManager pm = requireContext().getPackageManager();

        try {
            // Get all components to check for signatures in names
            PackageInfo pi = pm.getPackageInfo(packageName, PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS);
            
            for (String entry : signatures) {
                String[] parts = entry.split("\\|");
                if (parts.length < 2) continue;
                
                String sig = parts[0];
                String name = parts[1];
                
                if (isSignatureFound(pi, sig)) {
                    detectedTrackers.add(new TrackerItem(name, sig));
                }
            }

        } catch (Exception e) {
            io.captain.tools.util.ZLog.e("AppTrackersFragment: Failed scanning trackers", e);
        }

        recyclerView.setAdapter(new TrackerAdapter(detectedTrackers));
        
        if (detectedTrackers.isEmpty()) {
            tvSummary.setText(R.string.status_clean);
            tvSummary.setTextColor(requireContext().getColor(R.color.success));
        } else {
            String resultsText = getString(R.string.results_found) + ": " + detectedTrackers.size();
            tvSummary.setText(resultsText);
            tvSummary.setTextColor(requireContext().getColor(R.color.error));
        }
        
        swipeRefresh.setRefreshing(false);
    }

    private boolean isSignatureFound(PackageInfo pi, String sig) {
        if (pi.activities != null) for (android.content.pm.ActivityInfo info : pi.activities) if (info.name.contains(sig)) return true;
        if (pi.services != null) for (android.content.pm.ServiceInfo info : pi.services) if (info.name.contains(sig)) return true;
        if (pi.receivers != null) for (android.content.pm.ActivityInfo info : pi.receivers) if (info.name.contains(sig)) return true;
        if (pi.providers != null) for (android.content.pm.ProviderInfo info : pi.providers) if (info.name.contains(sig)) return true;
        return false;
    }

    private static class TrackerItem {
        final String name;
        final String signature;

        TrackerItem(String name, String signature) {
            this.name = name;
            this.signature = signature;
        }
    }

    private static class TrackerAdapter extends RecyclerView.Adapter<TrackerViewHolder> {
        private final List<TrackerItem> items;

        TrackerAdapter(List<TrackerItem> items) {
            this.items = items;
        }

        @NonNull
        @Override
        public TrackerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new TrackerViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_app_info_detail, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull TrackerViewHolder holder, int position) {
            TrackerItem item = items.get(position);
            holder.tvTitle.setText(item.name);
            holder.tvValue.setText(item.signature);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static class TrackerViewHolder extends RecyclerView.ViewHolder {
        final TextView tvTitle, tvValue;

        TrackerViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvTitle);
            tvValue = itemView.findViewById(R.id.tvValue);
        }
    }
}