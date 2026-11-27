package io.captain.tools.ui.widget;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;

public class AppBarLayout extends com.google.android.material.appbar.AppBarLayout {
    public AppBarLayout(@NonNull Context context) { this(context, null); }
    public AppBarLayout(@NonNull Context context, @Nullable AttributeSet attrs) { this(context, attrs, com.google.android.material.R.attr.appBarLayoutStyle); }

    @SuppressLint("RestrictedApi")
    public AppBarLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        // Simplified window inset handling for porting
    }
}
