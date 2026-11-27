package io.captain.tools.ui.apps.details;

import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ServiceInfo;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.captain.tools.R;

public class AppComponentsFragment extends AppDetailsFragment {
    public static final int TYPE_ACTIVITIES = 0;
    public static final int TYPE_SERVICES = 1;
    public static final int TYPE_RECEIVERS = 2;
    public static final int TYPE_PROVIDERS = 3;

    private static final String ARG_PACKAGE_NAME = "arg_package_name";
    private static final String ARG_TYPE = "arg_type";

    private String packageName;
    private int type;
    private ComponentAdapter adapter;

    public static AppComponentsFragment newInstance(String packageName, int type) {
        AppComponentsFragment fragment = new AppComponentsFragment();
        Bundle args = new Bundle();
        args.putString(ARG_PACKAGE_NAME, packageName);
        args.putInt(ARG_TYPE, type);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            packageName = getArguments().getString(ARG_PACKAGE_NAME);
            type = getArguments().getInt(ARG_TYPE);
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        loadComponents();
    }

    @Override
    public void onRefresh() {
        loadComponents();
        swipeRefresh.setRefreshing(false);
    }

    @Override
    protected void search(String query, int type) {
        // Implement search logic if needed
    }

    private void loadComponents() {
        List<Object> components = new ArrayList<>();
        try {
            PackageInfo pi = packageManager.getPackageInfo(packageName, 
                PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES | 
                PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS | 
                PackageManager.GET_DISABLED_COMPONENTS);

            switch (type) {
                case TYPE_ACTIVITIES: if (pi.activities != null) components.addAll(Arrays.asList(pi.activities)); break;
                case TYPE_SERVICES: if (pi.services != null) components.addAll(Arrays.asList(pi.services)); break;
                case TYPE_RECEIVERS: if (pi.receivers != null) components.addAll(Arrays.asList(pi.receivers)); break;
                case TYPE_PROVIDERS: if (pi.providers != null) components.addAll(Arrays.asList(pi.providers)); break;
            }
        } catch (PackageManager.NameNotFoundException e) {
            io.captain.tools.util.ZLog.e("AppComponentsFragment: Package not found", e);
        }

        adapter = new ComponentAdapter(components);
        recyclerView.setAdapter(adapter);
        
        if (components.isEmpty()) {
            emptyView.setVisibility(View.VISIBLE);
            emptyView.setText("No components found");
        } else {
            emptyView.setVisibility(View.GONE);
        }
    }

    private class ComponentAdapter extends RecyclerView.Adapter<ComponentViewHolder> {
        private List<Object> items;

        ComponentAdapter(List<Object> items) { this.items = items; }

        @NonNull
        @Override
        public ComponentViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ComponentViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_app_details_primary, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ComponentViewHolder holder, int position) {
            Object item = items.get(position);
            String name = "";
            String label = "";

            if (item instanceof ActivityInfo) {
                ActivityInfo info = (ActivityInfo) item;
                name = info.name;
                label = info.loadLabel(packageManager).toString();
            } else if (item instanceof ServiceInfo) {
                ServiceInfo info = (ServiceInfo) item;
                name = info.name;
                label = info.loadLabel(packageManager).toString();
            } else if (item instanceof ProviderInfo) {
                ProviderInfo info = (ProviderInfo) item;
                name = info.name;
                label = info.loadLabel(packageManager).toString();
            }

            holder.tvName.setText(name);
            holder.tvLabel.setText(label);
            holder.ivIcon.setImageResource(R.drawable.ic_class); // Default icon
        }

        @Override public int getItemCount() { return items.size(); }
    }

    private static class ComponentViewHolder extends RecyclerView.ViewHolder {
        TextView tvName, tvLabel;
        ImageView ivIcon;

        ComponentViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.name);
            tvLabel = itemView.findViewById(R.id.label);
            ivIcon = itemView.findViewById(R.id.icon);
        }
    }
}
