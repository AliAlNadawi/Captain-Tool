package io.captain.tools.ui.widget;

import android.content.Context;
import android.util.AttributeSet;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class SwipeRefreshLayout extends androidx.swiperefreshlayout.widget.SwipeRefreshLayout {
    public SwipeRefreshLayout(@NonNull Context context) { this(context, null); }
    public SwipeRefreshLayout(@NonNull Context context, @Nullable AttributeSet attrs) { super(context, attrs); }
}
