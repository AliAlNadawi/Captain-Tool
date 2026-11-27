package io.captain.tools.ui.widget;

import android.content.Context;
import android.util.AttributeSet;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class NestedScrollView extends androidx.core.widget.NestedScrollView {
    public NestedScrollView(@NonNull Context context) { this(context, null); }
    public NestedScrollView(@NonNull Context context, @Nullable AttributeSet attrs) { this(context, attrs, androidx.core.R.attr.nestedScrollViewStyle); }
    public NestedScrollView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }
}
