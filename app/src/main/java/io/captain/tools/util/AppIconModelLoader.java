package io.captain.tools.util;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Priority;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.Options;
import com.bumptech.glide.load.data.DataFetcher;
import com.bumptech.glide.load.model.ModelLoader;
import com.bumptech.glide.load.model.ModelLoaderFactory;
import com.bumptech.glide.load.model.MultiModelLoaderFactory;
import com.bumptech.glide.signature.ObjectKey;

/**
 * Custom ModelLoader to load app icons from ApplicationInfo objects using Glide.
 * This ensures efficient background loading and caching of app icons.
 */
public class AppIconModelLoader implements ModelLoader<ApplicationInfo, Drawable> {

    private final Context context;

    public AppIconModelLoader(Context context) {
        this.context = context.getApplicationContext();
    }

    @Nullable
    @Override
    public LoadData<Drawable> buildLoadData(@NonNull ApplicationInfo model, int width, int height, @NonNull Options options) {
        return new LoadData<>(new ObjectKey(model.packageName), new AppIconFetcher(context, model));
    }

    @Override
    public boolean handles(@NonNull ApplicationInfo model) {
        return model.packageName != null;
    }

    private static class AppIconFetcher implements DataFetcher<Drawable> {
        private final Context context;
        private final ApplicationInfo model;

        AppIconFetcher(Context context, ApplicationInfo model) {
            this.context = context;
            this.model = model;
        }

        @Override
        public void loadData(@NonNull Priority priority, @NonNull DataCallback<? super Drawable> callback) {
            try {
                PackageManager pm = context.getPackageManager();
                Drawable icon = model.loadIcon(pm);
                if (icon != null) {
                    callback.onDataReady(icon);
                } else {
                    callback.onLoadFailed(new Exception("Failed to load icon for " + model.packageName));
                }
            } catch (Exception e) {
                callback.onLoadFailed(e);
            }
        }

        @Override
        public void cleanup() {}

        @Override
        public void cancel() {}

        @NonNull
        @Override
        public Class<Drawable> getDataClass() {
            return Drawable.class;
        }

        @NonNull
        @Override
        public DataSource getDataSource() {
            return DataSource.LOCAL;
        }
    }

    public static class Factory implements ModelLoaderFactory<ApplicationInfo, Drawable> {
        private final Context context;

        public Factory(Context context) {
            this.context = context;
        }

        @NonNull
        @Override
        public ModelLoader<ApplicationInfo, Drawable> build(@NonNull MultiModelLoaderFactory multiFactory) {
            return new AppIconModelLoader(context);
        }

        @Override
        public void teardown() {}
    }
}
