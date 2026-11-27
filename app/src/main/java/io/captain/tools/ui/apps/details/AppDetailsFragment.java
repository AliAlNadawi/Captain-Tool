package io.captain.tools.ui.apps.details;

import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.CallSuper;
import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

import io.captain.tools.R;
import io.captain.tools.ui.widget.MaterialAlertView;
import io.captain.tools.ui.widget.SwipeRefreshLayout;

public abstract class AppDetailsFragment extends Fragment implements SwipeRefreshLayout.OnRefreshListener {
    @IntDef(value = { APP_INFO, ACTIVITIES, SERVICES, RECEIVERS, PROVIDERS, APP_OPS, USES_PERMISSIONS, PERMISSIONS, FEATURES, CONFIGURATIONS, SIGNATURES, SHARED_LIBRARIES, OVERLAYS })
    @Retention(RetentionPolicy.SOURCE)
    public @interface Property {}

    public static final int APP_INFO = 0;
    public static final int ACTIVITIES = 1;
    public static final int SERVICES = 2;
    public static final int RECEIVERS = 3;
    public static final int PROVIDERS = 4;
    public static final int APP_OPS = 5;
    public static final int USES_PERMISSIONS = 6;
    public static final int PERMISSIONS = 7;
    public static final int FEATURES = 8;
    public static final int CONFIGURATIONS = 9;
    public static final int SIGNATURES = 10;
    public static final int SHARED_LIBRARIES = 11;
    public static final int OVERLAYS = 12;

    public static final String ARG_TYPE = "type";

    protected PackageManager packageManager;
    protected AppDetailsActivity activity;
    protected MaterialAlertView alertView;
    protected SwipeRefreshLayout swipeRefresh;
    protected LinearProgressIndicator progressIndicator;
    protected androidx.recyclerview.widget.RecyclerView recyclerView;
    protected TextView emptyView;

    @CallSuper
    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        activity = (AppDetailsActivity) requireActivity();
        packageManager = activity.getPackageManager();
    }

    @Nullable
    @Override
    public final View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.pager_app_details, container, false);
    }

    @CallSuper
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        swipeRefresh = view.findViewById(R.id.swipe_refresh);
        swipeRefresh.setOnRefreshListener(this);
        recyclerView = view.findViewById(R.id.scrollView);
        recyclerView.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(getContext()));
        emptyView = view.findViewById(android.R.id.empty);
        progressIndicator = view.findViewById(R.id.progress_linear);
        alertView = view.findViewById(R.id.alert_text);
        
        progressIndicator.setVisibility(View.GONE);
        alertView.setVisibility(View.GONE);
    }

    protected abstract void search(String query, int type);
}
